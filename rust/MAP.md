# Mapa del port a Rust (motor Android)

Objetivo: el motor de streaming de Android usa los crates Rust del escritorio (ver
`docs/superpowers/specs/2026-12-15-android-rust-engine-design.md`). La UI sigue en Kotlin.
Decisiones: `DECISIONS.md`. Reglas de equivalencia aceptadas: `RULES.md`.
Análisis completo de rust-anything: `research/analyze-2026-12-15.md` (267 archivos, 260 unidades;
la mayoría de "blocked" son UI/SDK de Android que no se portan, ADR-003).

## Unidades del port (las que pasan de Kotlin a Rust)

| Unidad Kotlin | Equivalente Rust | Fase | Estado | Notas del análisis |
| --- | --- | --- | --- | --- |
| `StreamInputEncoder.kt` | `opennow-streamer-transport` (codificador de input del escritorio) | 3 | open | blocked por `android.os`: grabar la lógica pura de codificación (sin `android.os`) |
| `ValkyrDuoCore.kt` (`ValkyrDuoProtocol`, `ValkyrDuoArbiter`) | `opennow-duo::{host, arbiter}` | 4 | open | caution (concurrencia): grabar las funciones puras de protocolo y el árbitro con reloj inyectado |
| `ValkyrDuoRuntime.kt` (host/guest) | `opennow-duo::{host, guest}` | 4–5 | open | se reemplaza por fachada fina sobre el motor (UI StateFlow intacto) |
| Sesión GFN en `Streaming.kt` (`org.webrtc`) | `opennow-streamer-transport::webrtc` + sesión GFN | 3 | open | no se graba: depende de `org.webrtc`; se valida en dispositivo con `duo_diag`/stats |

## Hecho

- Fase 1–2 (2026-12-15): `opennow-media-types` y `opennow-duo` portables en el escritorio
  (commits fadc1e65, 5e64da5d, cc7807df; 1523 tests sin cambios). `android/engine`
  (`libopennow_engine.so`, 4 ABIs) y ajuste "Motor de streaming" en Android 2.9.0.

## Fuera de alcance

- UI Compose, CloudMatch/GfnApi, ajustes, catálogo (ADR-003 del diseño).
- NVST Android (`android/nvst`): fase 7 posterior.
