# Mapa del port a Rust (motor Android)

Objetivo: el motor de streaming de Android usa los crates Rust del escritorio (ver
`docs/superpowers/specs/2026-12-15-android-rust-engine-design.md`). La UI sigue en Kotlin.
Decisiones: `DECISIONS.md`. Reglas de equivalencia aceptadas: `RULES.md`.
Análisis completo de rust-anything: `research/analyze-2026-12-15.md` (267 archivos, 260 unidades;
la mayoría de "blocked" son UI/SDK de Android que no se portan, ADR-003).

## Unidades del port (las que pasan de Kotlin a Rust)

| Unidad Kotlin | Equivalente Rust | Fase | Estado | Notas del análisis |
| --- | --- | --- | --- | --- |
| `StreamInputEncoder.kt` | `opennow_duo::input_packet::captured_input_packet` | 4 | done | gate de grabación/reproducción en `units/input-encoder`: 116 idénticos, 10 aceptados (scan code), 0 inesperados |
| `ValkyrDuoCore.kt` (`ValkyrDuoProtocol`, `ValkyrDuoArbiter`) | `opennow-duo::{host, arbiter}` | 4 | open | caution (concurrencia): grabar las funciones puras de protocolo y el árbitro con reloj inyectado |
| `ValkyrDuoRuntime.kt` (host/guest) | `opennow-duo::{host, guest}` | 4–5 | host: done (2.11.0), guest: done (2.12.0) | se reemplaza por fachada fina sobre el motor (UI StateFlow intacto) |
| Transporte NVST (`android/nvst`, copia vieja) | crates compartidos NVST en `android/engine` | 3 | done (2.10.0) | Revisión 1 del diseño: NVST es el transporte del motor Rust |

## Hecho

- Fase 1–2 (2026-12-15): `opennow-media-types` y `opennow-duo` portables en el escritorio
  (commits fadc1e65, 5e64da5d, cc7807df; 1523 tests sin cambios). `android/engine`
  (`libopennow_engine.so`, 4 ABIs) y ajuste "Motor de streaming" en Android 2.9.0.

## Fuera de alcance

- UI Compose, CloudMatch/GfnApi, ajustes, catálogo (ADR-003 del diseño).
- NVST Android (`android/nvst`): fase 7 posterior.
