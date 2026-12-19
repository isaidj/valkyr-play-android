//! Valkyr Duo guest inside the Android engine: the desktop's `opennow_duo::guest` (relay
//! signaling, str0m WebRTC, input channel, reconnection), with Android providing the decoder and
//! the controller. Frames reach Kotlin through the same callback signature NVST uses.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::mpsc::{Sender, SyncSender, TrySendError, sync_channel};
use std::sync::{Arc, Mutex};
use std::thread::{self, JoinHandle};

use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jstring};
use jni::{JNIEnv, JavaVM};
use opennow_duo::guest::{
    GuestInputSource, GuestMediaFeedback, GuestMediaRuntime, GuestMediaSession, GuestVideoCodec, GuestVideoFormat,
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

// One guest. Invalidate delayed ticker writes on every media restart.
#[derive(Default)]
struct DecoderSlot {
    epoch: i64,
    latest: Option<(std::time::Instant, Value)>,
}

impl DecoderSlot {
    fn reset(&mut self) -> i64 {
        self.latest = None;
        self.epoch += 1;
        self.epoch
    }

    fn publish(&mut self, epoch: i64, value: Value) {
        if epoch == self.epoch && value.is_object() {
            self.latest = Some((std::time::Instant::now(), value));
        }
    }

    fn take(&mut self) -> Option<Value> {
        self.latest.take().filter(|(at, _)| at.elapsed().as_secs() < 3).map(|(_, v)| v)
    }
}

static DECODER: Mutex<DecoderSlot> = Mutex::new(DecoderSlot { epoch: 0, latest: None });

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_decoderStats(
    mut env: JNIEnv, _class: JClass, epoch: i64, json: JString,
) {
    let Ok(raw) = env.get_string(&json) else { return };
    let raw: String = raw.into();
    if raw.len() <= 256 && let Ok(value) = serde_json::from_str(&raw)
        && let Ok(mut slot) = DECODER.lock() {
        slot.publish(epoch, value);
    }
}

struct AndroidGuestMedia(Arc<KotlinMedia>);

impl GuestMediaRuntime for AndroidGuestMedia {
    // MediaCodec reads bit depth and color from the stream itself, so the format is not needed here.
    fn start(&self, codec: GuestVideoCodec, _format: GuestVideoFormat, feedback: Sender<GuestMediaFeedback>) -> Result<Box<dyn GuestMediaSession>, String> {
        *FEEDBACK.lock().unwrap_or_else(|e| e.into_inner()) = Some(feedback);
        let media = Arc::clone(&self.0);
        let mut env = media.vm.attach_current_thread_permanently().map_err(|e| e.to_string())?;
        env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let name = env.new_string(codec.label())?;
            let epoch = DECODER.lock().unwrap_or_else(|e| e.into_inner()).reset();
            env.call_method(media.callback.as_obj(), "onGuestMediaStart", "(Ljava/lang/String;J)V", &[JValue::Object(&name), JValue::Long(epoch)])?;
            Ok(())
        })
        .map_err(|e| e.to_string())?;
        clear_pending_exception(&mut env);
        Ok(Box::new(AndroidGuestSession::new(media)))
    }
}

/// Hands one frame to Kotlin (`onNativeMedia`). Runs on a media lane thread, never on the guest's
/// network loop: decoding can take longer than a frame interval and must not stop UDP reads.
fn deliver_to_kotlin(media: &KotlinMedia, frame: EncodedFrame) {
    let Some(codec) = codec_name(&frame.codec) else { return };
    let Ok(mut env) = media.vm.attach_current_thread_permanently() else { return };
    let timestamp_ns = (frame.timestamp.saturating_mul(1_000_000_000) / u64::from(frame.clock_rate_hz.max(1))) as i64;
    let _ = env.with_local_frame(8, |env| -> jni::errors::Result<()> {
        let codec = env.new_string(codec)?;
        // `frame.data` stays alive through this synchronous call; Kotlin copies what it keeps.
        let bytes = unsafe { env.new_direct_byte_buffer(frame.data.as_ptr() as *mut u8, frame.data.len())? };
        env.call_method(
            media.callback.as_obj(),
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

/// Video frames waiting for the decoder. Kept short: a frame that waits longer than this is late
/// anyway, and dropping it (then resyncing on a keyframe) beats building up delay.
pub(crate) const VIDEO_LANE_DEPTH: usize = 6;
/// Opus packets waiting for the audio decoder (~150 ms at 5 ms packets).
pub(crate) const AUDIO_LANE_DEPTH: usize = 32;

pub(crate) type Deliver = Arc<dyn Fn(EncodedFrame) + Send + Sync>;

/// Video and audio each get their own thread and bounded queue, so the guest's network loop only
/// enqueues (never waits on a decoder) and a slow video decoder never silences the audio.
/// When video overflows, the newest frame is dropped and the next one delivered is marked
/// non-contiguous so the decoder gate waits for (and asks for) a keyframe.
pub(crate) struct MediaLanes {
    video: Option<SyncSender<EncodedFrame>>,
    audio: Option<SyncSender<(std::time::Instant, EncodedFrame)>>,
    video_gap: AtomicBool,
    video_overflows: AtomicUsize,
    workers: Vec<JoinHandle<()>>,
}

impl MediaLanes {
    pub(crate) fn spawn(deliver: Deliver) -> Self {
        let (video_tx, video_rx) = sync_channel::<EncodedFrame>(VIDEO_LANE_DEPTH);
        let (audio_tx, audio_rx) = sync_channel::<(std::time::Instant, EncodedFrame)>(AUDIO_LANE_DEPTH);
        let mut workers = Vec::new();
        let video_deliver = Arc::clone(&deliver);
        if let Ok(handle) = thread::Builder::new().name("duo-guest-video".into()).spawn(move || {
            while let Ok(frame) = video_rx.recv() {
                video_deliver(frame);
            }
        }) {
            workers.push(handle);
        }
        if let Ok(handle) = thread::Builder::new().name("duo-guest-audio".into()).spawn(move || {
            // A stalled AudioTrack must not replay a burst of expired Opus.
            // Mark just one gap for PLC when live packets resume.
            let mut skipped = false;
            while let Ok((queued, mut frame)) = audio_rx.recv() {
                if queued.elapsed() > std::time::Duration::from_millis(60) {
                    skipped = true;
                    continue;
                }
                if std::mem::take(&mut skipped) {
                    frame.contiguous = false;
                }
                deliver(frame);
            }
        }) {
            workers.push(handle);
        }
        Self {
            video: Some(video_tx),
            audio: Some(audio_tx),
            video_gap: AtomicBool::new(false),
            video_overflows: AtomicUsize::new(0),
            workers,
        }
    }

    /// Never blocks.
    pub(crate) fn push(&self, frame: EncodedFrame) {
        let is_audio = matches!(frame.codec, MediaCodec::Opus { .. });
        if is_audio {
            if let Some(lane) = &self.audio {
                let _ = lane.try_send((std::time::Instant::now(), frame));
            }
            return;
        }
        let lane = &self.video;
        let Some(lane) = lane.as_ref() else { return };
        // Only the guest network loop produces frames. Attach the gap on enqueue:
        // frames already in the FIFO precede the loss and remain decodable.
        let mut frame = frame;
        if self.video_gap.swap(false, Ordering::Relaxed) {
            frame.contiguous = false;
        }
        match lane.try_send(frame) {
            Ok(()) => {}
            Err(TrySendError::Full(_)) => {
                self.video_gap.store(true, Ordering::Relaxed);
                self.video_overflows.fetch_add(1, Ordering::Relaxed);
            }
            Err(_) => {}
        }
    }

    /// Stops accepting frames, lets the lanes finish what they hold and waits for them.
    pub(crate) fn close(mut self) {
        self.video = None;
        self.audio = None;
        for handle in self.workers.drain(..) {
            let _ = handle.join();
        }
    }
}

struct AndroidGuestSession {
    media: Arc<KotlinMedia>,
    lanes: MediaLanes,
}

impl AndroidGuestSession {
    fn new(media: Arc<KotlinMedia>) -> Self {
        let target = Arc::clone(&media);
        let lanes = MediaLanes::spawn(Arc::new(move |frame| deliver_to_kotlin(&target, frame)));
        Self { media, lanes }
    }
}

impl GuestMediaSession for AndroidGuestSession {
    fn decoder_stats(&self) -> Option<Value> {
        let mut stats = DECODER.try_lock().ok()?.take()?;
        stats["queueDrops"] = Value::from(self.lanes.video_overflows.load(Ordering::Relaxed));
        Some(stats)
    }

    fn push(&self, frame: EncodedFrame) {
        self.lanes.push(frame);
    }

    // The next onGuestMediaStart releases the old decoder. Keep the current
    // AudioTrack on this same peer, but join both old lanes before switching.
    fn reconfigure(self: Box<Self>) {
        self.lanes.close();
        *FEEDBACK.lock().unwrap_or_else(|e| e.into_inner()) = None;
    }

    fn stop(self: Box<Self>) {
        DECODER.lock().unwrap_or_else(|e| e.into_inner()).reset();
        let Self { media, lanes } = *self;
        lanes.close();
        *FEEDBACK.lock().unwrap_or_else(|e| e.into_inner()) = None;
        if let Ok(mut env) = media.vm.attach_current_thread_permanently() {
            let _ = env.call_method(media.callback.as_obj(), "onGuestMediaStop", "()V", &[]);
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
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_setLogDir(mut env: JNIEnv, _class: JClass, path: JString) {
    if let Ok(path) = env.get_string(&path) {
        opennow_duo::session_log::set_log_dir(String::from(path));
    }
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

fn push_guest_input(input: CapturedInput) {
    let queue = GUEST.lock().unwrap_or_else(|e| e.into_inner()).as_ref().map(|g| Arc::clone(&g.input));
    if let Some(queue) = queue {
        queue.push(input);
    }
}

fn clamp_i16(value: jint) -> i16 {
    value.clamp(i32::from(i16::MIN), i32::from(i16::MAX)) as i16
}

/// A key of the guest's keyboard (touch preset or physical), as a Windows virtual key. The host
/// only applies it when it allows the guest's keyboard and mouse.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_key(
    _env: JNIEnv, _class: JClass, virtual_key: jint, modifiers: jint, pressed: jboolean,
) {
    push_guest_input(CapturedInput::Key {
        virtual_key: virtual_key.clamp(0, 0xFFFF) as u16,
        modifiers: modifiers.clamp(0, 0xFFFF) as u16,
        pressed: pressed != 0,
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_mouseMove(_env: JNIEnv, _class: JClass, dx: jint, dy: jint) {
    if dx != 0 || dy != 0 {
        push_guest_input(CapturedInput::MouseMove { delta_x: clamp_i16(dx), delta_y: clamp_i16(dy) });
    }
}

/// GFN mouse buttons: 1 left, 2 middle, 3 right, 4/5 side.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_mouseButton(
    _env: JNIEnv, _class: JClass, button: jint, pressed: jboolean,
) {
    if (1..=5).contains(&button) {
        push_guest_input(CapturedInput::MouseButton { button: button as u8, pressed: pressed != 0 });
    }
}

/// 120 = one notch up.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustDuoGuestBridge_mouseWheel(_env: JNIEnv, _class: JClass, dx: jint, dy: jint) {
    if dx != 0 || dy != 0 {
        push_guest_input(CapturedInput::MouseWheel { delta_x: clamp_i16(dx), delta_y: clamp_i16(dy) });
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

    fn frame(codec: MediaCodec, keyframe: bool, ts: u64) -> EncodedFrame {
        EncodedFrame {
            mid: "0".into(),
            codec,
            data: Arc::from(vec![1u8, 2, 3]),
            frame_index: None,
            timestamp: ts,
            clock_rate_hz: 90_000,
            keyframe,
            contiguous: true,
            ssrc: None,
        }
    }

    #[test]
    fn video_gap_follows_the_lost_frame_not_the_queued_frames() {
        use std::time::Duration;
        let (tx, rx) = mpsc::channel();
        let gate = Arc::new(std::sync::Barrier::new(2));
        let worker = gate.clone();
        let lanes = MediaLanes::spawn(Arc::new(move |f| {
            tx.send((f.timestamp, f.contiguous)).unwrap();
            if f.timestamp == 0 { worker.wait(); }
        }));
        let video = |ts| frame(MediaCodec::Av1, ts == 0, ts);
        let end = VIDEO_LANE_DEPTH as u64;
        lanes.push(video(0));
        assert_eq!(rx.recv_timeout(Duration::from_secs(2)).unwrap(), (0,true));
        for ts in 1..=end+2 { lanes.push(video(ts)); }
        gate.wait();
        for ts in 1..=end {
            assert_eq!(rx.recv_timeout(Duration::from_secs(2)).unwrap(), (ts,true));
        }
        assert_eq!(lanes.video_overflows.load(Ordering::Relaxed), 2);
        lanes.push(video(end+3));
        lanes.push(video(end+4));
        lanes.close();
        assert_eq!(rx.try_iter().collect::<Vec<_>>(), vec![(end+3,false),(end+4,true)]);
    }

    #[test]
    fn stalled_audio_does_not_replay_a_stale_burst() {
        use std::time::Duration;
        let (tx, rx) = mpsc::channel();
        let gate = Arc::new(std::sync::Barrier::new(2));
        let worker = gate.clone();
        let lanes = MediaLanes::spawn(Arc::new(move |f| {
            tx.send((f.timestamp, f.contiguous)).unwrap();
            if f.timestamp == 0 { worker.wait(); }
        }));
        let audio = |ts| frame(MediaCodec::Opus { channels: 2 }, true, ts);
        lanes.push(audio(0));
        assert_eq!(rx.recv_timeout(Duration::from_secs(2)).unwrap(), (0, true));
        for ts in 1..=16 { lanes.push(audio(ts)); }
        std::thread::sleep(Duration::from_millis(120));
        gate.wait();
        lanes.push(audio(17));
        lanes.push(audio(18));
        lanes.close();
        assert_eq!(rx.try_iter().collect::<Vec<_>>(), vec![(17,false),(18,true)]);
    }

    #[test]
    fn slow_video_decoder_never_blocks_push_and_audio_keeps_flowing() {
        use std::time::{Duration, Instant};
        let audio_seen = Arc::new(AtomicUsize::new(0));
        let video_seen = Arc::new(Mutex::new(Vec::<(u64, bool)>::new()));
        let (a, v) = (Arc::clone(&audio_seen), Arc::clone(&video_seen));
        let lanes = MediaLanes::spawn(Arc::new(move |f: EncodedFrame| {
            if matches!(f.codec, MediaCodec::Opus { .. }) {
                a.fetch_add(1, Ordering::SeqCst);
            } else {
                std::thread::sleep(Duration::from_millis(30)); // a stalled decoder
                v.lock().unwrap().push((f.timestamp, f.contiguous));
            }
        }));
        // Stay under the audio lane's depth: the point is that a stalled video decoder never
        // holds audio back, not how fast the audio thread drains a burst.
        let frames = (AUDIO_LANE_DEPTH - 2) as u64;
        let started = Instant::now();
        for ts in 0..frames {
            lanes.push(frame(MediaCodec::H265, ts == 0, ts));
            lanes.push(frame(MediaCodec::Opus { channels: 2 }, true, ts));
        }
        assert!(started.elapsed() < Duration::from_millis(100), "push must not wait for the decoder");
        std::thread::sleep(Duration::from_millis(100));
        assert_eq!(audio_seen.load(Ordering::SeqCst) as u64, frames, "audio is not held behind video");
        lanes.push(frame(MediaCodec::H265, false, frames));
        lanes.close();
        let video = video_seen.lock().unwrap();
        assert!((video.len() as u64) < frames, "overflowing video is dropped, not queued forever");
        assert_eq!(video.last(), Some(&(frames, false)));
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
