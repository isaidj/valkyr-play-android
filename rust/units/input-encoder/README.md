# Unidad: codificador de input (Kotlin `StreamInputEncoder` → Rust `captured_input_packet`)

Mismo principio que rust-anything (grabar el original, reproducir el port, comparar): el modo Kotlin
de rust-anything no puede envolver esta unidad sin reescribirla (`InputEncoder` es una clase con
dependencias de Android/`org.webrtc`, y el bridge Kotlin solo acepta funciones de nivel superior o
`@JvmStatic`). Por eso:

1. `stubs/`: lo mínimo de Android y de la app para compilar el **archivo original**
   (`android/app/.../StreamInputEncoder.kt`) con `kotlinc` en la JVM.
2. `harness/Record.kt` ejecuta el original con 126 entradas fijas (mandos en extremos, teclas,
   ratón) y escribe `recording.jsonl` (protocolo v1 = paquete sin envoltura v3; NVST acepta ambos).
3. `replay/` reproduce cada entrada con el codificador Rust del escritorio y compara byte a byte
   (sin la marca de tiempo del ratón, que en Kotlin sale del reloj).

Resultado (2026-12-15): 116 idénticos, 10 diferencias aceptadas (scan code de teclas, ver
`rust/RULES.md`), 0 inesperadas.

Regrabar: `kotlinc <StreamInputEncoder.kt> $(find stubs -name '*.kt') harness/Record.kt -include-runtime -d record.jar && java -cp record.jar com.opencloudgaming.opennow.RecordKt > recording.jsonl`.
Reproducir: `cargo test --manifest-path rust/units/input-encoder/replay/Cargo.toml`.
