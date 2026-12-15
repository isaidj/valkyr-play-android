//! The shared NVST transport hands video and Opus audio to one consumer. Android plays audio on
//! its own worker, and a stalled video decoder must never silence the game, so this splitter
//! never blocks on video: it parks video in a bounded backlog and keeps audio flowing.

use std::collections::VecDeque;
use std::sync::mpsc::{Receiver, RecvTimeoutError, SyncSender, TrySendError};
use std::thread::{self, JoinHandle};
use std::time::Duration;

use opennow_streamer_transport::{EncodedMediaFrame, MediaConsumer};

/// Video frames kept while the decoder catches up (~1 s at 60 fps).
pub(crate) const VIDEO_BACKLOG: usize = 64;

pub(crate) fn is_audio(frame: &EncodedMediaFrame) -> bool {
    frame.channels.is_some() || frame.codec.eq_ignore_ascii_case("opus")
}

/// Runs until the transport closes its sender or the video consumer goes away.
/// `on_video_overflow` runs when old video had to be dropped (the caller requests a keyframe).
pub(crate) fn spawn(
    bundle: Receiver<EncodedMediaFrame>,
    video: SyncSender<EncodedMediaFrame>,
    audio: MediaConsumer,
    on_video_overflow: impl Fn() + Send + 'static,
) -> std::io::Result<JoinHandle<()>> {
    thread::Builder::new().name("nvst-media-demux".into()).spawn(move || {
        let mut backlog: VecDeque<EncodedMediaFrame> = VecDeque::new();
        loop {
            // Flush parked video first, without blocking.
            while let Some(frame) = backlog.pop_front() {
                match video.try_send(frame) {
                    Ok(()) => {}
                    Err(TrySendError::Full(frame)) => {
                        backlog.push_front(frame);
                        break;
                    }
                    Err(TrySendError::Disconnected(_)) => return,
                }
            }
            let wait = if backlog.is_empty() { Duration::from_millis(50) } else { Duration::from_millis(2) };
            match bundle.recv_timeout(wait) {
                Ok(frame) if is_audio(&frame) => {
                    // Audio has its own bounded queue; a full one drops this packet, as before.
                    let _ = audio.try_send(frame);
                }
                Ok(frame) => {
                    if backlog.len() >= VIDEO_BACKLOG {
                        backlog.clear();
                        on_video_overflow();
                    }
                    backlog.push_back(frame);
                }
                Err(RecvTimeoutError::Timeout) => {}
                Err(RecvTimeoutError::Disconnected) => return,
            }
        }
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Arc;
    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::sync::mpsc;

    pub(crate) fn frame(codec: &str, channels: Option<u8>, ts: u64) -> EncodedMediaFrame {
        EncodedMediaFrame {
            mid: "0".into(),
            codec: codec.into(),
            payload: Arc::from([1]),
            frame_index: None,
            sender_timing: None,
            rtp_timestamp: ts,
            clock_rate_hz: 48000,
            channels,
            received_at_us: 0,
            keyframe: false,
            contiguous: true,
            ssrc: None,
        }
    }

    #[test]
    fn audio_keeps_flowing_while_video_decoder_is_stalled() {
        let (bundle_tx, bundle_rx) = mpsc::sync_channel(16);
        let (video_tx, _stalled_decoder) = mpsc::sync_channel(1);
        let (audio_tx, audio_rx) = mpsc::sync_channel(8);
        let _demux = spawn(bundle_rx, video_tx, audio_tx, || {}).unwrap();
        for ts in 0..10 {
            bundle_tx.send(frame("h264", None, ts)).unwrap();
        }
        for ts in 0..16 {
            bundle_tx.send(frame("opus", Some(2), ts)).unwrap();
            assert_eq!(audio_rx.recv_timeout(Duration::from_secs(1)).unwrap().rtp_timestamp, ts);
        }
    }

    #[test]
    fn video_backlog_overflow_drops_old_frames_and_asks_for_keyframe() {
        let (bundle_tx, bundle_rx) = mpsc::sync_channel(VIDEO_BACKLOG * 2);
        let (video_tx, video_rx) = mpsc::sync_channel(1);
        let (audio_tx, _audio_rx) = mpsc::sync_channel(8);
        let keyframes = Arc::new(AtomicUsize::new(0));
        let counter = Arc::clone(&keyframes);
        let _demux = spawn(bundle_rx, video_tx, audio_tx, move || {
            counter.fetch_add(1, Ordering::SeqCst);
        })
        .unwrap();
        for ts in 0..(VIDEO_BACKLOG as u64 + 4) {
            bundle_tx.send(frame("h265", None, ts)).unwrap();
        }
        let deadline = std::time::Instant::now() + Duration::from_secs(2);
        while keyframes.load(Ordering::SeqCst) == 0 && std::time::Instant::now() < deadline {
            thread::sleep(Duration::from_millis(5));
        }
        assert_eq!(keyframes.load(Ordering::SeqCst), 1);
        // The first frame went straight to the decoder slot before the backlog filled.
        assert_eq!(video_rx.recv_timeout(Duration::from_secs(1)).unwrap().rtp_timestamp, 0);
    }

    #[test]
    fn video_is_delivered_in_order_once_the_decoder_drains() {
        let (bundle_tx, bundle_rx) = mpsc::sync_channel(16);
        let (video_tx, video_rx) = mpsc::sync_channel(1);
        let (audio_tx, _audio_rx) = mpsc::sync_channel(8);
        let _demux = spawn(bundle_rx, video_tx, audio_tx, || {}).unwrap();
        for ts in 0..5 {
            bundle_tx.send(frame("av1", None, ts)).unwrap();
        }
        for ts in 0..5 {
            assert_eq!(video_rx.recv_timeout(Duration::from_secs(1)).unwrap().rtp_timestamp, ts);
        }
    }
}
