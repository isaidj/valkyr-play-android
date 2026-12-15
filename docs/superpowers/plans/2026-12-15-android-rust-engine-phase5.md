# Motor Rust Android · Fase 5 (invitada Duo en Rust) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Con "Motor Rust (beta)", la invitada Duo en Android usa la invitada del escritorio
(`opennow_duo::guest`): señalización, WebRTC (str0m), canal de input y reconexión iguales al Mac.

**Architecture:** `android/engine/src/duo_guest.rs` implementa `GuestMediaRuntime`/`GuestMediaSession`
entregando cada frame (video y Opus) a Kotlin por JNI con la misma firma que NVST
(`onNativeMedia(codec, ByteBuffer, tsNs, keyframe, contiguous): Boolean`), y `GuestInputSource` con
una cola que Kotlin llena (`gamepad(...)`). Kotlin: `RustDuoGuestMedia` decodifica con
`OpenNowVideoDecoderFactory` hacia el `SurfaceViewRenderer` de la pantalla y reproduce Opus con
`NvstAudioOutput`; `ValkyrDuoGuestClient` delega en el motor cuando el motor Rust está elegido y
disponible, sin cambiar `ValkyrDuoScreens.kt` salvo el parámetro que elige el motor.

**Spec:** `docs/superpowers/specs/2026-12-15-android-rust-engine-design.md`

## Global Constraints
- Comandos del escritorio: `join` (`codeOrInvite`, `relayUrl`, `nickname`, `avatar`, `controllerOnly`),
  `leave`, `request-control`, `panic-handoff`, `laser-ping`; eventos `valkyr-duo-guest-event`
  (`status`, `banner`, `request-response`, `laser-ping`, `rtt`, `media-ready`, `error`, `stopped`).
- Motor Clásico: la invitada Kotlin de siempre.
- La invitada solo controla con mando (igual que hoy en Android).

## Review Focus
- Frame no contiguo o decodificador rechazando → pedir keyframe al anfitrión → test Kotlin
  `guestDecoderAsksKeyframeAfterGap` (lógica pura `GuestDecodeGate`).
- Estado neutro del mando al soltar → nunca perderse (la invitada Rust lo manda por el canal fiable).
- Evento `status` del escritorio → estado de UI (`hostConnected`, `hostAvatar`, `canControl`,
  `hasVideo`, `rttMs`) → test `guestStatusEventMapsToUiState`.
- Salir de la sala → detener decodificador y audio, liberar el renderer → `stopped` limpia el estado.
- Librería ausente → invitada Kotlin → `guestUsesRust(false, ...) == false`.

### Task 1: Invitada en el motor (Rust)
- [ ] `duo_guest.rs` + JNI `RustDuoGuestBridge` (`start(callback)`, `command(json)`,
  `gamepad(controllerId, bitmap, buttons, lt, rt, lx, ly, rx, ry)`, `mediaFeedback(kind)`, `stop()`).
- [ ] Tests: cola de input → `GuestInputSource::take`; feedback `0` → `RequestKeyframe`.
- [ ] `cargo test --locked`; build arm64; símbolos JNI.

### Task 2: Kotlin
- [ ] `RustDuoGuest.kt`: bridge, `RustDuoGuestMedia` (video + audio), `withRustGuestEvent`,
  `GuestDecodeGate`, `guestUsesRust(useRustEngine, rustAvailable)`.
- [ ] `ValkyrDuoGuestClient(useRust)` delega `connect/disconnect/requestControl/panicHandoff/
  sendLaserPing/sendGamepad/setControllerOnlyLocal/attachVideoRenderer`.
- [ ] Tests JVM; CI; versión 2.12.0.
