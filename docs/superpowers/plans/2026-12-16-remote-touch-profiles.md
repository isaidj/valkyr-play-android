# Perfiles táctiles remotos + Valheim — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Los controles táctiles por juego vienen de un JSON editable en internet y se recargan en vivo; Valheim es el primero.

**Architecture:** `RemoteTouchProfiles` (objeto como `ValkyrDuoRemoteConfig`) baja/cachea `touch-profiles.json`, lo parsea con la importación que ya existe (`importTouchPreset`) y expone un `StateFlow<List<CuratedGameTouchProfile>>`. `ensuringCuratedGameTouchLayouts` combina incluidos + remotos y reemplaza layouts curados no editados cuando sube la revisión. El catálogo de teclas aprende combos ordenados `combo:a+b` y la rueda.

**Tech Stack:** Kotlin, Compose, kotlinx.serialization, OkHttp, JUnit (src/test).

**Spec:** `docs/superpowers/specs/2026-12-16-remote-touch-profiles-design.md`

## Global Constraints
- URL: `https://raw.githubusercontent.com/isaidj/valkyr-play-android/updates/touch-profiles.json`; recarga manual agrega `?t=<epochMillis>`.
- Formato raíz `"format": "valkyr-touch-profiles"`, `"version": 1`; preset interno = `opennow-touch` v1 + `id`.
- Tamaño máximo del archivo 512 KiB; si no se puede parsear, se conserva la última copia válida.
- Layouts curados: id `curated_<presetId>` (igual que hoy).
- Textos visibles en español, como el resto de la app Valkyr.
- Versión 2.12.5-valkyr-play, versionCode 246.

## Review Focus
- JSON roto o a medio editar → la app sigue con la caché anterior, no borra layouts. (test Task 2)
- Layout curado editado por el jugador + revisión nueva → se conserva la edición. (test Task 3)
- Sin internet en el primer arranque → solo incluidos, sin crash. (test Task 2: entrada vacía)
- Combo con id desconocido (`combo:foo+space`) → botón descartado al normalizar. (test Task 1)
- Recarga durante un stream con el layout remoto activo → el overlay cambia sin reiniciar el stream (prueba manual Task 4).

---

### Task 1: Combos ordenados y rueda en el catálogo de teclas

**Files:**
- Modify: `KeyboardOverlayCatalog.kt`, `OpenNowTouchControls.kt` (KeyboardCatalogButton), `TouchMouseOutput.kt`/interface `TouchOverlayInput` (método de rueda), implementaciones del interface
- Test: `src/test/.../KeyboardComboActionTest.kt`

**Interfaces:**
- Produces: `KeyboardButtonOption.steps: List<KeyboardStep>` (`sealed KeyboardStep { Key(code) ; Mouse(button) }`), `keyboardButtonOption("combo:mouse_right+space")` resuelve dinámicamente (2–4 partes, solo ids atómicos existentes, sin anidar), ids `wheel_up` / `wheel_down` con `wheelDelta = ±120`, `TouchOverlayInput.sendVirtualMouseWheel(delta: Int)`.

- [ ] Test: `combo:mouse_right+space` → steps `[Mouse(3), Key(KEYCODE_SPACE)]`; `combo:foo+space` → null; `combo:space` → null; `normalizeKeyboardOverlayButtons` descarta el botón con combo inválido; `wheel_up.wheelDelta == 120`.
- [ ] Correr `./gradlew :app:testDebugUnitTest --tests '*KeyboardComboActionTest'` → FAIL.
- [ ] Implementar; las opciones existentes calculan `steps` como claves y después mouse (mismo orden de hoy). `dispatch` recorre `steps` al presionar y al revés al soltar; la rueda manda un paso en cada toque.
- [ ] Test → PASS; commit.

### Task 2: Carga y parseo del JSON remoto

**Files:**
- Create: `RemoteTouchProfiles.kt`
- Test: `src/test/.../RemoteTouchProfilesTest.kt`

**Interfaces:**
- Produces: `internal fun parseRemoteTouchProfiles(json: String): List<RemoteGameTouchProfile>?` (null = inválido), `data class RemoteGameTouchProfile(id, titleMatchers, presets: List<RemoteTouchPreset>)`, `data class RemoteTouchPreset(revision: Int, preset: TouchControlPreset)` (conserva el `id` del JSON), `object RemoteTouchProfiles { val profiles: StateFlow<List<RemoteGameTouchProfile>>; suspend fun refresh(context, bypassCache: Boolean = false): RefreshResult }` con `RefreshResult { Updated(count), Unchanged, Failed }`. Caché en SharedPreferences (`remote_touch_profiles`).

- [ ] Tests: un perfil válido → 1 perfil con matchers y revision; formato incorrecto → null; perfil sin presets válidos se descarta; preset sin id se descarta; `"settings"` desconocido se ignora; texto > 512 KiB → null.
- [ ] FAIL → implementar (reutilizar el decoder de `importTouchPreset`, extraído a `decodeSharedTouchPreset(element): TouchControlPreset?` que mantiene el id) → PASS; commit.

### Task 3: Mezclar incluidos + remotos y actualizar por revisión

**Files:**
- Modify: `TheFinalsTouchProfile.kt` (`curatedGameTouchProfileFor`, `ensuringCuratedGameTouchLayouts`), `GameTouchLayouts.kt` (`GameTouchLayout.curatedRevision: Int = 0`, `curatedFingerprint: String = ""`)
- Test: `GameTouchLayoutsTest.kt`

**Interfaces:**
- Consumes: `RemoteGameTouchProfile`.
- Produces: `AppSettings.ensuringCuratedGameTouchLayouts(game, remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value)`; huella = hash de `exportTouchPresetJson` de los controles.

- [ ] Tests: juego Valheim + perfil remoto → layouts sembrados, el primero seleccionado; revision 2 > 1 y controles sin tocar → reemplazado; revision 2 pero controles editados → se mantiene; un remoto con el id de un incluido gana.
- [ ] FAIL → implementar → PASS; commit.

### Task 4: Disparadores de recarga + botón en el estudio de layouts

**Files:**
- Modify: `OpenNowViewModel.kt` (`refreshRemoteTouchProfiles(bypassCache)`: refresh y luego `ensureCuratedGameTouchLayouts(streamGame)`; refresh al iniciar), `OpenNowStreamSurface.kt` (refresh al cambiar de juego), `GameTouchLayoutPicker.kt` (botón «Recargar desde internet» + toast con el resultado), `res/values/strings.xml`

- [ ] Compilar `./gradlew :app:assembleRelease`; prueba manual en el teléfono: editar el JSON en GitHub, tocar Recargar dentro de Valheim y ver el cambio sin reiniciar el stream; commit.

### Task 5: Perfil de Valheim en internet + release
- [ ] Generar `touch-profiles.json` (Valheim · Teclado con la distribución aprobada + Valheim · Mando) con un test que escribe el JSON a partir de builders de Kotlin y valida que `parseRemoteTouchProfiles` lo acepta; publicarlo en la rama `updates`.
- [ ] Subir a 2.12.5 / 246, `./gradlew testDebugUnitTest assembleRelease`, publicar como en 2.12.4 (release de GitHub + `latest.json`).
