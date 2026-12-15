# Motor Rust Android · Fases 1–2 (base + extracción) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que los crates de Valkyr Duo del escritorio sean portables y que Android compile una librería
nativa nueva (`libopennow_engine.so`) que los usa, con un ajuste "Motor de streaming" sin efecto aún.

**Architecture:** En el repo de escritorio (`valkyr-play-desktop`, rama `valkyr-play-macos`) se mueven
los tipos de medios compartidos y Duo a dos crates sin dependencias de escritorio
(`opennow-media-types`, `opennow-duo`); `opennow-streamer-platform` y `opennow-streamer-core`
re-exportan con las mismas rutas para que nada cambie. Android depende de esos crates por git fijado a
un commit y los envuelve en `android/engine` (cdylib + JNI).

**Tech Stack:** Rust 2024 / Cargo workspaces, str0m (vendorizado), jni 0.21, NDK 28.2.13676358,
Gradle (Kotlin DSL), GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-15-android-rust-engine-design.md`

## Global Constraints

- El escritorio no cambia de comportamiento: `cargo test` del workspace de escritorio debe dar los
  mismos resultados antes y después (core 264, platform 235 + 5 ignorados, transport 526).
- Las rutas públicas existentes (`opennow_streamer_platform::{CapturedInput, EncodedFrame,
  MediaCodec, DuoInputArbiter, duo_tap, ...}` y `opennow_streamer_core::{valkyr_duo,
  valkyr_duo_guest}`) siguen compilando sin cambios en `opennow-streamer-ffi`.
- Android consume `isaidj/valkyr-play-desktop` por `git + rev` (commits publicados de
  `valkyr-play-macos`) y replica el parche `str0m = vendor/str0m` con el mismo origen git.
- ABIs Android: arm64-v8a, armeabi-v7a, x86_64, x86 (como `scripts/build_nvst.py`), API 23 en el
  enlazador.
- Para bindgen en Android: `BINDGEN_EXTRA_CLANG_ARGS_<target>="--sysroot=<ndk>/toolchains/llvm/prebuilt/<host>/sysroot --target=<clang_target>23"`.
- El motor clásico (`org.webrtc`) sigue siendo el predeterminado; el ajuste nuevo vale `"classic"`
  por defecto.
- Copias de texto en español, como el resto de la app.

## Review Focus

- Un ajuste guardado por una versión anterior (sin el campo nuevo) debe cargarse como `"classic"` →
  test en Task 5.
- Un valor desconocido en el ajuste (p. ej. `"vulkan"` de una versión futura) debe tratarse como
  `"classic"`, nunca romper la carga → test en Task 5.
- Si `libopennow_engine.so` falta o no carga en un teléfono, la app no debe cerrarse: el motor Rust
  se reporta como no disponible y se usa el clásico → test en Task 4.
- El escritorio sigue reenviando frames a Duo igual (contigüidad, keyframes): los tests de
  `duo_tap` se mueven con el módulo y deben pasar sin editar sus aserciones → Task 2.
- El APK debe contener la librería para las 4 ABIs; si una falta, la CI debe fallar → Task 4.

---

### Task 1: Crate `opennow-media-types` (repo escritorio)

**Files:**
- Create: `native/opennow-streamer/crates/opennow-media-types/Cargo.toml`, `src/lib.rs`
- Modify: `native/opennow-streamer/Cargo.toml` (members), `crates/opennow-streamer-platform/Cargo.toml`,
  `crates/opennow-streamer-platform/src/media.rs`, `crates/opennow-streamer-platform/src/lib.rs`

**Interfaces:**
- Produces: `opennow_media_types::{MediaCodec, EncodedFrame, CapturedInput, StreamShortcutAction}`
  con las mismas definiciones, derives e `impl` que hoy tienen en `platform/src/media.rs`
  (incluido `StreamShortcutAction::protocol_name`). Depende solo de `opennow-streamer-protocol`.

- [ ] **Step 1:** Mover las cuatro definiciones (y sus `impl` propios) de `media.rs` al crate nuevo;
  en `media.rs` dejar `pub use opennow_media_types::{MediaCodec, EncodedFrame, CapturedInput,
  StreamShortcutAction};`.
- [ ] **Step 2:** Run `cargo test -q --workspace` en `native/opennow-streamer`. Expected: mismos
  conteos que en Global Constraints, 0 fallos.
- [ ] **Step 3:** Run `cargo build -q -p opennow-media-types --target aarch64-linux-android` (con el
  entorno NDK). Expected: compila.
- [ ] **Step 4:** Commit `refactor: tipos de medios compartidos en opennow-media-types`.

### Task 2: Crate `opennow-duo` con `duo_tap` y `duo_arbiter` (repo escritorio)

**Files:**
- Create: `crates/opennow-duo/Cargo.toml`, `src/lib.rs`, `src/tap.rs` (antes `platform/src/duo_tap.rs`),
  `src/arbiter.rs` (antes `platform/src/duo_arbiter.rs`)
- Modify: `crates/opennow-streamer-platform/src/lib.rs`, `src/media.rs` (llamadas `crate::duo_tap::`)

**Interfaces:**
- Consumes: `opennow_media_types::{EncodedFrame, MediaCodec, CapturedInput}`.
- Produces: `opennow_duo::tap` (las mismas funciones públicas: `publish_if_active`,
  `take_resync_request`, `request_keyframe`, `take_keyframe_request`, `DuoMediaSubscription`,
  `DuoEncodedFrame`) y `opennow_duo::arbiter` (todo lo que hoy re-exporta `platform/src/lib.rs:29`).
  `platform` hace `pub use opennow_duo::tap as duo_tap;` y re-exporta los mismos nombres del árbitro.

- [ ] **Step 1:** Mover los dos módulos con sus `mod tests` intactos; ajustar `use crate::media::` a
  `opennow_media_types::`.
- [ ] **Step 2:** Run `cargo test -q -p opennow-duo`. Expected: los tests movidos pasan sin cambiar
  aserciones.
- [ ] **Step 3:** Run `cargo test -q --workspace`. Expected: conteos de Global Constraints (los tests
  movidos ahora cuentan en `opennow-duo`; el total de workspace no baja).
- [ ] **Step 4:** Commit `refactor: duo_tap y árbitro en el crate portable opennow-duo`.

### Task 3: Anfitrión e invitada Duo dentro de `opennow-duo` (repo escritorio)

**Files:**
- Create: `crates/opennow-duo/src/host.rs` (antes `core/src/valkyr_duo.rs`),
  `crates/opennow-duo/src/guest.rs` (antes `core/src/valkyr_duo_guest.rs`),
  `crates/opennow-duo/src/media.rs` (traits), `crates/opennow-duo/assets/valkyr-duo-web.html` (movido)
- Modify: `crates/opennow-streamer-core/src/lib.rs` (`pub use opennow_duo::{host as valkyr_duo, guest as valkyr_duo_guest};`
  más el adaptador), `crates/opennow-streamer-core/src/duo_media.rs` (nuevo, adaptador desktop)

**Interfaces:**
- Produces, en `opennow_duo::media`:
  - `pub trait GuestMediaSink: Send + Sync { fn start(&self, codec: MediaCodec) -> Result<(), String>; fn submit(&self, frame: EncodedFrame); fn stop(&self); fn feedback(&self) -> Option<GuestMediaFeedback>; }`
  - `pub struct GuestMediaFeedback { pub has_video: bool, pub keyframe_needed: bool }`
  - `pub trait GuestInputSource: Send + Sync { fn drain(&self) -> Vec<CapturedInput>; }`
- `ValkyrDuoGuest::new` recibe `Option<Arc<dyn GuestMediaSink>>` y `Arc<dyn GuestInputSource>` en
  lugar de `Option<MediaRuntime>` / `Arc<CapturedInputQueue>`; el resto de la API pública queda igual.
- Core implementa ambos traits sobre `MediaRuntime` y `CapturedInputQueue` en `duo_media.rs`,
  reproduciendo exactamente las llamadas que hoy hace `valkyr_duo_guest.rs` (líneas ~319 y ~798).
- `opennow-duo` depende de `tungstenite`, `qrcode`, `serde_json`, `opennow-streamer-transport`,
  `opennow-media-types`; **no** de `opennow-streamer-platform`.

- [ ] **Step 1:** Mover `host.rs` (sin cambios de lógica; sus tests incluidos, p. ej.
  `avatar_ids_are_sanitized`).
- [ ] **Step 2:** Definir los traits, mover `guest.rs` y reemplazar los usos de `MediaRuntime` /
  `CapturedInputQueue` por los traits.
- [ ] **Step 3:** Escribir el adaptador de core y conectar `opennow-streamer-ffi` sin cambiar sus
  llamadas.
- [ ] **Step 4:** Run `cargo test -q --workspace`. Expected: 0 fallos, total de tests no menor que
  antes de la Task 1.
- [ ] **Step 5:** Run `cargo build -q -p opennow-duo --target aarch64-linux-android`. Expected:
  compila (prueba de portabilidad de todo Duo).
- [ ] **Step 6:** Commit, push a `valkyr-play-macos` y anotar el hash como `DESKTOP_REV` para la Task 4.
  CI de escritorio (macOS + Windows) en verde antes de seguir.

### Task 4: Crate `android/engine` y build en Gradle/CI (repo Android)

**Files:**
- Create: `android/engine/Cargo.toml`, `android/engine/src/lib.rs`, `android/scripts/build_engine.py`,
  `android/app/src/main/java/com/opencloudgaming/opennow/RustEngine.kt`
- Modify: `android/app/build.gradle.kts` (tarea `buildEngineJni` análoga a la de `nvst`, salida en
  `generated/engineJniLibs`), `.github/workflows/valkyr-android-release.yml` (verificación de ABIs)

**Interfaces:**
- `Cargo.toml`: `[lib] name = "opennow_engine", crate-type = ["cdylib", "rlib"]`; deps `jni = "0.21"`,
  `serde_json`, `opennow-duo`, `opennow-media-types`, `opennow-streamer-transport`,
  `opennow-streamer-protocol` por `git = "https://github.com/isaidj/valkyr-play-desktop", rev = DESKTOP_REV`;
  `[patch.crates-io] str0m = { git = "https://github.com/isaidj/valkyr-play-desktop", rev = DESKTOP_REV }`.
- JNI: `Java_com_opencloudgaming_opennow_RustEngineBridge_engineInfo(env, _class) -> jstring` que
  devuelve `{"engine":"opennow-engine","version":"<CARGO_PKG_VERSION>","desktopRev":"<DESKTOP_REV>"}`.
- Kotlin: `internal object RustEngine { val available: Boolean; fun info(): String? }`; `available`
  es `false` si `System.loadLibrary("opennow_engine")` lanza `UnsatisfiedLinkError` (nunca propaga).
- `build_engine.py` = `build_nvst.py` cambiando manifest/target dir/nombre de `.so` y agregando
  `BINDGEN_EXTRA_CLANG_ARGS_<target>`.

- [ ] **Step 1:** Test Rust `engine_info_reports_version` en `src/lib.rs` (función pura
  `engine_info_json() -> String` usada por el JNI; aserción: el JSON parsea y `engine ==
  "opennow-engine"`).
- [ ] **Step 2:** Run `cargo test -q` en `android/engine`. Expected: FAIL (función no existe), luego
  implementar y PASS.
- [ ] **Step 3:** Run `python3 android/scripts/build_engine.py <ndk> /tmp/engine-out` localmente.
  Expected: `libopennow_engine.so` en las 4 carpetas de ABI.
- [ ] **Step 4:** Test JVM `rustEngineUnavailableDoesNotThrow` en `app/src/test/...`: en JVM la
  librería no existe, así que `RustEngine.available == false` y `RustEngine.info() == null`.
- [ ] **Step 5:** Paso de CI tras armar el APK:
  `for abi in arm64-v8a armeabi-v7a x86_64 x86; do unzip -l "$APK" "lib/$abi/libopennow_engine.so" >/dev/null || { echo "::error::missing $abi"; exit 1; }; done`.
- [ ] **Step 6:** Commit.

### Task 5: Ajuste "Motor de streaming" (repo Android)

**Files:**
- Modify: `android/app/src/main/java/com/opencloudgaming/opennow/Models.kt` (campo en `StreamSettings`),
  `OpenNowSettingsPanels.kt` (selector), `OpenNowViewModel.kt` (setter)
- Test: `android/app/src/test/java/com/opencloudgaming/opennow/StreamEngineSettingTest.kt`

**Interfaces:**
- `enum class StreamEngine(val wire: String) { Classic("classic"), Rust("rust") }` con
  `companion fun fromWire(raw: String?): StreamEngine` (desconocido o nulo → `Classic`).
- `StreamSettings.streamEngine: String = "classic"`; propiedad `StreamSettings.engine: StreamEngine`.
- Selector "Motor de streaming": opciones "Clásico" y "Rust (beta)". Si `!RustEngine.available`, la
  opción Rust aparece deshabilitada con el texto "No disponible en este dispositivo". Debajo, cuando
  está en Rust: "En esta versión solo prepara el motor nuevo; el juego sigue usando el motor clásico."

- [ ] **Step 1:** Tests: `legacySettingsWithoutEngineLoadAsClassic` (JSON sin el campo →
  `Classic`), `unknownEngineValueFallsBackToClassic` (`"vulkan"` → `Classic`),
  `rustEngineRoundTrips` (`"rust"` → `Rust` → serializa `"rust"`).
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*StreamEngineSettingTest*'` (en CI).
  Expected: FAIL → implementar → PASS.
- [ ] **Step 3:** Commit; subir versión a 2.9.0 (versionCode 238) y publicar por la CI de release.

### Task 6: Línea base de rust-anything (repo Android)

**Files:**
- Create: `rust/MAP.md`, `rust/RULES.md` (vía `rust-anything rules`), `rust/DECISIONS.md`
  (ADR-001..ADR-007 = las siete respuestas de la revisión del diseño).

- [ ] **Step 1:** Run `rust-anything doctor` y `rust-anything analyze android --whole-app` (o la ruta
  que acepte). Guardar el resultado resumido en `rust/MAP.md` con las unidades de las fases 3–5:
  `StreamInputEncoder`, `ValkyrDuoProtocol`, `ValkyrDuoArbiter`, estado `open`.
- [ ] **Step 2:** Commit `docs(rust): mapa y reglas iniciales del port`.
