# Motor Rust para Valkyr Play Android (camino A)

Fecha: 2026-12-15 · Estado: borrador para aprobación

## Intención

Hoy Android recibe el stream de GeForce NOW con la librería WebRTC de Google (`org.webrtc`), que
solo entrega imágenes ya decodificadas. Por eso el anfitrión de Valkyr Duo en Android tiene que
**decodificar y volver a codificar** el video para la invitada: más latencia, menos calidad, más
batería y calor. El escritorio no tiene ese problema porque su motor está en Rust
(`valkyr-play-desktop/native/opennow-streamer`) y reenvía los frames comprimidos sin tocarlos.

El objetivo es que Android use **el mismo motor Rust que el escritorio** para conectarse a GFN y
para todo Valkyr Duo. Así:

1. El anfitrión Duo en Android reenvía el video comprimido sin recodificar, igual que el Mac.
2. Hay un solo motor que mantener para las dos apps en vez de dos implementaciones (Kotlin y Rust)
   que se separan con el tiempo.

## Metas

- G1. Sesión de GFN por WebRTC manejada en Rust en Android (señalización, SDP, ICE/DTLS/SRTP con
  str0m, input, audio), con los frames comprimidos entregados al decodificador MediaCodec existente.
- G2. Anfitrión Valkyr Duo en Android en Rust con reenvío sin recodificar (`duo_tap` + `valkyr_duo`
  + `valkyr_duo_rtc` del escritorio), con TURN, diagnóstico `duo_diag`, avatares y reconexión.
- G3. Invitada Valkyr Duo en Android en Rust (`valkyr_duo_guest`), con el video recibido entregado a
  MediaCodec.
- G4. Las dos apps compilan los mismos crates desde una sola fuente; un cambio en el motor llega a
  las dos.
- G5. Cada pieza que pasa de Kotlin a Rust se verifica contra el comportamiento del original.

## No metas

- Reescribir la interfaz (Compose, ~90k líneas) en Rust. Kotlin se queda con pantallas, ajustes,
  catálogo, login/CloudMatch y el ciclo de vida de Android.
- Decodificar video en Rust. Se mantiene el decodificador Kotlin/MediaCodec, que ya trae ajustes por
  fabricante (reintentos sin tuning, liberación segura, etc.).
- iOS, Android TV como objetivo explícito, o cambios al relay.

## Anti-metas (sería un fracaso aunque "funcione")

- Romper el camino actual: `org.webrtc` sigue siendo el predeterminado hasta que el usuario valide el
  motor Rust en sus teléfonos, y siempre se puede volver a él desde Ajustes durante la transición.
- Crear otra copia divergente de los crates (como la de `android/nvst`, que quedó atrás).
- Cambiar el comportamiento del escritorio: la extracción de crates no debe alterar nada de lo que
  hoy hace el Mac/Windows (sus tests deben seguir pasando igual).

## Restricciones y hechos del código

- El escritorio ya tiene los dos transportes de GFN en Rust: WebRTC
  (`opennow-streamer-transport/src/webrtc` + `opennow-streamer-core/src/webrtc`) y NVST. Se elige
  por `settings.transportMode` (`opennow-streamer-core/src/lib.rs`, ~l. 830).
- `opennow-streamer-transport` es portable: str0m con `rust-crypto` en `unix && !macos`, que cubre
  Android. `protocol` y `hid` también son puros.
- `opennow-streamer-platform` **no** es portable: arrastra SDL2 empaquetado, openh264,
  `opennow-streamer-platform-windows`, grabación, etc. `opennow-streamer-core` depende de él, y
  Valkyr Duo vive repartido entre ambos (`duo_tap.rs`, `duo_arbiter.rs` en platform;
  `valkyr_duo.rs`, `valkyr_duo_guest.rs`, `webrtc/` en core).
- El escritorio parchea str0m (`[patch.crates-io] str0m = { path = "vendor/str0m" }`); ese parche
  es necesario para el canal de input y el playout-delay de Duo.
- Android ya compila Rust con el NDK 28.2 mediante `scripts/build_nvst.py` desde Gradle, y ya tiene
  un puente JNI que pasa frames comprimidos a MediaCodec (`NvstBridge` /`nvstEncodedImage`,
  `android/nvst/src/lib.rs`). Es el patrón a reutilizar.
- No hay teléfono ni emulador en el entorno de desarrollo: la validación en dispositivo la hace el
  usuario, apoyada en `duo_diag` y en los registros del relay.

## Enfoques considerados

- **A. Motor Rust compartido (elegido).** Android usa los crates del escritorio por JNI; Kotlin
  conserva UI, MediaCodec, audio de salida y captura de táctil/mando. Cumple las dos razones del
  usuario (Rust de verdad + un solo motor) sin tirar la app.
- B. Interceptar los frames comprimidos dentro de `org.webrtc` con un FrameTransformer nativo. Más
  rápido, pero no es Rust y deja dos motores para siempre. Descartado.
- C. App completa en Rust (UI incluida). Meses de trabajo y pérdida de funciones durante la
  transición, sin beneficio extra para la latencia. Descartado.

El usuario eligió A.

## Diseño

### 1. Una sola fuente para los crates

Los crates viven en `valkyr-play-desktop/native/opennow-streamer` (fuente de verdad). Android los
consume como **dependencias git de Cargo fijadas a un commit** (`rev = "..."`) del repo público
`isaidj/valkyr-play-desktop`, replicando el parche de str0m con el mismo origen git. Actualizar el
motor en Android = mover el `rev`. (Mi decisión: un monorepo o submódulo cambiaría mucho la
estructura de los dos repos; la dependencia git fijada da reproducibilidad sin moverlos.)

### 2. Separar lo portable de lo de escritorio (en el repo de escritorio)

Se crean crates nuevos sin dependencias de escritorio, y el escritorio pasa a usarlos (sin cambiar
comportamiento):

- `opennow-duo`: `duo_tap` (bus de frames comprimidos + pedido de keyframe), `duo_arbiter`, la
  lógica de anfitrión (`valkyr_duo`) y de invitada (`valkyr_duo_guest`). Lo que hoy toca
  `MediaRuntime` o el input del escritorio pasa por **traits** que cada plataforma implementa:
  - `EncodedVideoSource` (anfitrión: de dónde salen los frames y cómo pedir keyframe),
  - `GuestVideoSink` (invitada: a dónde van los frames recibidos),
  - `RoutedInputSink` (anfitrión: dónde se inyecta el input ya arbitrado).
- `opennow-gfn-webrtc`: la sesión WebRTC de GFN que hoy está en `opennow-streamer-core/src/webrtc`
  (señalización, SDP, input, recuperación), detrás de traits equivalentes para video, audio e input.

`opennow-streamer-core` y `opennow-streamer-platform` re-exportan/usan estos crates; los tests del
escritorio son la prueba de que no cambió nada.

### 3. Crate Android `opennow-android-engine` (en el repo Android)

Librería nativa nueva del motor (`libopennow_engine.so`). Convive con `android/nvst` hasta la
fase 7 (ver respuesta 3). Expone por JNI:

- **Comandos y eventos en JSON** (mismo estilo que `opennow-streamer-ffi` del escritorio):
  `start_session`, `stop`, `duo_host_start`, `duo_set_mode`, `duo_guest_join`, etc.; eventos
  `status`, `duo_status`, `error`, `diag`. Así la UI de Kotlin se conecta casi igual que la del Qt.
- **Datos de alto volumen por buffers directos**: frames comprimidos → `EncodedImage` →
  decodificador existente; PCM de audio → AudioTrack (como hace hoy el audio de NVST); input como
  eventos estructurados Kotlin → Rust (ver respuesta 6).

### 4. Kotlin

- Nuevo ajuste **"Motor de streaming: Clásico / Rust (beta)"**. Clásico = `org.webrtc` (actual).
- Con Rust: Kotlin sigue haciendo la asignación de sesión (CloudMatch/GfnApi) y le pasa el contexto
  al motor (como hoy `nvstSessionContext`); recibe frames y los decodifica en la superficie actual.
- `ValkyrDuoHostClient` y `ValkyrDuoGuestClient` pasan a ser fachadas finas sobre el motor cuando el
  motor Rust está activo, conservando su `StateFlow` de UI para que `ValkyrDuoScreens.kt` no cambie.

### 5. Verificación

- **Rust**: los tests existentes del escritorio (core, platform, transport) siguen en verde; tests
  nuevos para traits y el puente JNI (con un `JNIEnv` simulado donde sea posible) y para el ensamblado
  de frames hacia `EncodedImage`.
- **rust-anything** para lo que se mueve de Kotlin a Rust: se graba el comportamiento de las
  unidades Kotlin (`ValkyrDuoProtocol` encode/decode, `ValkyrDuoArbiter`, la codificación de input de
  GFN) en JVM con `kotlinc`, y se compara la versión Rust con `diff`/`gate`. Ninguna unidad se da por
  portada sin `gate` en verde. Las diferencias aceptadas quedan en `rust/RULES.md`.
- **CI**: el APK compila los crates compartidos para todas las ABIs del proyecto en cada push.
- **Dispositivo** (usuario): matriz corta por fase (anfitrión Wi-Fi/datos, invitada app/web), con
  `duo_diag` y registros del relay como evidencia.

### 6. Fases (cada una deja la app usable y publicada)

1. **Base**: crates compartidos consumidos por git desde Android, motor Android compila en CI,
   ajuste "Motor Rust (beta)" sin efecto aún. rust-anything grabando las unidades Kotlin.
2. **Extracción en escritorio**: `opennow-duo` y `opennow-gfn-webrtc`; escritorio sin cambios de
   comportamiento (tests verdes, release desktop).
3. **Sesión GFN en Rust en Android**: video a MediaCodec, audio, input, recuperación de keyframes.
   Jugar normal con "Motor Rust".
4. **Anfitrión Duo en Rust en Android**: reenvío sin recodificar, TURN, diagnóstico.
5. **Invitada Duo en Rust en Android**.
6. **Cambio de predeterminado**: con validación del usuario, Rust pasa a ser el predeterminado; el
   motor clásico queda como respaldo una versión y luego se retira junto con `org.webrtc`.

## Decidido por el usuario

- Camino A, con el plugin rust-anything y superpowers para planear y ejecutar.

## Decisiones mías (revisables)

- Fuente única por dependencia git fijada (no monorepo ni submódulo).
- Kotlin conserva el decodificador MediaCodec; nada de decodificar en Rust en este proyecto.
- JNI con JSON para control y buffers directos para medios.
- El motor clásico sigue siendo el predeterminado hasta que el usuario lo cambie.

## Respuestas a la revisión (decisiones mías, revisables)

1. **Si Kotlin y el Rust del escritorio se comportan distinto, manda el Rust del escritorio** para
   la lógica compartida (protocolo, árbitro, turnos): es la que ya se validó en el Mac. rust-anything
   se usa para **listar todas las diferencias** entre las unidades Kotlin y Rust; cada una se resuelve
   explícitamente: (a) se acepta la del escritorio y se anota en `rust/RULES.md`, o (b) si es una
   función que solo Android tiene (fusión de sticks en Copiloto `fuseDuoCoPilotGamepads`, filtro de
   teclas peligrosas, parseo de invitaciones), se agrega al crate compartido como **opción
   desactivada por defecto en escritorio**, para no cambiar el comportamiento del Mac. El `gate`
   pasa contra esas reglas.
2. **Rama fuente**: `valkyr-play-macos` del repo de escritorio, que es la rama que publica las
   versiones. El `rev` apunta a commits ya publicados de esa rama (no se reescribe historia). La CI
   de escritorio (tests + builds macOS/Windows) es la prueba de "escritorio sin cambios".
3. **NVST queda fuera de las fases 1–6.** Android mantiene `android/nvst` (opcional y apagado por
   defecto) durante este proyecto; mientras tanto habrá dos librerías nativas. Unificar NVST sobre los
   crates compartidos es una fase 7 posterior, con las diferencias de Android (sin TEARDOWN, cursor
   del servidor, 360 FPS, transporte de partners) como opciones. La anti-meta de "no otra copia" se
   cumple para todo lo nuevo; la copia NVST existente se retira en esa fase 7.
4. **Qué debe tener la beta "Motor Rust" (fase 3):** video (H.264/H.265/AV1 según el decodificador
   del teléfono), audio, mando físico, táctil, teclado/ratón, recuperación por keyframe y las
   estadísticas básicas (RTT, fps, pérdida). Puede faltar en la beta: grabación, capturas, HDR,
   micrófono, hápticos y el panel de diagnóstico avanzado. Si el usuario necesita una de esas, usa el
   motor Clásico. Se agregan después, una por una.
5. **Duo con el motor Clásico sigue funcionando** con la recodificación actual hasta la fase 6. El
   reenvío sin recodificar exige el motor Rust. `duo_tap` toma frames solo de la sesión WebRTC en
   este proyecto; NVST se suma en la fase 7.
6. **El input se codifica en Rust**, como en el escritorio. Kotlin envía eventos estructurados
   (estado del mando, toques, teclas, ratón) por JNI; Rust arbitra Duo sobre esos eventos y los
   codifica con el codificador del escritorio. rust-anything compara byte a byte el codificador Kotlin
   (`StreamInputEncoder`) con el de Rust sobre los mismos eventos; es la verificación clave de que el
   juego recibe exactamente el mismo input.
7. **Acceso desde CI**: los tres repos son públicos (comprobado), así que la CI de Android puede
   bajar el de escritorio por git sin credenciales.

## Lo que queda al constructor

- Nombres exactos de traits y módulos, y el reparto fino entre `opennow-duo` y `opennow-gfn-webrtc`.
- Qué ABIs construir (seguir las que hoy produce `build_nvst.py`).
- Cómo simular `JNIEnv` en tests, o si basta con tests de la capa por debajo del JNI.

## Revisión 1 (2026-12-15): NVST como transporte principal

Hallazgo en la fase 3: el escritorio se conecta a GFN por **NVST** (todo lo que no es `webrtc` va por
`nvst`, `native/opennow-core/src/streamer.rs`); su WebRTC en Rust es un modo de compatibilidad para
partners (solo H.264/H.265 SDR, sin AV1, micrófono ni HDR). El reenvío Duo validado en el Mac corre
sobre NVST. Android ya tiene NVST en Rust (`android/nvst`), con la misma API de transporte en una
versión vieja (8 errores de compilación contra los crates actuales).

Decidido por el usuario: **el motor Rust de Android usa NVST con los crates compartidos.**

Cambios al diseño:
- Fase 3 = `android/nvst` pasa a usar los crates compartidos y se funde con `android/engine` en una sola
  librería `libopennow_engine.so` (se adelanta la fase 7). Se conserva lo propio de Android
  (decodificador, audio, RTSP sin TEARDOWN, cursor del servidor, FPS hasta 360, partners).
- "Motor de streaming: Rust (beta)" reemplaza al interruptor "NVST Transport": elegir Rust = NVST.
  Un ajuste guardado con NVST activado se migra a Rust.
- Si la asignación de GFN es solo WebRTC, se usa el motor clásico (`org.webrtc`), como Android ya hace
  hoy con NVST ("honors reported allocation transport"). El WebRTC Rust de compatibilidad queda fuera
  por ahora (YAGNI): no aporta nada que el clásico no tenga.
- Fase 4: `duo_tap` se alimenta en el punto donde el motor entrega frames comprimidos a Kotlin, así
  que el reenvío Duo es independiente del transporte.

## Estado (2026-12-16)

- Fases 1–2: hechas (escritorio `opennow-media-types` + `opennow-duo`; Android 2.9.0).
- Fase 3 (Revisión 1, NVST compartido + una sola librería): hecha, Android 2.10.0.
- Fase 4 (anfitrión Duo sin recodificar en el motor): hecha, Android 2.11.0. Gate de equivalencia del
  input: 116 idénticos, 10 aceptados (scan code), 0 inesperados.
- Fase 5 (invitada Duo en el motor): hecha, Android 2.12.0.
- Fase 6 (Rust predeterminado): **pendiente de validación del usuario en dispositivo**, como pide
  este diseño. Todo lo anterior está verificado por tests y CI, no en un teléfono real.
