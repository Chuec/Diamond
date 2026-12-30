<div align="center">

<img src="docs/capturas/icono.png" width="112" alt="Icono de Diamond">

# Diamond

**Galería y reproductor de fotos y videos para Android y Windows.**
Sin anuncios, sin cuentas y sin enviar nada a Internet.

![Android 8+](https://img.shields.io/badge/Android-8.0%2B-A855F7)
![Windows 10 y 11](https://img.shields.io/badge/Windows-10%20y%2011-7136B5)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-201D26)

<img src="docs/capturas/pc-galeria.png" width="820" alt="Galería en Windows con barra lateral y panel de propiedades">

</div>

## Capturas

<div align="center">

<img src="docs/capturas/movil-galeria.png" width="200" alt="Galería en Android"> <img src="docs/capturas/movil-seleccion.png" width="200" alt="Selección de varias fotos"> <img src="docs/capturas/movil-visor.png" width="200" alt="Opciones de una foto"> <img src="docs/capturas/movil-menu.png" width="200" alt="Menú lateral">

<img src="docs/capturas/pc-visor.png" width="820" alt="Visor de fotos en Windows con tira de miniaturas">

</div>

## Funciones

| | Android | Windows |
|---|:---:|:---:|
| Fotos y videos por fechas, álbumes y búsqueda por nombre | ✓ | ✓ |
| Selección múltiple para compartir y borrar | ✓ | ✓ ¹ |
| Papelera: nada se elimina hasta que tú la vacías | ✓ | ✓ |
| Renombrar, ver detalles y poner como fondo de pantalla | ✓ | ✓ |
| Recortar, reescalar y cambiar el formato de fotos (JPG, PNG, WebP) | ✓ | ✓ |
| Recortar la duración y el encuadre de videos | ✓ | ✓ |
| Subtítulos externos (`.srt`, `.ass`, `.vtt`) con estilo y sincronización ajustables | ✓ | ✓ |
| Velocidad, pista de audio, repetición y bucle de un tramo (A-B) | ✓ | ✓ |
| Retomar los videos donde se quedaron y pasar solo al siguiente | ✓ | ✓ |
| Temas claro, oscuro y negro, con color de acento a elegir | ✓ | ✓ |
| Zona segura con PIN | ✓ | — |
| Gestos de brillo, volumen y avance en el reproductor | ✓ | — |
| Clic derecho, arrastrar y soltar, y atajos de teclado | — | ✓ |

¹ En Windows, «compartir» copia los archivos para pegarlos donde quieras.

Editar guarda siempre una copia nueva: el original no se toca.

**Formatos.** Imágenes: JPG, PNG, WebP, GIF, BMP, HEIC y AVIF. Videos: MP4, MKV, WebM, AVI, MOV, FLV, 3GP, TS, VOB, OGV y MPG, entre otros. WMV solo se reproduce en Windows.

## El reproductor

Fondo negro y controles que se ocultan solos: a los 2.5 s en Windows y a los 3.5 s en Android. Se quedan a la vista en pausa, con un error o mientras los usas.

| | Android | Windows |
|---|---|---|
| Panel ⚙ | Velocidad, subtítulos, audio, aspecto, repetir, tramo A-B, siguiente automático, información y acciones del archivo. Además, girar y bloquear la pantalla | Las mismas opciones de reproducción y archivo; también con clic derecho sobre el video |
| Saltos | Botones y doble toque a los lados | Botones y flechas |
| Buscar un punto | Arrastrando en la barra o sobre el video, que se mueve a la vez | Con una miniatura sobre la barra al señalar o arrastrar |
| Volumen | Usa el volumen multimedia del móvil; silenciar solo calla el reproductor | Propio de la app; se recuerda entre sesiones |
| Pantalla completa | Oculta las barras del sistema y nunca fuerza el giro | Botón, doble clic, `F` o `F11` |

- **Retomar:** al volver a un video aparece «Continúas en…», con **Continuar** y **Empezar de nuevo**. Vale para videos de 60 s o más, si has visto al menos 10 s y queda más de 15 s y más del 5 %. Si el archivo cambia de tamaño o de fecha, empieza de cero.
- **Siguiente video:** viene activado y se apaga en ⚙. Se detiene en el último, salvo que elijas repetir toda la lista.
- **Saltos:** son de 5 s en instalaciones nuevas. Si ya tenías ajustes guardados, se conserva tu valor.
- **Velocidad:** de 0.25x a 4x.
- **Aspecto:** ajustar, original o llenar.
- **Información:** resolución, formato, códecs, fotogramas por segundo, duración y tamaño. Lo que el archivo no indique no aparece.
- **Errores:** se explica el motivo y se ofrece **Reintentar**, **Siguiente** (si hay) y **Volver**. Reintentar sigue donde ibas.

## Privacidad

- Todo se procesa en el dispositivo. No hay telemetría ni servidores.
- La app de Android **no tiene permiso de Internet**, así que no podría enviar nada aunque quisiera.
- En Android pide acceso a todos los archivos porque la papelera, la zona segura y renombrar necesitan mover fotos creadas por otras apps.
- Para retomar los videos se guardan en el dispositivo la ruta, el tamaño, la fecha y la posición de los últimos 500, en `posiciones.json`. En Android está entre los datos privados de la app; en Windows, en `%LOCALAPPDATA%\Diamond`. Los videos de la zona segura nunca se anotan, y al esconder uno se borra su posición.

> [!WARNING]
> La **zona segura** se protege con un PIN y con el aislamiento de Android, pero los archivos no están cifrados. Además, **se pierde al desinstalar la app o borrar sus datos**: saca antes lo que quieras conservar.

## Atajos en Windows

**Galería**

| Tecla | Acción |
|---|---|
| Doble clic o `Intro` | Abrir |
| `Ctrl` o `Mayús` + clic | Seleccionar varios |
| `Ctrl`+`1`, `2`, `3` | Fotos, Videos, Álbumes |
| `Ctrl`+`F` | Buscar |
| `Ctrl`+`A` | Seleccionar todo |
| `Ctrl`+`C` | Copiar para compartir |
| `Ctrl`+`I` | Panel de propiedades |
| `F2` | Renombrar |
| `Supr` | Mover a la papelera |

**Reproductor**

| Tecla | Acción |
|---|---|
| `Espacio`, `K` o clic | Pausar o seguir |
| `←`, `→` | Retroceder o avanzar |
| `↑`, `↓` o rueda del ratón | Volumen |
| `M` | Silenciar |
| `N` o `AvPág`, `P` o `RePág` | Video siguiente o anterior |
| `F`, `F11` o doble clic | Pantalla completa |
| `I` | Información |
| `F2`, `Supr`, `Ctrl`+`C` | Renombrar, mover a la papelera, copiar para compartir |
| `Esc` | Cerrar el menú o el panel, salir de pantalla completa o volver |

## Requisitos

| | Para usarla | Probada en |
|---|---|---|
| Android | Android 8.0 o posterior | Emulador Pixel 6 con Android 16. **Ningún teléfono físico** |
| Windows | Windows 10 u 11 de 64 bits (x64) | Windows 11 |

## Compilar

Necesitas:

- **JDK 21**, con `JAVA_HOME` apuntando a él.
- **SDK de Android** con la plataforma 37.2. Android Studio crea `local.properties` al abrir el proyecto; si no lo usas, créalo tú con `sdk.dir=` y la ruta del SDK.
- Conexión a Internet la primera vez: Gradle descarga las bibliotecas, con las versiones fijadas en `gradle/libs.versions.toml`.

Las órdenes se escriben en la carpeta del proyecto, con `.\gradlew` en PowerShell o `gradlew` en el símbolo del sistema.

### Android

```
gradlew :app:assembleDebug
```

Los APK quedan en `app/build/outputs/apk/debug`, uno por tipo de procesador:

| Archivo | Para |
|---|---|
| `app-arm64-v8a-debug.apk` | Casi todos los móviles actuales |
| `app-armeabi-v7a-debug.apk` | Móviles antiguos de 32 bits |
| `app-x86_64-debug.apk` | Emuladores |

Para instalarlo, copia el APK al móvil y ábrelo, o usa `adb install -r` seguido de su ruta.

### Windows

El motor de video no está en el repositorio porque supera el tamaño que admite GitHub. Descarga estos dos archivos y colócalos en `desktop/appResources/windows-x64`:

| Archivo | Origen | Versión probada |
|---|---|---|
| `libmpv-2.dll` | [shinchiro/mpv-winbuild-cmake](https://github.com/shinchiro/mpv-winbuild-cmake/releases), paquete `mpv-dev-x86_64` | 20261210 |
| `ffmpeg.exe` | [gyan.dev](https://www.gyan.dev/ffmpeg/builds/), versión *essentials* | 9.1 |

```
gradlew :desktop:run                   abrir la app
gradlew :desktop:createDistributable   crear la carpeta con Diamond.exe
```

El programa queda en `desktop/build/compose/binaries/main/app/Diamond`. Es una carpeta completa, con su propio Java: para llevarlo a otro equipo hay que copiarla entera, no solo `Diamond.exe`.

### Generar una versión

1. Sube el número de versión: `versionCode` y `versionName` en `app/build.gradle.kts`, y `packageVersion` en `desktop/build.gradle.kts`.
2. Ejecuta las pruebas de abajo.
3. **Windows:** usa `createDistributable` y comprime la carpeta resultante. El proyecto también declara un instalador (`gradlew :desktop:packageMsi`), pero no se ha comprobado con esta versión.
4. **Android:** `gradlew :app:assembleRelease` deja los APK en `app/build/outputs/apk/release`. Salen **sin firmar** y Android no los instala así: antes hay que firmarlos con una clave propia, por ejemplo con `apksigner`. El proyecto no incluye clave ni configuración de firma, y ese paso no se ha probado.

Los APK `debug` sí se instalan, pero van firmados con la clave de pruebas de cada equipo. Uno compilado en otro ordenador no puede actualizar al anterior: habría que desinstalar, y eso borra la zona segura.

`gradlew clean` borra todo lo generado, también los APK y las capturas.

### Pruebas

```
gradlew :core:model:test   lógica común (103 pruebas)
gradlew :desktop:test      motor de video e interfaz de Windows (68; requiere los dos archivos anteriores)
gradlew :app:lintDebug     revisión de Android
```

Las pantallas de Android no tienen pruebas automáticas: se revisan a mano en un emulador. Las de Windows funcionan sin sonido y guardan capturas en `desktop/build/capturas`.

La variable de entorno `GALERIA_HOME` hace que la app de Windows use solo esa carpeta, con `Imágenes` y `Videos` dentro, para probar sin tocar tus archivos.

## Limitaciones conocidas

**Las dos**
- Los fotogramas por segundo pueden faltar en algunos archivos, por ejemplo en MKV en Android.
- Si se reemplaza un video por otro con la misma ruta, tamaño y fecha, se retoma como si fuera el anterior.

**Android**
- No reproduce WMV.
- El volumen cambia por los pasos del sistema. Con el volumen del móvil al máximo y el reproductor silenciado, la tecla de subir no quita el silencio: hay que usar el botón.

**Windows**
- El video se dibuja con el procesador, con un máximo de 2560 px de ancho. La fluidez en 4K a 60 fps depende del equipo.
- Al salir de pantalla completa, la ventana queda flotante aunque antes estuviera maximizada.

### Pendiente de comprobar

| Qué | Estado |
|---|---|
| Sonido real | Sin comprobar en ninguna de las dos |
| Android en un teléfono | Sin comprobar: rendimiento, gestos y consumo |
| Zona segura con el reproductor | Solo en emulador |
| Girar el móvil durante la reproducción | Solo en emulador |
| Versiones de Android distintas de la 16 | Sin comprobar con este reproductor |

## Cómo está organizado

Las dos apps comparten la lógica y el diseño; la interacción es propia de cada una.

| Módulo | Contenido |
|---|---|
| `core:model` | Lógica sin Android: escalado, gestos, bucle A-B, posiciones guardadas, papelera y ajustes |
| `core:designsystem` | Diseño *Material Future*. `src/shared` lo compilan las dos apps |
| `core:settings` | Ajustes guardados en JSON ([ejemplo](docs/settings.example.json)) |
| `media:*` | Biblioteca, reproductor, recorte de video y exportación de imágenes en Android |
| `feature:*` | Pantallas de Android |
| `app` | App de Android |
| `desktop` | App de Windows |

Las decisiones de diseño están en [docs/superpowers/specs](docs/superpowers/specs).

<details>
<summary><b>Notas técnicas</b></summary>

- La papelera de Android está en `.GaleriaUniversal/papelera`, en la misma memoria que el archivo. El nombre viene de la primera versión y se conserva para no perder lo que ya haya dentro.
- La de Windows está en `%LOCALAPPDATA%\Diamond\papelera`, junto a los ajustes y las miniaturas. Borrar esa carpeta elimina su contenido.
- Media3 y NextLib deben subir de versión a la vez (`gradle/libs.versions.toml`).
- El desenfoque de los paneles necesita Android 12; en versiones anteriores son casi opacos.
- Google Play solo admite el permiso `MANAGE_EXTERNAL_STORAGE` en ciertos tipos de app.
- Si se salta dentro de la última línea de un subtítulo externo, Android puede no mostrarla hasta la siguiente.

</details>

## Créditos

| Componente | Uso | Licencia |
|---|---|---|
| [Jetpack Compose](https://developer.android.com/compose) y [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) | Interfaz | Apache 2.0 |
| [Media3](https://github.com/androidx/media) | Reproducción y recorte en Android | Apache 2.0 |
| [NextLib](https://github.com/anilbeesetti/nextlib) | Más formatos de video en Android | GPL 3.0 |
| [Coil](https://github.com/coil-kt/coil) y [Telephoto](https://github.com/saket/telephoto) | Miniaturas y zoom | Apache 2.0 |
| [mpv](https://mpv.io) y [FFmpeg](https://ffmpeg.org) | Video en Windows | GPL en las versiones indicadas |
| [Inter](https://rsms.me/inter/) | Tipografía | [SIL OFL](docs/licencias/Inter-OFL.txt) |
| [Material Symbols](https://fonts.google.com/icons) | Iconos | Apache 2.0 |
