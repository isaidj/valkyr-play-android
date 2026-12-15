//! Replays ../recording.jsonl (the ORIGINAL Kotlin StreamInputEncoder) against the Rust encoder
//! the Android Duo host uses (opennow_duo::input_packet::captured_input_packet).
//! Differences the port is allowed to keep are listed in rust/RULES.md and asserted here.

#[cfg(test)]
mod tests {
    use opennow_duo::input_packet::captured_input_packet;
    use opennow_media_types::CapturedInput;
    use serde_json::Value;

    fn hex(bytes: &[u8]) -> String {
        bytes.iter().map(|b| format!("{b:02x}")).collect()
    }

    fn port(case: &Value) -> Option<CapturedInput> {
        let n = |k: &str| case[k].as_i64().unwrap();
        Some(match case["kind"].as_str()? {
            "gamepad" => CapturedInput::Gamepad {
                controller_id: n("controller") as u8,
                bitmap: n("bitmap") as u16,
                buttons: n("buttons") as u16,
                left_trigger: n("lt") as u8,
                right_trigger: n("rt") as u8,
                left_stick_x: n("lx") as i16,
                left_stick_y: n("ly") as i16,
                right_stick_x: n("rx") as i16,
                right_stick_y: n("ry") as i16,
            },
            "key" => CapturedInput::Key {
                virtual_key: n("vk") as u16,
                modifiers: n("modifiers") as u16,
                pressed: case["pressed"].as_bool().unwrap(),
            },
            "mouse_move" => CapturedInput::MouseMove { delta_x: n("dx") as i16, delta_y: n("dy") as i16 },
            "mouse_button" => CapturedInput::MouseButton { button: n("button") as u8, pressed: case["pressed"].as_bool().unwrap() },
            "mouse_wheel" => CapturedInput::MouseWheel { delta_x: 0, delta_y: n("dy") as i16 },
            _ => return None,
        })
    }

    /// Bytes compared: everything but the timestamp. Gamepad/key timestamps are recorded as 0;
    /// mouse packets carry the Kotlin clock, so their last 8 bytes are excluded.
    fn comparable(kind: &str, packet_hex: &str) -> String {
        match kind {
            "gamepad" | "key" => packet_hex.to_owned(),
            _ => packet_hex[..packet_hex.len() - 16].to_owned(),
        }
    }

    /// RULES.md: the Kotlin key packet carries the scan code at bytes 8..10; the desktop encoder
    /// (CapturedInput::Key has no scan code) sends 0 there. Accepted per ADR-001.
    fn accepted_difference(case: &Value, original: &str, port: &str) -> bool {
        case["kind"] == "key" && original.len() == port.len() && original[..16] == port[..16] && original[20..] == port[20..]
    }

    #[test]
    fn rust_encoder_matches_recorded_kotlin_encoder() {
        let recording = include_str!("../../recording.jsonl");
        let (mut same, mut accepted, mut different) = (0, 0, Vec::new());
        for line in recording.lines() {
            let case: Value = serde_json::from_str(line).unwrap();
            let kind = case["kind"].as_str().unwrap();
            let input = port(&case).expect("every recorded kind is ported");
            let original = comparable(kind, case["hex"].as_str().unwrap());
            let ported = comparable(kind, &hex(&captured_input_packet(input, 0)));
            if original == ported {
                same += 1;
            } else if accepted_difference(&case, &original, &ported) {
                accepted += 1;
            } else {
                different.push(format!("{line}\n  port: {ported}"));
            }
        }
        println!("cases: {} identical, {} accepted differences, {} unexpected", same, accepted, different.len());
        assert!(different.is_empty(), "unexpected differences:\n{}", different.join("\n"));
        assert!(same >= 100, "too few identical cases ({same})");
    }
}
