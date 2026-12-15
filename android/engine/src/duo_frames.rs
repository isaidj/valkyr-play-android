//! Feeds Valkyr Duo from the NVST session: every compressed video frame Android decodes is also
//! offered to the Duo host, which forwards it to the guest without re-encoding.

use opennow_duo::tap;
use opennow_media_types::{EncodedFrame, MediaCodec};
use opennow_streamer_transport::EncodedMediaFrame;

/// Video only: Duo carries the game's picture from NVST; audio stays on the host in this phase.
pub(crate) fn to_encoded_frame(frame: &EncodedMediaFrame) -> Option<EncodedFrame> {
    let codec = match frame.codec.to_ascii_uppercase().as_str() {
        "H264" => MediaCodec::H264,
        "H265" | "HEVC" => MediaCodec::H265,
        "AV1" => MediaCodec::Av1,
        _ => return None,
    };
    Some(EncodedFrame {
        mid: frame.mid.clone(),
        codec,
        data: frame.payload.clone(),
        frame_index: frame.frame_index,
        timestamp: frame.rtp_timestamp,
        clock_rate_hz: frame.clock_rate_hz,
        keyframe: frame.keyframe,
        contiguous: frame.contiguous,
        ssrc: frame.ssrc,
    })
}

/// Cheap when no guest is connected: the tap drops frames while inactive.
pub(crate) fn publish(frame: &EncodedMediaFrame) {
    if let Some(encoded) = to_encoded_frame(frame) {
        tap::publish_if_active(&encoded);
    }
}

/// The Duo host asks for a keyframe when a guest joins or loses a reference picture.
pub(crate) fn poll_duo_keyframe(request: impl FnOnce()) {
    if tap::take_keyframe_request() {
        request();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Arc;

    fn frame(codec: &str, keyframe: bool, contiguous: bool) -> EncodedMediaFrame {
        EncodedMediaFrame {
            mid: "1".into(),
            codec: codec.into(),
            payload: Arc::from([0, 0, 1, 0x40]),
            frame_index: Some(7),
            sender_timing: None,
            rtp_timestamp: 90_000,
            clock_rate_hz: 90_000,
            channels: None,
            received_at_us: 0,
            keyframe,
            contiguous,
            ssrc: Some(42),
        }
    }

    #[test]
    fn h265_access_unit_maps_to_media_frame() {
        let mapped = to_encoded_frame(&frame("H265", true, true)).unwrap();
        assert_eq!(mapped.codec, MediaCodec::H265);
        assert!(mapped.keyframe);
        assert_eq!(mapped.timestamp, 90_000);
        assert_eq!(mapped.frame_index, Some(7));
        assert_eq!(&*mapped.data, &[0, 0, 1, 0x40]);
        assert_eq!(to_encoded_frame(&frame("av1", false, true)).unwrap().codec, MediaCodec::Av1);
        assert_eq!(to_encoded_frame(&frame("H264", false, true)).unwrap().codec, MediaCodec::H264);
    }

    #[test]
    fn opus_is_not_forwarded() {
        let mut audio = frame("opus", false, true);
        audio.channels = Some(2);
        assert!(to_encoded_frame(&audio).is_none());
    }

    #[test]
    fn missing_packets_keep_contiguous_false() {
        // The tap refuses non-contiguous video and asks for a keyframe instead of forwarding it.
        assert!(!to_encoded_frame(&frame("H264", false, false)).unwrap().contiguous);
    }

    #[test]
    fn keyframe_request_from_tap_reaches_nvst() {
        let _subscription = tap::DuoMediaSubscription::subscribe();
        tap::request_keyframe();
        let mut asked = false;
        poll_duo_keyframe(|| asked = true);
        assert!(asked);
        let mut asked_again = false;
        poll_duo_keyframe(|| asked_again = true);
        assert!(!asked_again, "one request, one keyframe");
    }
}
