//! Valkyr Duo host inside the Android engine: the desktop's `opennow_duo::host`, driven by the
//! Kotlin UI over JNI with the same JSON commands as the desktop Qt app.
//!
//! Guest input the arbiter lets through is encoded with the desktop encoder and queued straight
//! into the live NVST session; the host's own controller goes through the same arbiter first.

use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::Instant;

use jni::JNIEnv;
use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jintArray, jstring};
use opennow_duo::host::ValkyrDuoHostManager;
use opennow_duo::input_packet::captured_input_packet;
use opennow_duo::{DuoInputArbiter, commands};
use opennow_media_types::CapturedInput;
use serde_json::Value;

/// Where encoded input goes: the live NVST session (a fake in tests).
pub(crate) trait InputSink: Send + Sync {
    fn queue(&self, bytes: Vec<u8>) -> bool;
}

impl InputSink for opennow_streamer_transport::NvstUdpReceiverControl {
    fn queue(&self, bytes: Vec<u8>) -> bool {
        self.queue_input(bytes, false).is_ok()
    }
}

static ACTIVE_INPUT: Mutex<Option<Arc<dyn InputSink>>> = Mutex::new(None);

struct Host {
    manager: ValkyrDuoHostManager,
    arbiter: Arc<DuoInputArbiter>,
}

static HOST: Mutex<Option<Host>> = Mutex::new(None);

fn input_origin() -> Instant {
    static ORIGIN: OnceLock<Instant> = OnceLock::new();
    *ORIGIN.get_or_init(Instant::now)
}

/// Offset from `input_origin()` to the Kotlin encoder's session clock, in µs.
static SESSION_CLOCK_OFFSET_US: AtomicI64 = AtomicI64::new(0);

/// The Kotlin input path stamps every protocol-v3 packet (`0x23` + big-endian µs) with its
/// session clock. Guest input must use that same clock: the NVST encoder forwards each gamepad
/// report's own timestamp, and the host's and the guest's reports for the same controller
/// slot alternating between two unrelated clocks (one near zero) is not what GFN expects.
pub(crate) fn note_host_input_packet(bytes: &[u8]) {
    if bytes.len() < 9 || bytes[0] != 0x23 {
        return;
    }
    let mut ts = [0u8; 8];
    ts.copy_from_slice(&bytes[1..9]);
    let session_us = u64::from_be_bytes(ts);
    if session_us == 0 {
        return;
    }
    let origin_us = i64::try_from(input_origin().elapsed().as_micros()).unwrap_or(i64::MAX);
    SESSION_CLOCK_OFFSET_US.store(session_us as i64 - origin_us, Ordering::Relaxed);
}

/// Now on the host's input clock (see [`note_host_input_packet`]).
fn input_timestamp_us() -> u64 {
    let origin_us = i64::try_from(input_origin().elapsed().as_micros()).unwrap_or(i64::MAX);
    u64::try_from(origin_us.saturating_add(SESSION_CLOCK_OFFSET_US.load(Ordering::Relaxed))).unwrap_or(0)
}

/// Called by the NVST session when it starts (Some) and stops (None).
pub(crate) fn set_active_input(sink: Option<Arc<dyn InputSink>>) {
    // A new session has a new clock; learn it again from its first packets.
    SESSION_CLOCK_OFFSET_US.store(0, Ordering::Relaxed);
    *ACTIVE_INPUT.lock().unwrap_or_else(|e| e.into_inner()) = sink;
}

/// Encodes one routed input exactly like the desktop and queues it into the active session.
pub(crate) fn submit_routed(input: CapturedInput) -> bool {
    let bytes = captured_input_packet(input, input_timestamp_us());
    if bytes.is_empty() {
        return false;
    }
    let sink = ACTIVE_INPUT.lock().unwrap_or_else(|e| e.into_inner()).clone();
    sink.is_some_and(|sink| sink.queue(bytes))
}

fn start_host(emit: opennow_duo::host::DuoEventCallback) {
    let arbiter = Arc::new(DuoInputArbiter::new());
    let manager = ValkyrDuoHostManager::new(
        Arc::clone(&arbiter),
        Arc::new(|input| {
            submit_routed(input);
        }),
        emit,
    );
    let previous = HOST.lock().unwrap_or_else(|e| e.into_inner()).replace(Host { manager, arbiter });
    if let Some(mut old) = previous {
        old.manager.stop();
    }
}

fn host_command(raw: &Value) -> Value {
    let mut guard = HOST.lock().unwrap_or_else(|e| e.into_inner());
    match guard.as_mut() {
        Some(host) => commands::handle_host_command(&mut host.manager, raw),
        None => opennow_streamer_protocol::error(
            raw.get("id").and_then(Value::as_str),
            "valkyr-duo-not-started",
            "Valkyr Duo host is not running",
        ),
    }
}

/// `None`: the arbiter keeps the host's controller out of the game (e.g. the guest's turn).
fn filter_host_gamepad(state: [i32; 9]) -> Option<[i32; 9]> {
    let input = CapturedInput::Gamepad {
        controller_id: state[0].clamp(0, 3) as u8,
        bitmap: state[1] as u16,
        buttons: state[2] as u16,
        left_trigger: state[3].clamp(0, 255) as u8,
        right_trigger: state[4].clamp(0, 255) as u8,
        left_stick_x: state[5] as i16,
        left_stick_y: state[6] as i16,
        right_stick_x: state[7] as i16,
        right_stick_y: state[8] as i16,
    };
    let arbiter = HOST.lock().unwrap_or_else(|e| e.into_inner()).as_ref().map(|h| Arc::clone(&h.arbiter));
    let Some(arbiter) = arbiter else { return Some(state) };
    match arbiter.filter_host_input(input) {
        Some(CapturedInput::Gamepad {
            controller_id,
            bitmap,
            buttons,
            left_trigger,
            right_trigger,
            left_stick_x,
            left_stick_y,
            right_stick_x,
            right_stick_y,
        }) => Some([
            i32::from(controller_id),
            i32::from(bitmap),
            i32::from(buttons),
            i32::from(left_trigger),
            i32::from(right_trigger),
            i32::from(left_stick_x),
            i32::from(left_stick_y),
            i32::from(right_stick_x),
            i32::from(right_stick_y),
        ]),
        Some(_) => Some(state),
        None => None,
    }
}

fn host_active() -> bool {
    HOST.lock().unwrap_or_else(|e| e.into_inner()).as_ref().is_some_and(|h| h.arbiter.is_active())
}

/// Stops the host and releases every input the guest was holding. Also runs when NVST ends.
pub(crate) fn stop_host() {
    let host = HOST.lock().unwrap_or_else(|e| e.into_inner()).take();
    if let Some(mut host) = host {
        host.manager.stop();
    }
}

fn jni_emitter(env: &JNIEnv, callback: &JObject) -> Option<opennow_duo::host::DuoEventCallback> {
    let vm = env.get_java_vm().ok()?;
    let callback: GlobalRef = env.new_global_ref(callback).ok()?;
    Some(Arc::new(move |event: Value| {
        let Ok(mut env) = vm.attach_current_thread() else { return };
        let _ = env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let text = env.new_string(event.to_string())?;
            env.call_method(callback.as_obj(), "onDuoEvent", "(Ljava/lang/String;)V", &[JValue::Object(&text)])?;
            Ok(())
        });
        if env.exception_check().unwrap_or(false) {
            let _ = env.exception_describe();
            let _ = env.exception_clear();
        }
    }))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoBridge_start(env: JNIEnv, _class: JClass, callback: JObject) -> jboolean {
    match jni_emitter(&env, &callback) {
        Some(emit) => {
            start_host(emit);
            1
        }
        None => 0,
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoBridge_command(mut env: JNIEnv, _class: JClass, json: JString) -> jstring {
    let raw: String = env.get_string(&json).map(Into::into).unwrap_or_default();
    let reply = match serde_json::from_str::<Value>(&raw) {
        Ok(value) => host_command(&value),
        Err(e) => opennow_streamer_protocol::error(None, "invalid-json", format!("Invalid Valkyr Duo command: {e}")),
    };
    env.new_string(reply.to_string()).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoBridge_filterHostGamepad(
    env: JNIEnv, _class: JClass, controller_id: jint, bitmap: jint, buttons: jint, lt: jint, rt: jint, lx: jint, ly: jint, rx: jint, ry: jint,
) -> jintArray {
    let Some(out) = filter_host_gamepad([controller_id, bitmap, buttons, lt, rt, lx, ly, rx, ry]) else {
        return std::ptr::null_mut();
    };
    match env.new_int_array(9) {
        Ok(array) => {
            if env.set_int_array_region(&array, 0, &out).is_err() {
                return std::ptr::null_mut();
            }
            array.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoBridge_active(_env: JNIEnv, _class: JClass) -> jboolean {
    host_active() as jboolean
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoBridge_stop(_env: JNIEnv, _class: JClass) {
    stop_host();
}

#[cfg(test)]
mod tests {
    use super::*;
    use opennow_duo::{DuoMode, DuoTurn};
    use std::sync::Mutex as StdMutex;

    // HOST / ACTIVE_INPUT are process-wide: run these tests one at a time.
    static SERIAL: StdMutex<()> = StdMutex::new(());

    #[derive(Default)]
    struct FakeSink(StdMutex<Vec<Vec<u8>>>);
    impl InputSink for FakeSink {
        fn queue(&self, bytes: Vec<u8>) -> bool {
            self.0.lock().unwrap().push(bytes);
            true
        }
    }

    fn pad(buttons: u16) -> CapturedInput {
        CapturedInput::Gamepad {
            controller_id: 0, bitmap: 1, buttons, left_trigger: 0, right_trigger: 0,
            left_stick_x: 0, left_stick_y: 0, right_stick_x: 0, right_stick_y: 0,
        }
    }

    #[test]
    fn routed_guest_input_reaches_active_nvst_control() {
        let _g = SERIAL.lock().unwrap_or_else(|e| e.into_inner());
        let sink = Arc::new(FakeSink::default());
        set_active_input(Some(sink.clone()));
        assert!(submit_routed(pad(0x1000)));
        let sent = sink.0.lock().unwrap().clone();
        assert_eq!(sent.len(), 1);
        // Same bytes as the desktop encoder, minus the timestamp tail.
        let expected = captured_input_packet(pad(0x1000), 0);
        assert_eq!(&sent[0][..expected.len() - 8], &expected[..expected.len() - 8]);
        set_active_input(None);
        assert!(!submit_routed(pad(0x1000)), "no session, nothing sent");
    }

    #[test]
    fn guest_input_uses_the_host_session_clock() {
        // Kotlin's packet says the session clock is at 600 s.
        let mut packet = vec![0x23];
        packet.extend_from_slice(&600_000_000u64.to_be_bytes());
        packet.push(0x22);
        note_host_input_packet(&packet);
        let ts = input_timestamp_us();
        assert!((600_000_000..600_000_000 + 5_000_000).contains(&ts), "{ts}");
        // Raw (unwrapped) packets carry no clock and change nothing.
        note_host_input_packet(&[12, 0, 0, 0]);
        assert!(input_timestamp_us() >= ts);
        SESSION_CLOCK_OFFSET_US.store(0, Ordering::Relaxed);
    }

    #[test]
    fn host_gamepad_blocked_on_guest_turn_in_relay() {
        let _g = SERIAL.lock().unwrap_or_else(|e| e.into_inner());
        start_host(Arc::new(|_| {}));
        let arbiter = Arc::clone(&HOST.lock().unwrap().as_ref().unwrap().arbiter);
        arbiter.activate(DuoMode::Relay, DuoTurn::Guest, false);
        arbiter.set_guest_connected(true);
        assert!(host_active());
        assert_eq!(filter_host_gamepad([0, 1, 0x1000, 0, 0, 0, 0, 0, 0]), None);
        arbiter.set_turn(DuoTurn::Host);
        assert_eq!(filter_host_gamepad([0, 1, 0x1000, 0, 0, 0, 0, 0, 0]).map(|s| s[2]), Some(0x1000));
        stop_host();
    }

    #[test]
    fn nvst_stop_deactivates_duo_and_releases_input() {
        let _g = SERIAL.lock().unwrap_or_else(|e| e.into_inner());
        let sink = Arc::new(FakeSink::default());
        set_active_input(Some(sink.clone()));
        start_host(Arc::new(|_| {}));
        let arbiter = Arc::clone(&HOST.lock().unwrap().as_ref().unwrap().arbiter);
        arbiter.activate(DuoMode::Relay, DuoTurn::Guest, false);
        arbiter.set_guest_connected(true);
        let _ = arbiter.submit_guest_gamepad(
            opennow_duo::DuoGamepadState { buttons: 0x1000, ..Default::default() },
            Instant::now(),
        );
        stop_host();
        assert!(!host_active());
        assert!(!arbiter.is_active());
        set_active_input(None);
    }

    #[test]
    fn commands_without_host_report_not_started() {
        let _g = SERIAL.lock().unwrap_or_else(|e| e.into_inner());
        stop_host();
        let reply = host_command(&serde_json::json!({"id": "1", "action": "stop"}));
        assert_eq!(reply["code"], "valkyr-duo-not-started");
    }
}
