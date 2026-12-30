# Informe final: reproductor cinematográfico de Diamond

**Fecha:** 30 de diciembre de 2026
**Rama:** `reproductor-cinematografico`, solo local. No se ha subido ni publicado nada.
**Resultado:** terminado en Windows y Android, con 171 pruebas de 171 superadas. Falta la validación física: sonido real y un teléfono.

## 1. Objetivo

Un reproductor sobrio y cómodo en Android y Windows, donde manda el video y los controles aparecen solo cuando hacen falta. El alcance era únicamente el reproductor y sus piezas internas: sin cambiar otras pantallas, sin perder funciones y sin dependencias nuevas.

Diseño aprobado: [diseño](../superpowers/specs/2026-12-29-reproductor-cinematografico-design.md). Pasos: [plan](../superpowers/plans/2026-12-29-reproductor-cinematografico.md).

## 2. Funcionalidades

| Función | Android | Windows |
|---|---|---|
| Controles que se ocultan solos | A los 3.5 s | A los 2.5 s |
| Retomar donde se quedó, con «Continuar» y «Empezar de nuevo» | Sí | Sí |
| Siguiente video automático, con interruptor | Sí | Sí |
| Saltos configurables, de 5 s en instalaciones nuevas | Sí | Sí |
| Quitar el silencio recupera el volumen anterior | Sí | Sí, también entre sesiones |
| Aspecto: ajustar, original y llenar | Sí | Sí |
| Información técnica del video | Sí | Sí |
| Errores explicados, con Reintentar, Siguiente y Volver | Sí | Sí |
| Panel ⚙ con todas las opciones | Sí | Sí, y también con clic derecho |
| Vista previa al buscar | El propio video se mueve | Miniatura sobre la barra |
| Pantalla completa | Sin forzar el giro | Botón, doble clic, `F` y `F11` |

Se conservan las funciones que ya existían: subtítulos con estilo y sincronización, pistas de audio, velocidad, repetición y tramo A-B en las dos; gestos, bloqueo, giro manual y zona segura en Android.

## 3. Arquitectura y decisiones técnicas

- **Reglas comunes** en `core:model`, sin nada de Android ni de Windows: cuándo retomar, volumen, qué video sigue y datos técnicos. Por eso se prueban solas.
- **Piezas visuales comunes** en `core/designsystem/src/shared`. Cada app pone su propia interacción: táctil, o ratón y teclado.
- **Se mantienen los motores:** Media3 1.11.1 con NextLib 1.11.1-0.19.0 (FFmpeg de respaldo) en Android; libmpv 20261210 a través de JNA 5.19.1 en Windows, donde FFmpeg 9.1 se usa para recortar.
- **Base:** Kotlin 2.4.21, Compose BOM 2026.12.00 en Android, Compose Multiplatform 1.13.0 en Windows y JDK 21. No se añadió ninguna dependencia ni se cambió ningún archivo de compilación.

| Decisión | Motivo |
|---|---|
| Reconocer cada video por ruta, tamaño y fecha | Detecta casi todos los reemplazos sin leer el archivo |
| No guardar nada hasta tener una posición real | Abrir y cerrar rápido no borra el punto guardado |
| Escribir las posiciones aparte y sustituir el archivo | Un corte de luz no lo deja a medias |
| No anotar nunca los videos de la zona segura | Privacidad |
| Conservar el salto ya guardado, aunque sea de 10 s | No se puede saber si se eligió a propósito |
| Sin miniatura al buscar en Android | Un segundo decodificador puede agotar los recursos de algunos móviles |

## 4. Cambios por plataforma

**Windows.** Pantalla del reproductor rehecha y panel nuevo. El motor informa ahora de carga, datos técnicos y motivo de cada error. La miniatura usa una segunda instancia de libmpv, sin sonido, que se cierra tras 10 s sin uso. `Esc` cierra primero el menú, luego el panel, después la pantalla completa y por último el reproductor.

**Android.** Controles rehechos con dos distribuciones, vertical y horizontal, y panel nuevo. El volumen es el multimedia del sistema; silenciar solo calla el reproductor. La posición se guarda también al pasar a segundo plano. En `MainActivity` y `GaleriaApp` solo cambian las conexiones necesarias: guardar, mover y borrar posiciones.

**Otras pantallas.** El código propio de galería, visor, papelera, ajustes y recorte no cambia. En Ajustes, una instalación nueva muestra 5 s como salto inicial, según lo aprobado. El recortador de Windows comparte el motor, y sus pruebas siguen pasando.

## 5. Errores corregidos durante el desarrollo

| Error | Dónde | Solución | Commit |
|---|---|---|---|
| Cierres inesperados del proceso de pruebas: un fotograma se liberaba mientras se dibujaba | Windows | Los fotogramas se cambian siempre en el hilo de la interfaz | `82f7035` |
| Consultas a libmpv después de cerrarlo (1 de cada 35 cierres) | Windows | Un cerrojo espera a las consultas en curso y anula las siguientes | `82f7035` |
| Marcar un tramo en pausa pasaba al siguiente video | Windows | El final del tramo se distingue del final del video | `7484a59` |
| `Esc` cerraba más que el menú del clic derecho | Windows | Se cierra primero el menú | `fdb5387` |
| El subtítulo quedaba tapado por el volumen y el aviso de retomar | Android | El subtítulo sube por encima | `153902b` |
| «Reintentar» empezaba de cero y se perdía la posición | Windows | Recuerda la última posición real, o la pedida al abrir | `4e51493` |
| El siguiente video podía abrirse en pausa | Windows | La pausa se quita también después de cargar | `dc93249` |

Los dos primeros ya existían antes del rediseño; en la app instalada no se llegó a observar ningún cierre por ellos. El análisis está en la [investigación](../superpowers/specs/2026-12-29-cierre-skiko-investigacion.md).

El último es una carrera con el motor. Al forzar el momento crítico ocurría 4 de 60 veces; sin forzarlo, 0 de 145. Una prueba lo provoca ahora a propósito: fallaba antes del cambio y pasa después.

## 6. Resultados

Ejecución final del 30 de diciembre de 2026, sobre el código de `dc93249`. Después solo ha cambiado la documentación.

| Comprobación | Resultado |
|---|---|
| Pruebas comunes (`:core:model:test`) | 103 de 103 |
| Pruebas de Windows (`:desktop:test`) | 68 de 68 |
| Total | **171 superadas, 0 fallos, 0 omitidas** |
| Android `assembleDebug` | Correcto; 3 APK |
| Android `assembleRelease` | Correcto; 3 APK sin firmar |
| Android `lintDebug` | 0 errores y 13 avisos, ninguno en el reproductor |
| Windows `createDistributable` | Correcto; `Diamond.exe` arranca y lee una carpeta de prueba |

Durante las correcciones finales hubo tres ejecuciones con un fallo cada una. Una destapó el error del siguiente video. Las otras dos eran defectos de pruebas nuevas, no del reproductor: una miraba el aviso demasiado pronto y otra sacaba el ratón simulado de la ventana. Todo quedó corregido.

**A mano, en el emulador (Pixel 6, Android 16):** gestos, bloqueo, vertical y horizontal, pantalla completa, pistas de audio, subtítulos, tramo A-B, repetición, aspecto, cierre forzado, segundo plano y video dañado. En la revisión final se añadieron:
- **Giro durante la reproducción:** sigue sin pausarse ni reiniciarse.
- **Zona segura:** al esconder un video se borra su posición, y al verlo dentro no se guarda ninguna.
- **Reintentar:** sigue donde iba.

Estas pruebas se hicieron antes de las dos últimas correcciones, que no tocan Android.

**Alcance de la comparación visual:** se revisaron parejas de capturas de galería, foto, papelera, ajustes, recorte y álbumes de Windows. Las diferencias venían de los datos de ejemplo y del salto de 5 s. El resto de parejas no se miró una a una; se comprobó que su código no cambia.

## 7. Limitaciones conocidas

- **Las dos:** los fotogramas por segundo pueden faltar en algunos archivos. No se detecta un reemplazo con la misma ruta, tamaño y fecha.
- **Android:** no reproduce WMV ni muestra miniatura al buscar. El volumen va por los pasos del sistema. Con el volumen del móvil al máximo y el reproductor silenciado, la tecla de subir no quita el silencio.
- **Android, caso muy raro visto solo al leer el código:** si el sistema recrea la pantalla justo mientras se esconde un video desde la galería, su posición podría quedar guardada. No se ha reproducido.
- **Windows:** dibuja con el procesador, con un máximo de 2560 px de ancho; el 4K a 60 fps depende del equipo. Al salir de pantalla completa la ventana queda flotante, algo anterior al rediseño y fuera de alcance.
- **Mantenimiento:** la lista de opciones del panel está definida por separado en cada app, unas 15 líneas parecidas.
- **Pruebas:** las pantallas de Android no tienen pruebas automáticas.

## 8. Pendiente de validación física

| Comprobación | Estado actual |
|---|---|
| Sonido real en Windows | Sin comprobar; las pruebas usan una salida muda |
| Sonido real en Android | Sin comprobar |
| Zona segura en un teléfono | Solo en emulador |
| Girar durante la reproducción en un teléfono | Solo en emulador |
| Rendimiento, gestos y consumo en un teléfono | Sin comprobar |
| Versiones de Android distintas de la 16 | Sin comprobar con este reproductor |
| Instalador MSI y firma de los APK `release` | Sin comprobar |

### Cómo comprobarlo

1. **Windows, sonido:** abre un video con voz. Prueba el volumen, `M` dos veces, la velocidad 1.5x, el cambio de pista de audio y el paso al siguiente video.
2. **Teléfono, sonido:** instala el APK `arm64-v8a` y repite lo anterior. Prueba también las teclas de volumen y desconectar los auriculares.
3. **Teléfono, giro:** gira el móvil mientras se reproduce. Debe seguir sin pausa ni salto.
4. **Teléfono, zona segura:** mira 30 s de un video largo, escóndelo y ábrelo desde la zona segura. No debe aparecer «Continúas en…».

## 9. Compilar, ejecutar y resultados

Los requisitos y pasos completos están en el [README](../../README.md#compilar). Rutas desde la carpeta del proyecto:

| Qué | Dónde |
|---|---|
| APK instalables | `app/build/outputs/apk/debug/` |
| APK sin firmar | `app/build/outputs/apk/release/` |
| App de Windows | `desktop/build/compose/binaries/main/app/Diamond/Diamond.exe` |
| Capturas de Android | `app/build/capturas-app/` |
| Capturas de Windows | `desktop/build/capturas-app/` y `desktop/build/capturas/` |

Todo ello queda fuera de Git, y `gradlew clean` lo borra. No se han cambiado los números de versión: Android 0.6.0 (9) y Windows 1.0.0. La carpeta `dist` contiene una compilación del 25 de diciembre, anterior al rediseño.

## 10. Archivos modificados

44 archivos respecto a `master`: 26 nuevos y 18 modificados.

**Comunes a las dos apps (8)**

- `core/designsystem/src/shared/kotlin/dev/galeria/core/designsystem/PlayerParts.kt` (nuevo)
- `core/model/src/main/kotlin/dev/galeria/core/model/player/MediaVolume.kt` (nuevo)
- `core/model/src/main/kotlin/dev/galeria/core/model/player/PlayerLogic.kt`
- `core/model/src/main/kotlin/dev/galeria/core/model/player/ResumeStore.kt` (nuevo)
- `core/model/src/main/kotlin/dev/galeria/core/model/player/ResumeTracker.kt` (nuevo)
- `core/model/src/main/kotlin/dev/galeria/core/model/player/VideoFacts.kt` (nuevo)
- `core/model/src/main/kotlin/dev/galeria/core/model/player/VolumeLevel.kt` (nuevo)
- `core/model/src/main/kotlin/dev/galeria/core/model/settings/AppSettings.kt`

**Windows (7)**

- `desktop/src/main/kotlin/dev/galeria/desktop/AppFiles.kt`
- `desktop/src/main/kotlin/dev/galeria/desktop/AppModel.kt`
- `desktop/src/main/kotlin/dev/galeria/desktop/Mpv.kt`
- `desktop/src/main/kotlin/dev/galeria/desktop/PlayerController.kt`
- `desktop/src/main/kotlin/dev/galeria/desktop/PlayerPanel.kt` (nuevo)
- `desktop/src/main/kotlin/dev/galeria/desktop/PlayerUi.kt`
- `desktop/src/main/kotlin/dev/galeria/desktop/SeekPreview.kt` (nuevo)

**Android (8)**

- `app/src/main/kotlin/dev/galeria/app/GaleriaApp.kt`
- `app/src/main/kotlin/dev/galeria/app/MainActivity.kt`
- `feature/player/src/main/kotlin/dev/galeria/feature/player/PlayerControls.kt`
- `feature/player/src/main/kotlin/dev/galeria/feature/player/PlayerPanel.kt` (nuevo)
- `feature/player/src/main/kotlin/dev/galeria/feature/player/PlayerScreen.kt`
- `feature/player/src/main/kotlin/dev/galeria/feature/player/PlayerViewModel.kt`
- `feature/player/src/main/kotlin/dev/galeria/feature/player/VolumeControl.kt` (nuevo)
- `media/player/src/main/kotlin/dev/galeria/media/player/PlayerEngine.kt`

**Pruebas (15)**

- `core/model/src/test/kotlin/dev/galeria/core/model/player/MediaVolumeTest.kt` (nuevo)
- `core/model/src/test/kotlin/dev/galeria/core/model/player/PlayerLogicTest.kt`
- `core/model/src/test/kotlin/dev/galeria/core/model/player/ResumeStoreTest.kt` (nuevo)
- `core/model/src/test/kotlin/dev/galeria/core/model/player/ResumeTrackerTest.kt` (nuevo)
- `core/model/src/test/kotlin/dev/galeria/core/model/player/VideoFactsTest.kt` (nuevo)
- `core/model/src/test/kotlin/dev/galeria/core/model/player/VolumeLevelTest.kt` (nuevo)
- `core/model/src/test/kotlin/dev/galeria/core/model/settings/AppSettingsTest.kt`
- `desktop/src/test/kotlin/dev/galeria/desktop/PlayerControllerTest.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/PlayerLifecycleTest.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/PlayerPartsTest.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/PlayerUiTest.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/SeekPreviewTest.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/TrimPreviewTest.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/UiHarness.kt` (nuevo)
- `desktop/src/test/kotlin/dev/galeria/desktop/UiTest.kt`

**Documentación (6)**

- `README.md`
- `docs/settings.example.json`
- `docs/superpowers/plans/2026-12-29-reproductor-cinematografico.md` (nuevo)
- `docs/superpowers/specs/2026-12-29-cierre-skiko-investigacion.md` (nuevo)
- `docs/superpowers/specs/2026-12-29-reproductor-cinematografico-design.md` (nuevo)
- `docs/informes/2026-12-30-reproductor-cinematografico.md` (nuevo)

## 11. Commits

Los 22 anteriores a esta fase, el del README y el de este informe, que no puede incluir su propio identificador.

1. `1eb7439` Diseño y plan del reproductor cinematográfico
2. `0022c95` Reproductor: saltos de 5 s, siguiente video y silencio que recuerda el volumen
3. `67b1ffd` Reproductor: guardar posiciones y detectar archivos reemplazados
4. `7f0209f` Reproductor: aspecto, códecs, formato y fotogramas por segundo
5. `ff9e893` Reproductor: piezas visuales comunes
6. `09f8035` Reproductor: investigación del cierre de Skiko
7. `82f7035` Reproductor: proteger la vida de los fotogramas y de libmpv
8. `faf1c96` Reproductor: causa real del fallo intermitente de la prueba de video
9. `e3539c0` Pruebas: comprobar que el reproductor se abre antes de verificar la reproducción
10. `b671278` Reproductor de Windows: motor con carga, datos técnicos, errores, volumen y aspecto
11. `8cf0d71` Reproductor de Windows: pantalla cinematográfica, panel, reanudar y errores
12. `8b7861a` Reproductor de Windows: miniatura al buscar y barra para ventanas estrechas
13. `7484a59` Reproductor de Windows: marcar un tramo en pausa no salta de video ni cambia el recortador
14. `fdb5387` Reproductor de Windows: Esc cierra primero el menú del clic derecho
15. `2e3b19d` Reproductor de Android: reglas de posición y de volumen multimedia
16. `9a00d8d` Reproductor de Android: motor con carga, datos, motivos de error, silencio y posición guardada
17. `c846eb6` Reproductor de Android: pantalla cinematográfica, panel de configuración y volumen
18. `153902b` Reproductor de Android: el subtítulo sube por encima del volumen y del aviso de retomar
19. `eb34418` Plan del reproductor: fase 4 (Android) terminada
20. `0ee3c08` Plan del reproductor: lo que falta por comprobar en Android
21. `4e51493` Reproductor de Windows: «Reintentar» sigue donde iba el video
22. `dc93249` Reproductor de Windows: el siguiente video ya no puede abrirse en pausa
23. `f8d50cb` README: reproductor, requisitos, versiones, limitaciones y pendientes
24. Este informe
