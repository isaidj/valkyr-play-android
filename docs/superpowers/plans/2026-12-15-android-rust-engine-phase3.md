# Motor Rust Android · Fase 3 (NVST sobre los crates compartidos) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que "Motor de streaming: Rust (beta)" juegue por NVST con el mismo transporte Rust del
escritorio, desde una sola librería `libopennow_engine.so`.

**Architecture:** El código NVST de Android (`android/nvst/src`: JNI, RTSP, audio, micrófono) se
mueve a `android/engine` y deja de usar sus copias de `opennow-streamer-transport/protocol`; usa los
crates del escritorio por git (rev fijado). Las diferencias de API se resuelven siguiendo cómo las
usa `opennow-streamer-core/src/lib.rs` del escritorio. Kotlin carga una sola librería. El ajuste del
motor reemplaza al interruptor NVST.

**Tech Stack:** Rust 2024, jni 0.21, opus/audiopus_sys (CMake vía NDK), Kotlin/Compose, Gradle, CI.

**Spec:** `docs/superpowers/specs/2026-12-15-android-rust-engine-design.md` (Revisión 1)

## Global Constraints

- Se conservan las diferencias de Android de `android/nvst/UPSTREAM.md`: nunca enviar TEARDOWN al
  parar o reconectar, cursor compuesto por el servidor, FPS hasta 360, manejo de partners.
- Nombres JNI sin cambios (`Java_com_opencloudgaming_opennow_NvstBridge_*`): el lado Kotlin del
  transporte NVST no cambia salvo el nombre de la librería.
- `rev` del escritorio único en `android/engine/Cargo.toml` (dependencias + parche str0m).
- Asignaciones solo-WebRTC siguen usando el motor clásico (comportamiento actual de NVST).
- El motor clásico sigue siendo el predeterminado.

## Review Focus

- Ajuste guardado con `experimentalNvst = true` (versiones ≤ 2.9.0) → debe cargar como motor Rust
  → test en Task 3.
- Motor Rust elegido pero la librería no carga en el teléfono → la sesión usa el clásico, sin
  cerrarse → test en Task 3 (`nvstEnabled` falso si `!RustEngine.available`).
- RTT y hápticos: el transporte nuevo no tiene `NvstReceiveEvent::RoundTripTime` ni `ServerInput`;
  el overlay de stats debe seguir mostrando RTT y los mandos seguir vibrando → Task 1 los reconecta
  a la fuente equivalente del escritorio; test de mapeo en Task 1.
- Micrófono: `send_microphone` pasó a `send_microphone_opus`; el micrófono NVST no debe quedar mudo
  → Task 1.
- Fotograma aceptado: `publish_accepted_frame` exige ahora el instante de aceptación; usar el
  instante real de entrega a Kotlin, no `Instant::now()` diferido → Task 1.

---

### Task 1: NVST de Android sobre los crates compartidos

**Files:**
- Move: `android/nvst/src/*` → `android/engine/src/nvst/` (`lib.rs` → `nvst/jni.rs`,
  `nvst_rtsp.rs`, `nvst_rtsp_alliance.rs`, `nvst_rtsp_setup_tests.rs`, `audio_worker.rs`,
  `microphone.rs`); `android/nvst/android-toolchain.cmake`, `OPUS-LICENSE`, `UPSTREAM.md` →
  `android/engine/`.
- Modify: `android/engine/Cargo.toml` (deps `opus = "0.3.1"`, `audiopus_sys = { version = "0.2.2",
  features = ["static"] }`, `opennow-streamer-hid` por git), `android/engine/src/lib.rs`
  (`mod nvst;` y re-export de los símbolos JNI).
- Delete: `android/nvst/` (incluidas las copias de `crates/`).

**Interfaces:**
- Consumes (escritorio, rev fijado): `spawn_nvst_udp_receiver_with_socket(config, media_consumer,
  event_sender, reserved_socket, reserved_rtc, hid_runtime: Arc<HidRuntime>, upstream_ready:
  Option<Receiver<()>>)`, `MediaConsumer`, `NvstReceiveEvent` (sin `RoundTripTime`/`ServerInput`),
  `NvstUdpReceiverControl::send_microphone_opus`, `NvstFeedbackState::publish_accepted_frame(frame,
  bytes, accepted_at: Instant)`.
- Produces: los mismos símbolos JNI `NvstBridge_*` y los mismos callbacks a Kotlin que hoy.

- [ ] **Step 1:** Mover los archivos y apuntar dependencias a los crates compartidos.
- [ ] **Step 2:** Resolver los 8 errores de compilación copiando el uso del escritorio
  (`opennow-streamer-core/src/lib.rs` ~l. 1046 para el receptor; fuente de RTT y hápticos del
  escritorio). Anotar el mapeo en `android/engine/UPSTREAM.md`.
- [ ] **Step 3:** Run `cargo test --locked` en `android/engine`. Expected: pasan los tests movidos
  (`nvst_rtsp_setup_tests`) más `engine_info_reports_version`.
- [ ] **Step 4:** Run `python3 android/scripts/build_engine.py <ndk> <out>`. Expected: 4 `.so`.
- [ ] **Step 5:** Commit.

### Task 2: Una sola librería nativa

**Files:**
- Modify: `android/scripts/build_engine.py` (variables de CMake/Opus de `build_nvst.py`),
  `android/app/build.gradle.kts` (quitar `buildNvst`), `NvstTransport.kt` (`System.loadLibrary("opennow_engine")`),
  `RustEngine.kt` (usa la misma carga), `.github/workflows/valkyr-android-release.yml` (verificar que
  `libopennow_nvst.so` ya no esté y que `libopennow_engine.so` exporte `NvstBridge_run`).
- Delete: `android/scripts/build_nvst.py`.

- [ ] **Step 1:** Cambios anteriores.
- [ ] **Step 2:** `llvm-nm -D` sobre el `.so` arm64 lista `Java_com_opencloudgaming_opennow_NvstBridge_run`
  y `RustEngineBridge_engineInfo`.
- [ ] **Step 3:** Commit.

### Task 3: El ajuste del motor decide NVST

**Files:**
- Modify: `NvstTransport.kt` (`usesNvstTransport` = `settings.engine == StreamEngine.Rust &&
  RustEngine.available`; migración), `Models.kt`, `OpenNowSettingsScreens.kt` (quitar el interruptor
  "NVST Transport"; textos del selector), `GfnApi.kt` / demás usos de `experimentalNvst` pasan por
  una sola propiedad `StreamSettings.nvstEnabled`.
- Test: `StreamEngineSettingTest.kt`.

**Interfaces:**
- `internal val StreamSettings.nvstEnabled: Boolean` = `engine == StreamEngine.Rust` (todas las
  lecturas de `experimentalNvst` usan esto; `experimentalNvst` queda solo para leer ajustes viejos).
- Migración en `withCurrentNvstOptInDefault` (versión 2): `experimentalNvst == true` →
  `streamEngine = "rust"`, `experimentalNvst = false`.
- Descripción del selector con Rust: "Usa NVST, el protocolo nativo de NVIDIA, con el motor del
  escritorio. Si el servidor solo acepta WebRTC, se usa el motor clásico."

- [ ] **Step 1:** Tests `legacyNvstOptInMigratesToRustEngine`, `rustEngineEnablesNvst`,
  `classicEngineDisablesNvst`.
- [ ] **Step 2:** Implementar; ejecutar los tests en CI (`StreamEngineSettingTest`, `ValkyrDuoTest`
  y los tests NVST existentes que usen `experimentalNvst`).
- [ ] **Step 3:** Versión 2.10.0 (versionCode 239), commit, push; CI publica.
