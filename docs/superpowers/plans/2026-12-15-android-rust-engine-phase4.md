# Motor Rust Android · Fase 4 (anfitrión Duo sin recodificar) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Con "Motor Rust (beta)", el anfitrión Duo de Android reenvía a la invitada los frames
comprimidos de NVST sin recodificar, con el anfitrión Duo del escritorio (`opennow-duo::host`).

**Architecture:** El anfitrión Duo corre dentro de `libopennow_engine.so`: los frames que NVST entrega
a Kotlin también se publican en `opennow_duo::tap`; el input que el árbitro deja pasar de la invitada
se codifica con el codificador del escritorio y entra directo al control NVST. Kotlin conserva la UI
(`ValkyrDuoHostDialog`) y habla con el motor por JNI con los mismos comandos/eventos JSON que el Qt
del escritorio. El mando local del anfitrión pasa por el árbitro de Rust cuando el anfitrión Rust
está activo.

**Tech Stack:** Rust (opennow-duo, str0m vendorizado), jni 0.21, Kotlin, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-15-android-rust-engine-design.md` (Revisión 1)

## Global Constraints

- Comandos/eventos JSON idénticos a los del escritorio (`opennow-streamer-ffi`): `action` = `start`,
  `stop`, `set-mode`, `set-turn`, `set-characters`, `set-allow-guest-kb-mouse`, `set-video-mode`,
  `respond-control-request`, `laser-ping`; eventos `type = "valkyr-duo-event"`.
- El escritorio no cambia de comportamiento (tests del workspace; CI con `[no-release]`).
- Motor Clásico: el anfitrión Duo de Kotlin (con recodificación) sigue igual (ADR-005).
- Relay por defecto: el que resuelve `ValkyrDuoRemoteConfig` en Kotlin, pasado en `relayUrl`.

## Review Focus

- La invitada entra antes de que llegue el primer keyframe de NVST → debe recibir video en cuanto
  llegue uno (el tap pide keyframe a NVST) → test en Task 2.
- NVST pierde paquetes (frame no contiguo) → no reenviar el frame roto; pedir keyframe → cubierto
  por los tests existentes de `tap` + test de conversión en Task 2.
- La sesión NVST termina con la invitada conectada → el anfitrión Duo se detiene y libera el mando
  (árbitro `deactivate`) → test en Task 3.
- El anfitrión abre Duo con motor Rust pero la sesión es WebRTC clásica (asignación solo-WebRTC) →
  usar el anfitrión Kotlin de siempre → test en Task 4 (`duoHostImplementation`).
- Mando del anfitrión en modo Relevo cuando es turno de la invitada → no debe llegar al juego →
  test en Task 3 (filtro por el árbitro de Rust).

---

### Task 1: Comandos Duo y codificador de input portables (repo escritorio)

**Files:**
- Create: `crates/opennow-duo/src/commands.rs` (desde `opennow-streamer-ffi/src/lib.rs`:
  `duo_reply`, `handle_valkyr_duo_command`, `handle_valkyr_duo_guest_command`),
  `crates/opennow-duo/src/input_packet.rs` (desde `opennow-streamer-core/src/lib.rs`:
  `captured_input_packet` y lo que use: `tune_relative_mouse`, `input_tuning`).
- Modify: `opennow-streamer-ffi/src/lib.rs`, `opennow-streamer-core/src/lib.rs` (usan los movidos).

**Interfaces:**
- `pub fn handle_host_command(host: &mut ValkyrDuoHostManager, raw: &Value) -> Value`
- `pub fn handle_guest_command(guest: &mut ValkyrDuoGuestManager, host: &mut ValkyrDuoHostManager, raw: &Value) -> Value`
- `pub fn captured_input_packet(input: CapturedInput, timestamp_us: u64) -> Vec<u8>` (misma salida).

- [ ] **Step 1:** Mover con sus tests; desktop sin cambios de lógica.
- [ ] **Step 2:** `cargo test -q --workspace` → mismos 1523 (o más, nunca menos) en verde; build
  `opennow-duo` para Android.
- [ ] **Step 3:** Commit `[no-release]`, push, nuevo `DESKTOP_REV`.

### Task 2: Frames NVST hacia el tap de Duo (motor Android)

**Files:**
- Create: `android/engine/src/duo_frames.rs`
- Modify: `android/engine/src/nvst/mod.rs` (publicar tras `deliver_frame`, atender
  `tap::take_keyframe_request()` en el bucle → `feedback.request_keyframe()`), `Cargo.toml` (nuevo rev).

**Interfaces:**
- `pub(crate) fn to_encoded_frame(frame: &EncodedMediaFrame) -> Option<EncodedFrame>`: `codec`
  `"H264"|"H265"|"AV1"` (sin distinguir mayúsculas) → `MediaCodec`; Opus → `None` (Duo lleva solo
  video desde NVST en esta fase); copia `mid`, `payload`, `frame_index`, `rtp_timestamp`,
  `clock_rate_hz`, `keyframe`, `contiguous`, `ssrc`.

- [ ] **Step 1:** Tests `h265_access_unit_maps_to_media_frame`, `opus_is_not_forwarded`,
  `missing_packets_keep_contiguous_false`, `keyframe_request_from_tap_reaches_nvst` (tap activo +
  `request_keyframe()` → el bucle llama al callback de keyframe; lógica extraída a
  `fn poll_duo_keyframe(request: impl Fn())`).
- [ ] **Step 2:** Implementar; `cargo test --locked` en verde.
- [ ] **Step 3:** Commit.

### Task 3: Anfitrión Duo dentro del motor + JNI (motor Android)

**Files:**
- Create: `android/engine/src/duo_host.rs`
- Modify: `android/engine/src/lib.rs`, `android/engine/src/nvst/mod.rs` (registrar el control NVST
  activo en un `static ACTIVE_NVST: Mutex<Option<NvstUdpReceiverControl>>`; limpiarlo al parar, y al
  parar detener el anfitrión Duo).

**Interfaces:**
- JNI (clase Kotlin `RustDuoBridge`):
  - `start(callback: Any)` registra el objeto que recibe `onDuoEvent(json: String)`.
  - `command(json: String): String` → `opennow_duo::commands::handle_host_command`.
  - `filterHostGamepad(controllerId, bitmap, buttons, lt, rt, lx, ly, rx, ry): IntArray?` →
    `DuoInputArbiter::filter_host_input` (`null` = bloqueado; arreglo de 9 = estado a enviar).
  - `stop()`.
- `submit_input` del anfitrión: `captured_input_packet(input, ts)` → `ACTIVE_NVST.queue_input(bytes, false)`.

- [ ] **Step 1:** Tests sin JNI: `routed_guest_input_reaches_active_nvst_control` (con un control
  falso detrás de un trait `InputSink`), `host_gamepad_blocked_on_guest_turn_in_relay`,
  `nvst_stop_deactivates_duo_and_releases_input`.
- [ ] **Step 2:** Implementar; `cargo test --locked`; `build_engine.py` (4 ABIs) y `llvm-nm` muestra
  los símbolos `RustDuoBridge_*`.
- [ ] **Step 3:** Commit.

### Task 4: Kotlin usa el anfitrión Rust cuando corresponde

**Files:**
- Create: `android/app/src/main/java/com/opencloudgaming/opennow/RustDuoHost.kt`
- Modify: `ValkyrDuoCore.kt` (interfaz `DuoHostInputFilter` que implementa `ValkyrDuoArbiter`),
  `Streaming.kt` (`setDuoHost` recibe `DuoHostInputFilter`; expone `usingNvst`),
  `OpenNowStreamSurface.kt` (elige implementación), `ValkyrDuoScreens.kt` (sin cambios de UI).
- Test: `android/app/src/test/.../RustDuoHostTest.kt`

**Interfaces:**
- `internal interface DuoHostInputFilter { val active: Boolean; fun filterHostGamepad(controllerId: Int, bitmap: Int, snapshot: DuoGamepadSnapshot): DuoRoutedInput.Gamepad? }`
- `internal fun duoHostImplementation(engine: StreamEngine, nvstSession: Boolean, rustAvailable: Boolean): DuoHostImplementation` (`Rust` solo si las tres condiciones; si no `Kotlin`).
- `RustDuoHost` expone el mismo `StateFlow<ValkyrDuoHostUiState>` y los mismos métodos públicos que
  `ValkyrDuoHostClient` que usa `ValkyrDuoHostDialog` (`start`, `stop`, `setMode`, `setTurn`,
  `setCharacters`, `setVideoMode`, `setAllowGuestKbMouse`, `respondControlRequest`, `sendLaser`),
  traduciendo eventos `valkyr-duo-event` a ese estado.

- [ ] **Step 1:** Tests: `rustHostOnlyWithRustEngineNvstAndLibrary`, `statusEventMapsToHostUiState`
  (JSON de `status` del escritorio → `guestConnected`, `guestName`, `guestAvatar`, `rttMs`,
  `transportPath`).
- [ ] **Step 2:** Implementar; tests en CI.
- [ ] **Step 3:** Versión 2.11.0 (240), commit, push.

### Task 5: Gate de rust-anything del input

**Files:**
- Create: `rust/units/input-encoder/` (unidad de rust-anything: Kotlin `StreamInputEncoder`
  gamepad/teclado/ratón vs Rust `captured_input_packet` / codificador de mando del escritorio).

- [ ] **Step 1:** `rust-anything bridge`/`record` sobre las funciones puras del codificador Kotlin
  (sin `android.os`), `diff` contra Rust.
- [ ] **Step 2:** Cada diferencia: corregir o registrar en `rust/RULES.md` (ADR-001/006). `gate` en
  verde; actualizar `rust/MAP.md`.
- [ ] **Step 3:** Commit.
