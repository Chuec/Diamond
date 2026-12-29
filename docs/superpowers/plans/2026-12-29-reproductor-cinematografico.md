# Reproductor cinematográfico: plan

> **Para agentes:** SUB-SKILL: superpowers:executing-plans. Los pasos usan casillas (`- [ ]`).

**Objetivo:** rediseñar solo el reproductor de video de Android y Windows según el diseño aprobado.
**Arquitectura:** reglas puras en `core:model`; piezas visuales en `core/designsystem/src/shared`; cada app conserva su motor y su interacción.
**Tecnología:** Kotlin, Compose, Media3 1.11.1 + NextLib, libmpv por JNA. Sin dependencias nuevas.
**Diseño:** [../specs/2026-12-29-reproductor-cinematografico-design.md](../specs/2026-12-29-reproductor-cinematografico-design.md)
**Estado:** aprobado el 2026-12-29. Se presenta cada fase antes de empezar la siguiente.

## Reglas para todas las tareas

- No tocar galería, visor, pantallas de Ajustes, navegación ni recorte. No cambiar piezas compartidas existentes: se añaden nuevas.
- Primero la prueba, verla fallar, y luego el código. Textos en español, como el resto de la app.
- `JAVA_HOME=C:\Users\emman\AppData\Local\Android\jdk\jdk-21.0.13.1+2`.
- Durante una tarea, solo sus pruebas (`--tests`). Al cerrar cada fase, todo en un único Gradle en paralelo:
  `gradlew --parallel --continue :core:model:test :desktop:test :app:assembleDebug`
- Rama local `reproductor-cinematografico`, un commit por tarea, sin subir nada.
- Al final de cada fase: resumen y capturas antes de seguir.

## Archivos

| Archivo | Responsabilidad |
|---|---|
| **Nuevos** | |
| `core/model/.../player/ResumeStore.kt` | Regla y archivo de posiciones |
| `core/model/.../player/VolumeLevel.kt` | Volumen y silencio |
| `core/model/.../player/VideoFacts.kt` | Aspecto, nombres de códec y formato, fps |
| `core/designsystem/src/shared/.../PlayerParts.kt` | Barra, botones, progreso, panel, aviso, error y carga |
| `desktop/.../SeekPreview.kt` | Miniatura al buscar |
| `desktop/.../PlayerPanel.kt`, `feature/player/.../PlayerPanel.kt` | Páginas del panel ⚙ |
| `desktop/src/test/.../PlayerUiTest.kt` | Pruebas de interfaz del reproductor |
| **Cambian** | |
| `AppSettings.kt`, `PlayerLogic.kt` | Valor inicial, siguiente video, 0.75x |
| `Mpv.kt`, `PlayerController.kt`, `PlayerUi.kt`, `AppModel.kt`, `AppFiles.kt` | Windows |
| `PlayerEngine.kt`, `PlayerViewModel.kt`, `PlayerScreen.kt`, `PlayerControls.kt`, `GaleriaApp.kt`, `MainActivity.kt` (solo conexión) | Android |
| `UiTest.kt`, `docs/settings.example.json`, `README.md` | Pasos del menú, ejemplo y documentación |

`PlayerGestures.kt`, `LockOverlay.kt`, `TrimUi.kt` y `TrimScreen.kt` no se modifican.

## Casos con más riesgo

1. Abrir un video con marca y cerrarlo antes de que cargue: la marca debe seguir intacta (tareas 2, 5 y 8).
2. Borrar o renombrar en Windows con la miniatura activa: Windows no debe decir que el archivo está en uso (tarea 7).
3. Bajar el volumen a 0 arrastrando y quitar el silencio: vuelve el nivel previo, no un 3 % (tarea 1).
4. Un video dañado en medio de la lista: error con salida, sin bucle ni salto automático (tareas 5 y 8).
5. Dejar el cursor quieto sobre la barra: no se oculta; al salir, sí (tarea 6).

---

## Fase 1. Reglas comunes

### Tarea 1: ajustes, final de video y volumen
**Interfaces que produce:**
- `PlayerSettings(doubleTapSeconds: Int = 5, subtitles: SubtitleStyle = …, autoplayNext: Boolean = true)`
- `indexAfterEnd(index: Int, size: Int, mode: RepeatMode, autoplay: Boolean = false): Int?`
- `PlaybackSpeed.shortcuts = [0.5, 0.75, 1, 1.25, 1.5, 2]`
- `data class VolumeLevel(val level: Int = 100, val last: Int = 100)` con `changed(v: Int)`, `settled()`, `toggled()`

- [ ] Pruebas que fallan, en `AppSettingsTest`, `PlayerLogicTest` y `VolumeLevelTest`:

```kotlin
assertEquals(5, AppSettings().player.doubleTapSeconds)
assertEquals(10, SettingsJson.decode("""{"schemaVersion":2,"player":{"doubleTapSeconds":10}}""").player.doubleTapSeconds)
assertTrue(SettingsJson.decode("""{"schemaVersion":2,"player":{"doubleTapSeconds":10}}""").player.autoplayNext)
assertEquals(1, indexAfterEnd(0, 3, RepeatMode.OFF, autoplay = true))
assertNull(indexAfterEnd(2, 3, RepeatMode.OFF, autoplay = true))
assertEquals(1, indexAfterEnd(1, 3, RepeatMode.ONE, autoplay = true))
assertEquals(0, indexAfterEnd(2, 3, RepeatMode.LIST, autoplay = false))
assertEquals(35, VolumeLevel(35, 35).toggled().toggled().level)
assertEquals(70, VolumeLevel(70, 70).changed(30).changed(3).changed(0).settled().toggled().level) // arrastre
assertEquals(100, VolumeLevel(0, 0).toggled().level) // ajustes antiguos guardados en silencio
```
- [ ] Implementar. `changed` limita a 0..100 y no toca `last`; `settled` copia `level` a `last` si es mayor que 0.
- [ ] `gradlew :core:model:test` pasa. Actualizar `docs/settings.example.json` con `autoplayNext`. Commit.

### Tarea 2: posiciones guardadas
**Produce:** `data class VideoId(key: String, sizeBytes: Long = 0, modifiedSeconds: Long = 0)`, donde 0 es «desconocido», y
`class ResumeStore(file: File, limit: Int = 500)`, sincronizada entre hilos, con:
`startFor(video: VideoId): Long` (0 si no hay), `record(video: VideoId, positionMs: Long, durationMs: Long)`, `forget(key)`, `moved(old, new)`.
El orden de la lista guardada indica la antigüedad: no hace falta guardar la hora.

- [ ] `ResumeStoreTest`, que falla:

```kotlin
// s = ResumeStore(archivo); a = VideoId("a", 9, 50); 600_000 ms de duración salvo que se indique
s.record(a, 120_000, 600_000); assertEquals(120_000, ResumeStore(archivo).startFor(a)) // sobrevive a reabrir
assertEquals(0, s.startFor(a.copy(sizeBytes = 8)))              // otro tamaño
assertEquals(0, s.startFor(a.copy(modifiedSeconds = 51)))       // mismo tamaño, otra fecha
assertEquals(120_000, s.startFor(VideoId("a")))                 // sin datos: no se compara
s.record(a, 0, 0);            assertEquals(120_000, s.startFor(a)) // aún sin cargar: no se toca
s.record(a, 9_999, 600_000);  assertEquals(0, s.startFor(a))    // menos de 10 s
s.record(b, 575_000, 600_000); assertEquals(0, s.startFor(b))   // queda menos del 5 %
s.record(c, 30_000, 59_000);  assertEquals(0, s.startFor(c))    // video corto
s.record(d, 46_000, 60_000);  assertEquals(0, s.startFor(d))    // quedan menos de 15 s
```
  Más: `moved` conserva la posición; `forget` la borra; con `limit = 2` sale la más antigua; un archivo con `{roto` empieza vacío y vuelve a guardar; no quedan archivos `.part`.
- [ ] Implementar: JSON, escritura en `.part` con `fsync` y sustitución atómica (`Files.move`; disponible desde Android 8, el mínimo de la app).
- [ ] Prueba pasa. Commit.

### Tarea 3: aspecto y datos técnicos
**Produce:** `enum class AspectMode { FIT, ORIGINAL, FILL }`; `fittedHeight(mode, aspect: Float, videoHeight: Int, areaW: Float, areaH: Float): Float`; `codecName(id: String?): String?`; `containerName(extension: String, detected: String?): String?`; `formatFps(fps: Float?): String?`;
`data class VideoFacts(name, width, height, container, videoCodec, audioCodec, fps, durationMs, sizeBytes)`, con lo desconocido a `null`.

- [ ] `VideoFactsTest`, que falla:

```kotlin
assertEquals(450f, fittedHeight(AspectMode.FIT, 16 / 9f, 360, 800f, 800f), 0.5f)
assertEquals(360f, fittedHeight(AspectMode.ORIGINAL, 16 / 9f, 360, 800f, 800f), 0.5f)
assertEquals(450f, fittedHeight(AspectMode.ORIGINAL, 16 / 9f, 2160, 800f, 800f), 0.5f) // no cabe: se reduce
assertEquals(800f, fittedHeight(AspectMode.FILL, 16 / 9f, 360, 800f, 800f), 0.5f)
assertEquals("H.264", codecName("video/avc")); assertEquals("H.264", codecName("h264"))
assertEquals("H.265 (HEVC)", codecName("video/hevc")); assertEquals("AAC", codecName("audio/mp4a-latm"))
assertEquals("XYZ", codecName("video/xyz")); assertNull(codecName(null))
assertEquals("23.976 fps", formatFps(23.976f)); assertEquals("30 fps", formatFps(30f)); assertNull(formatFps(-1f))
assertEquals("MP4", containerName("mp4", "mov,mp4,m4a")); assertEquals("MKV", containerName("mkv", "matroska,webm"))
assertEquals("AVI", containerName("mp4", "avi")) // la extensión miente
```
- [ ] Implementar y comprobar. Commit. Cierre de fase: todo en paralelo.

## Fase 2. Piezas visuales

### Tarea 4: `PlayerParts.kt`
**Produce** (todo `@Composable`, sin conocer ningún motor):
- `CinemaSurface(opacity: Float, modifier, content)`: negro translúcido, borde `Future.Border`, 16 dp.
- `JumpButton(seconds: Int, forward: Boolean, onClick)`: flecha circular dibujada con el número dentro. Descripción: «Retroceder 5 segundos» / «Avanzar 5 segundos».
- `PlayPauseButton(playing: Boolean, onClick)`; toque de 56 dp, el resto de botones 48 dp.
- `CinemaSeekBar(positionMs, durationMs, loopA, loopB, onDrag: (Long) -> Unit, onDrop: (Long) -> Unit, onHover: (Long?) -> Unit, bubble: @Composable (Long) -> Unit)`: barra de 4 dp y zona táctil de 48 dp. Expone la semántica de progreso para lectores de pantalla.
- `PanelPage(title: String?, onBack: (() -> Unit)?, content)`, `PanelRow(label, value, onClick)`, `PanelSwitch(label, checked, onChange)`, `PanelChoice(label, selected, onClick)`. El botón de regreso se llama «Atrás».
- `ResumeNotice(positionMs, onContinue, onRestart)`, `ErrorCard(message, onRetry, onNext: (() -> Unit)?, onBack)`, `LoadingRing(active: Boolean)` (espera 400 ms).
- `FactRows(facts: VideoFacts)`: omite los nulos.

- [ ] `PlayerPartsTest` en `desktop/src/test`, que falla: `FactRows` sin fps no muestra «Fotogramas»; `ErrorCard` con `onNext = null` no muestra «Siguiente»; arrastrar la barra a la mitad de 100 s llama a `onDrop` con 50 s ± 1 s; con duración 0 no llama a nada.
- [ ] Implementar; las pruebas pasan; `:app:assembleDebug` compila las mismas piezas. Commit.

## Fase 3. Windows

### Tarea 5: motor
- [ ] **Antes de nada:** investigar un cierre nativo intermitente de `skiko` (`RenderNode_nDrawInto` y `RenderNode_nEndRecording`) visto 3 veces en `UiTest.videos`, con el reproductor anterior. Descartado: que libmpv escriba fuera de su memoria. No se reprodujo en 49 ciclos de abrir y cerrar en la rama ni en 39 en `master`. Revisar la vida de los fotogramas entre `Mpv`, `PlayerController.show` y el dibujo.
- [ ] En `UiTest.videos`, la espera «avanza» exige ver justo `00:02` y falla con el equipo cargado, también en `master`: aceptar cualquier tiempo desde `00:02`.
**Produce:** `Playback` añade `loading: Boolean`, `ready: Boolean`, `facts: VideoFacts?`. `PlayerController` añade `volumeLevel: VolumeLevel`, `toggleMute()`, `settleVolume()`, `setAspect(AspectMode)`, `retry()`. `DesktopConfig` añade `lastVolume: Int = 100`; `volume` sigue siendo el nivel actual, así el recorte se comporta igual. `AppModel` añade `resume: ResumeStore`.

- [ ] Pruebas que fallan, en `EngineTest`: un `.mp4` que es texto da «formato no reconocido» en menos de 2 s; una ruta inexistente da «ya no está en su sitio»; `retry()` tras restaurar el archivo reproduce; los datos de la muestra son 640 × 360, H.264, AAC, 30 fps y MP4; `ready` es falso hasta tener posición; silenciar en 35 y volver deja 35.
- [ ] `Mpv.kt`: leer los avisos del motor con `mpv_wait_event(ctx, 0.0)` desde el sondeo actual, sincronizado y vaciado antes de cada `loadfile`. Fin de archivo con motivo 4 = error: −17 formato, −16 sin pista, −13 no se pudo abrir.
- [ ] `PlayerController.kt`: `loading` = `seeking`, `paused-for-cache` o sin imagen todavía; `ready` = `time-pos` existe. Aspecto: `video-unscaled=downscale-big` (Original), `panscan=1` (Llenar). `raiseSubtitles` recibe la fracción que ocupa la barra. Datos: `file-format`, `track-list/codec`, `container-fps` y, si falta, `estimated-vf-fps`.
- [ ] `AppModel.rename` llama a `resume.moved`. Pruebas pasan, incluidas las de recorte. Commit.

### Tarea 6: pantalla
- [ ] Crear `PlayerUiTest` (reutiliza la preparación de `UiTest`, movida a una clase base sin cambiar sus pruebas), con pruebas que fallan. Usa un video de 90 s:
  - cursor quieto 4 s sobre la barra: «Pausar» sigue visible; en el centro 4 s: desaparece;
  - panel abierto 4 s: sigue visible;
  - pausar en 0:20, salir y volver: aparece «Continúas en 00:20»; «Empezar de nuevo» lleva a 00:00;
  - al terminar el primero pasa al segundo; con el interruptor apagado, no; el ajuste queda guardado;
  - M dos veces conserva el volumen; flechas saltan lo configurado; F, Esc, arriba y abajo responden;
  - un archivo dañado muestra «Reintentar» y «Siguiente»;
  - todas las opciones del menú actual existen en ⚙ y en el clic derecho.
- [ ] Reescribir `PlayerUi.kt` con las piezas de la tarea 4 y crear `PlayerPanel.kt` con páginas Velocidad, Subtítulos, Audio, Aspecto e Información.
- [ ] Guardar posición cada 5 s si `ready`, y al pausar, buscar, cambiar, soltar el archivo y salir (al salir, de forma síncrona).
- [ ] En `UiTest.videos`, cambiar solo «Más opciones» por «Configuración» dentro del reproductor. Pruebas pasan. Commit.

### Tarea 7: miniatura al buscar
**Produce:** `class SeekPreview(scope: CoroutineScope) : AutoCloseable` con `var frame: Image?`, `fun show(path: String, ms: Long, aspect: Float)`, `suspend fun unload()`.

- [ ] Pruebas que fallan: pedir 1 s y luego 5 s da imágenes distintas; tras `unload()` el archivo se puede renombrar; diez peticiones seguidas terminan en la última; se cierra tras 10 s sin uso.
- [ ] Implementar con otro `Mpv` (`aid=no`, `sid=no`, `pause=yes`), salto a fotograma clave, una petición en curso y solo la última pendiente. Máximo 240 × 160. `app.releaseFile` suelta los dos motores.
- [ ] En `PlayerUiTest`: borrar con la miniatura visible lleva el archivo a la papelera.
- [ ] Cierre de fase: todo en paralelo, abrir la app con `GALERIA_HOME` en una carpeta temporal y revisar a 640 × 480, 1280 × 820 y pantalla completa. Medir CPU y memoria antes y después con el mismo video. Commit.

## Fase 4. Android

### Tarea 8: motor y estado
**Produce:** `PlaybackState` añade `ready: Boolean`, `facts: VideoFacts?`, `muted: Boolean`. `PlayerEngine.open(uri: String, startMs: Long = 0)`, `retry()`, `setMuted(Boolean)`. `PlayerViewModel(context, media, settingsRepository, resume: ResumeStore)` añade `resumedAt: StateFlow<Long?>`, `restart()`, `dismissResume()`, `setAutoplay(Boolean)`, `savePosition()`. `GaleriaApp` añade `resume`, en `filesDir/posiciones.json`.

- [ ] Datos desde `videoFormat` y `audioFormat` del reproductor; valores ausentes, a `null`.
- [ ] Errores por código de `PlaybackException`: archivo ausente, sin permiso, decodificación, formato u otro. Se mantienen los reintentos automáticos actuales.
- [ ] Guardar cada 5 s si `ready`, y al pausar, buscar, cambiar, en `ON_STOP` y en `onCleared` antes de soltar el motor. Las direcciones `file:` (zona segura) nunca se guardan.
- [ ] `MainActivity`: al esconder, `resume.forget` por cada archivo. Al renombrar, `resume.moved`.
- [ ] `:app:assembleDebug` y `:core:model:test` pasan. Commit.

### Tarea 9: pantalla
- [ ] Rehacer `PlayerControls.kt` con las piezas comunes y dos distribuciones: una fila desde 600 dp de ancho y tres filas por debajo. Crear `PlayerPanel.kt`, con alto máximo del 70 % en vertical y a la derecha en horizontal.
- [ ] `PlayerScreen.kt`: `fullscreen` guardado al recrear la pantalla; `ImmersiveBars(visible = controls && !locked && !fullscreen)`. Ninguna llamada nueva a `requestedOrientation`.
- [ ] Mantener controles según el diseño, con seguimiento de dedo y cursor sobre las barras. Margen de subtítulos según el alto medido.
- [ ] Volumen: leer el del sistema mientras se ven los controles; si sube, quitar el silencio.
- [ ] `:app:assembleDebug` y `:app:lintDebug` sin avisos nuevos. Commit.

### Tarea 10: comprobación en el emulador `galeria_test`
Con videos de prueba creados con FFmpeg (90 s, con dos pistas de audio y subtítulos; vertical; dañado) y capturas de cada punto:
- [ ] Doble toque a cada lado; toque simple; brillo, volumen, búsqueda y zoom con gestos; bloqueo y desbloqueo.
- [ ] Vertical y horizontal; pantalla completa con el giro automático apagado: la orientación no cambia.
- [ ] Audio, subtítulos internos y externos, sincronización, A-B, repetición y las tres formas de aspecto.
- [ ] Cierre forzado a mitad: retoma con una diferencia máxima de 6 s. Video de la zona segura: `posiciones.json` no cambia.
- [ ] Volver a la app desde segundo plano, girar durante la reproducción, video dañado y salida.

## Fase 5. Cierre

### Tarea 11: revisión e informe
- [ ] Todas las pruebas, `:app:assembleDebug` y `:app:lintDebug` en un solo Gradle en paralelo.
- [ ] Comparar las capturas de `UiTest` de galería, visor, papelera, ajustes y recorte con las de antes de empezar, guardadas al crear la rama.
- [ ] Actualizar `README.md`: funciones, `posiciones.json` en Privacidad y la prueba nueva. No se cambian versiones ni se genera `dist`.
- [ ] Informe: archivos, componentes, funciones, limitaciones, pruebas y pendientes. Lo que solo se probó en emulador se indica así.
