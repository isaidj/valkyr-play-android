# Port rules

Behavior the port must keep exactly, learned from corrections. Every agent prompt rust-anything writes includes these rules. Edit them by hand, or add one with `rust-anything rules --add`.

- La lógica compartida de Duo (protocolo, árbitro, turnos) sigue el comportamiento del escritorio (opennow-duo); lo exclusivo de Android entra como opción desactivada en escritorio (ADR-001).
- El input que llega a GFN debe ser idéntico byte a byte al que produce StreamInputEncoder.kt para los mismos eventos (ADR-006).
- Los ids de avatar son [a-z0-9-] de 1 a 32 caracteres; cualquier otro valor se descarta.
