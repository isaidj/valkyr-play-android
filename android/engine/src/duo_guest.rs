//! Valkyr Duo guest inside the Android engine: the desktop's `opennow_duo::guest` (relay
//! signaling, str0m WebRTC, input channel, reconnection), with Android providing the decoder and
//! the controller. Frames reach Kotlin through the same callback signature NVST uses.

use std::collections::VecDeque;
use std::sync::mpsc::Sender;
use std::sync::{Arc, Mutex};

use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jstring};
use jni::{JNIEnv, JavaVM};
use opennow_duo::guest::{
    GuestInputSource, GuestMediaFeedback, GuestMediaRuntime, GuestMediaSession, GuestVideoCodec,
    ValkyrDuoGuestManager,
};
use opennow_duo::host::ValkyrDuoHostManager;
use opennow_duo::{DuoInputArbiter, commands};
use opennow_media_types::{CapturedInput, EncodedFrame, MediaCodec};
use serde_json::Value;

/// The guest's own controller states, newest last; drained by the guest loop.
#[derive(Default)]
pub(crate) struct GuestInputQueue(Mutex<VecDeque<CapturedInput>>);

impl GuestInputQueue {
    const CAPACITY: usize = 64;

    pub(crate) fn push(&self, input: CapturedInput) {
        let mut queue = self.0.lock().unwrap_or_else(|e| e.into_inner());
        if queue.len() >= Self::CAPACITY {
            queue.pop_front();
        }
        queue.push_back(input);
    }
}

impl GuestInputSource for GuestInputQueue {
    fn take(&self) -> Option<CapturedInput> {
        self.0.lock().unwrap_or_else(|e| e.into_inner()).pop_front()
    }

    fn clear(&self) {
        self.0.lock().unwrap_or_else(|e| e.into_inner()).clear();
    }
}

/// Feedback channel of the decoder session that is currently running (Kotlin reports into it).
static FEEDBACK: Mutex<Option<Sender<GuestMediaFeedback>>> = Mutex::new(None);

pub(crate) fn feedback_from_kind(kind: i32) -> Option<GuestMediaFeedback> {
    match kind {
        0 => Some(GuestMediaFeedback::RequestKeyframe),
        1 => Some(GuestMediaFeedback::PlaybackStarted),
        _ => None,
    }
}

fn report_feedback(kind: i32) -> bool {
    let Some(feedback) = feedback_from_kind(kind) else { return false };
    FEEDBACK
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .as_ref()
        .is_some_and(|tx| tx.send(feedback).is_ok())
}

pub(crate) fn codec_name(codec: &MediaCodec) -> Option<&'static str> {
    Some(match codec {
        MediaCodec::H264 => "H264",
        MediaCodec::H265 => "H265",
        MediaCodec::Av1 => "AV1",
        MediaCodec::Opus { .. } => "opus",
        MediaCodec::Unsupported(_) => return None,
    })
}

/// Kotlin side: `RustDuoGuestMedia` (decoder + audio), called on the guest worker thread.
struct KotlinMedia {
    vm: JavaVM,
    callback: GlobalRef,
}

struct AndroidGuestMedia(Arc<KotlinMedia>);

impl GuestMediaRuntime for AndroidGuestMedia {
    fn start(&self, codec: GuestVideoCodec, feedback: Sender<GuestMediaFeedback>) -> Result<Box<dyn GuestMediaSession>, String> {
        *FEEDBACK.lock().unwrap_or_else(|e| e.into_inner()) = Some(feedback);
        let media = Arc::clone(&self.0);
        let mut env = media.vm.attach_current_thread_permanently().map_err(|e| e.to_string())?;
        env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let name = env.new_string(codec.label())?;
            env.call_method(media.callback.as_obj(), "onGuestMediaStart", "(Ljava/lang/String;)V", &[JValue::Object(&name)])?;
            Ok(())
        })
        .map_err(|e| e.to_string())?;
        clear_pending_exception(&mut env);
        Ok(Box::new(AndroidGuestSession(media)))
    }
}

struct AndroidGuestSession(Arc<KotlinMedia>);

impl GuestMediaSession for AndroidGuestSession {
    fn push(&self, frame: EncodedFrame) {
        let Some(codec) = codec_name(&frame.codec) else { return };
        let Ok(mut env) = self.0.vm.attach_current_thread_permanently() else { return };
        let timestamp_ns = (frame.timestamp.saturating_mul(1_000_000_000) / u64::from(frame.clock_rate_hz.max(1))) as i64;
        let _ = env.with_local_frame(8, |env| -> jni::errors::Result<()> {
            let codec = env.new_string(codec)?;
            // `frame.data` stays alive through this synchronous call; Kotlin copies what it keeps.
            let bytes = unsafe { env.new_direct_byte_buffer(frame.data.as_ptr() as *mut u8, frame.data.len())? };
            env.call_method(
                self.0.callback.as_obj(),
                "onNativeMedia",
                "(Ljava/lang/String;Ljava/nio/ByteBuffer;JZZ)Z",
                &[
                    JValue::Object(&codec),
                    JValue::Object(&bytes),
                    JValue::Long(timestamp_ns),
                    JValue::Bool(frame.keyframe as u8),
                    JValue::Bool(frame.contiguous as u8),
                ],
            )?;
            Ok(())
        });
        clear_pending_exception(&mut env);
    }

    fn stop(self: Box<Self>) {
        *FEEDBACK.lock().unwrap_or_else(|e| e.into_inner()) = None;
        if let Ok(mut env) = self.0.vm.attach_current_thread_permanently() {
            let _ = env.call_method(self.0.callback.as_obj(), "onGuestMediaStop", "()V", &[]);
            clear_pending_exception(&mut env);
        }
    }
}

fn clear_pending_exception(env: &mut JNIEnv) {
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_describe();
        let _ = env.exception_clear();
    }
}

struct Guest {
    manager: ValkyrDuoGuestManager,
    // Joining stops any host; the guest has none of its own.
    host: ValkyrDuoHostManager,
    input: Arc<GuestInputQueue>,
}

static GUEST: Mutex<Option<Guest>> = Mutex::new(None);

fn guest_command(raw: &Value) -> Value {
    let mut guard = GUEST.lock().unwrap_or_else(|e| e.into_inner());
    match guard.as_mut() {
        Some(guest) => commands::handle_guest_command(&mut guest.manager, &mut guest.host, raw),
        None => opennow_streamer_protocol::error(
            raw.get("id").and_then(Value::as_str),
            "valkyr-duo-not-started",
            "Valkyr Duo guest is not running",
        ),
    }
}

pub(crate) fn gamepad_input(state: [i32; 9]) -> CapturedInput {
    CapturedInput::Gamepad {
        controller_id: state[0].clamp(0, 3) as u8,
        bitmap: state[1] as u16,
        buttons: state[2] as u16,
        left_trigger: state[3].clamp(0, 255) as u8,
        right_trigger: state[4].clamp(0, 255) as u8,
        left_stick_x: state[5] as i16,
        left_stick_y: state[6] as i16,
        right_stick_x: state[7] as i16,
        right_stick_y: state[8] as i16,
    }
}

fn stop_guest() {
    let guest = GUEST.lock().unwrap_or_else(|e| e.into_inner()).take();
    if let Some(mut guest) = guest {
        guest.manager.stop();
        guest.host.stop();
    }
    *FEEDBACK.lock().unwrap_or_else(|e| e.into_inner()) = None;
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_start(env: JNIEnv, _class: JClass, callback: JObject) -> jboolean {
    let (Ok(vm), Ok(callback)) = (env.get_java_vm(), env.new_global_ref(&callback)) else { return 0 };
    let Ok(event_vm) = env.get_java_vm() else { return 0 };
    let event_callback = callback.clone();
    let emit: opennow_duo::host::DuoEventCallback = Arc::new(move |event: Value| {
        let Ok(mut env) = event_vm.attach_current_thread_permanently() else { return };
        let _ = env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let text = env.new_string(event.to_string())?;
            env.call_method(event_callback.as_obj(), "onDuoEvent", "(Ljava/lang/String;)V", &[JValue::Object(&text)])?;
            Ok(())
        });
        clear_pending_exception(&mut env);
    });
    stop_guest();
    let input = Arc::new(GuestInputQueue::default());
    let media = AndroidGuestMedia(Arc::new(KotlinMedia { vm, callback }));
    let manager = ValkyrDuoGuestManager::new(Some(Arc::new(media)), Arc::clone(&input) as Arc<dyn GuestInputSource>, Arc::clone(&emit));
    let host = ValkyrDuoHostManager::new(Arc::new(DuoInputArbiter::new()), Arc::new(|_| {}), Arc::new(|_| {}));
    *GUEST.lock().unwrap_or_else(|e| e.into_inner()) = Some(Guest { manager, host, input });
    1
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_command(mut env: JNIEnv, _class: JClass, json: JString) -> jstring {
    let raw: String = env.get_string(&json).map(Into::into).unwrap_or_default();
    let reply = match serde_json::from_str::<Value>(&raw) {
        Ok(value) => guest_command(&value),
        Err(e) => opennow_streamer_protocol::error(None, "invalid-json", format!("Invalid Valkyr Duo command: {e}")),
    };
    env.new_string(reply.to_string()).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_gamepad(
    _env: JNIEnv, _class: JClass, controller_id: jint, bitmap: jint, buttons: jint, lt: jint, rt: jint, lx: jint, ly: jint, rx: jint, ry: jint,
) {
    let input = GUEST.lock().unwrap_or_else(|e| e.into_inner()).as_ref().map(|g| Arc::clone(&g.input));
    if let Some(input) = input {
        input.push(gamepad_input([controller_id, bitmap, buttons, lt, rt, lx, ly, rx, ry]));
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_mediaFeedback(_env: JNIEnv, _class: JClass, kind: jint) -> jboolean {
    report_feedback(kind) as jboolean
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_stop(_env: JNIEnv, _class: JClass) {
    stop_guest();
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::mpsc;

    // FEEDBACK / GUEST are process-wide: tests that touch them run one at a time.
    static SERIAL: Mutex<()> = Mutex::new(());

    #[test]
    fn guest_controller_states_reach_the_guest_loop_in_order() {
        let queue = GuestInputQueue::default();
        queue.push(gamepad_input([0, 1, 0x1000, 0, 0, 0, 0, 0, 0]));
        queue.push(gamepad_input([0, 1, 0, 0, 0, 0, 0, 0, 0]));
        assert!(matches!(queue.take(), Some(CapturedInput::Gamepad { buttons: 0x1000, .. })));
        assert!(matches!(queue.take(), Some(CapturedInput::Gamepad { buttons: 0, .. })));
        assert_eq!(queue.take(), None);
    }

    #[test]
    fn input_queue_is_bounded_and_keeps_the_newest() {
        let queue = GuestInputQueue::default();
        for b in 0..100 {
            queue.push(gamepad_input([0, 1, b, 0, 0, 0, 0, 0, 0]));
        }
        let first = queue.take();
        assert!(matches!(first, Some(CapturedInput::Gamepad { buttons: 36, .. })), "{first:?}");
    }

    #[test]
    fn decoder_feedback_kinds_map_to_guest_feedback() {
        let _g = SERIAL.lock().unwrap_or_else(|e| e.into_inner());
        let (tx, rx) = mpsc::channel();
        *FEEDBACK.lock().unwrap() = Some(tx);
        assert!(report_feedback(0));
        assert!(report_feedback(1));
        assert!(!report_feedback(9));
        assert_eq!(rx.try_recv().unwrap(), GuestMediaFeedback::RequestKeyframe);
        assert_eq!(rx.try_recv().unwrap(), GuestMediaFeedback::PlaybackStarted);
        *FEEDBACK.lock().unwrap() = None;
    }

    #[test]
    fn codec_names_match_the_nvst_callback() {
        assert_eq!(codec_name(&MediaCodec::H265), Some("H265"));
        assert_eq!(codec_name(&MediaCodec::Opus { channels: 2 }), Some("opus"));
        assert_eq!(codec_name(&MediaCodec::Unsupported("vp8".into())), None);
    }

    #[test]
    fn commands_without_guest_report_not_started() {
        let _g = SERIAL.lock().unwrap_or_else(|e| e.into_inner());
        stop_guest();
        let reply = guest_command(&serde_json::json!({"id": "1", "action": "leave"}));
        assert_eq!(reply["code"], "valkyr-duo-not-started");
    }
}
