//! Valkyr Play Android streaming engine (beta).
//!
//! Wraps the crates shared with the desktop app (Valkyr Duo, WebRTC transport) behind JNI.
//! Phase 1 only reports what was built; later phases add the GFN session and Duo.

mod duo_frames;
mod duo_guest;
mod duo_host;
mod nvst;

use jni::JNIEnv;
use jni::objects::JClass;
use jni::sys::jstring;

/// Commit of valkyr-play-desktop the shared crates come from (keep in sync with Cargo.toml).
pub const DESKTOP_REV: &str = "57dd1000355d1e8e1a124e5be1f102c872fc5035";

/// What the engine is and which shared code it carries, for logs and the settings screen.
pub fn engine_info_json() -> String {
    serde_json::json!({
        "engine": "opennow-engine",
        "version": env!("CARGO_PKG_VERSION"),
        "desktopRev": DESKTOP_REV,
        "duoProtocol": opennow_duo::host::sanitize_avatar_id("zorro-1") == "zorro-1",
    })
    .to_string()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_opencloudgaming_opennow_RustEngineBridge_engineInfo(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    match env.new_string(engine_info_json()) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn engine_info_reports_version() {
        let info: serde_json::Value = serde_json::from_str(&engine_info_json()).unwrap();
        assert_eq!(info["engine"], "opennow-engine");
        assert_eq!(info["desktopRev"], DESKTOP_REV);
        assert_eq!(info["duoProtocol"], true);
    }
}
