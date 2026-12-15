# Decisiones del port (ADR)

## ADR-001: Lógica compartida = comportamiento del escritorio
Status: accepted (2026-12-15)
Si Kotlin y el Rust del escritorio difieren en protocolo, árbitro o turnos, manda el escritorio. Lo
que solo existe en Android entra al crate compartido como opción desactivada en escritorio. Cada
diferencia que muestre rust-anything se resuelve y queda en RULES.md.

## ADR-002: Fuente única por git fijado
Status: accepted (2026-12-15)
Android consume `isaidj/valkyr-play-desktop` (rama `valkyr-play-macos`) por `git + rev`, con el
parche de str0m del mismo rev.

## ADR-003: NVST fuera de las fases 1–6
Status: accepted (2026-12-15)
`android/nvst` sigue como está; se unifica en una fase 7.

## ADR-004: Alcance de la beta "Motor Rust"
Status: accepted (2026-12-15)
Incluye video (H.264/H.265/AV1), audio, mando, táctil, teclado/ratón, keyframes y stats básicas.
Puede faltar: grabación, capturas, HDR, micrófono, hápticos, diagnóstico avanzado.

## ADR-005: Duo con motor Clásico sigue recodificando hasta la fase 6
Status: accepted (2026-12-15)

## ADR-006: El input se codifica en Rust
Status: accepted (2026-12-15)
Kotlin envía eventos estructurados; Rust arbitra y codifica. Gate de rust-anything byte a byte
contra `StreamInputEncoder`.

## ADR-007: CI baja el repo de escritorio sin credenciales
Status: accepted (2026-12-15)
Los repos son públicos.
