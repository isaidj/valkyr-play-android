# Perfiles táctiles remotos + Valheim — diseño corto

## Intención
Agregar o ajustar controles táctiles por juego sin compilar ni reinstalar. Se edita un JSON en
internet y la app lo recarga, incluso con el juego abierto, para probar al momento. Valheim es
el primer juego que sale solo de ese archivo.

## Objetivos
- `touch-profiles.json` en la rama `updates` de isaidj/valkyr-play-android (editable desde la web
  de GitHub, también desde el teléfono).
- La app lo baja al abrir, al empezar un stream y con el botón «Recargar desde internet» del
  estudio de layouts (dentro del stream). La recarga manual se salta la caché del CDN
  (`?t=<epoch>`). Se guarda copia para arrancar sin conexión.
- Los perfiles remotos se mezclan con los incluidos en la app (mismo id → gana el remoto).
- Cada preset tiene `revision`. Un layout curado se reemplaza cuando sube la revisión, solo si el
  jugador no lo editó (se compara contra una huella de los controles curados guardados).
- Combos con orden configurable desde el JSON: acción `combo:mouse_right+space` = presiona en ese
  orden y suelta al revés. Nueva acción de rueda `wheel_up` / `wheel_down` (un paso por toque).
- Valheim: «Valheim · Teclado» (principal, el de la vista previa) y «Valheim · Mando».

## No-objetivos
- Ajustes generales de la app desde internet (el formato deja `settings` reservado, por ahora se ignora).
- Editor web propio: se edita en GitHub.

## Enfoques considerados
1. **JSON en la rama `updates` vía raw.githubusercontent (elegido)**: ya es el mecanismo del
   actualizador, gratis, editable en la web, con historial. Contra: caché de unos 5 min, que se
   salta con el parámetro en la recarga manual.
2. Cloudflare KV/Worker del relay de Duo: instantáneo, pero necesita un editor o hacer deploy.
3. Supabase/DB: demasiado para un archivo.

## Formato
```json
{ "format": "valkyr-touch-profiles", "version": 1,
  "profiles": [ { "id": "valheim", "titleMatchers": ["valheim"],
      "presets": [ { "revision": 1, "preset": { ...formato opennow-touch v1 con id... } } ] } ],
  "settings": {} }
```
El preset usa el formato de compartir que ya existe (`opennow-touch`), con `id` agregado.

## Lo que queda a criterio de quien implementa
Ubicación exacta del botón, textos, tiempos de espera de red.
