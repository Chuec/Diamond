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
| Temas claro, oscuro y negro, con color de acento a elegir | ✓ | ✓ |
| Zona segura con PIN | ✓ | — |
| Gestos de brillo, volumen y avance en el reproductor | ✓ | — |
| Clic derecho, arrastrar y soltar, y atajos de teclado | — | ✓ |

¹ En Windows, «compartir» copia los archivos para pegarlos donde quieras.

Editar guarda siempre una copia nueva: el original no se toca.

**Formatos.** Imágenes: JPG, PNG, WebP, GIF, BMP, HEIC y AVIF. Videos: MP4, MKV, WebM, AVI, MOV, FLV, 3GP, TS, VOB, OGV y MPG, entre otros. WMV solo se reproduce en Windows.

## Privacidad

- Todo se procesa en el dispositivo. No hay telemetría ni servidores.
- La app de Android **no tiene permiso de Internet**, así que no podría enviar nada aunque quisiera.
- En Android pide acceso a todos los archivos porque la papelera, la zona segura y renombrar necesitan mover fotos creadas por otras apps.

> [!WARNING]
> La **zona segura** se protege con un PIN y con el aislamiento de Android, pero los archivos no están cifrados. Además, **se pierde al desinstalar la app o borrar sus datos**: saca antes lo que quieras conservar.

## Atajos en Windows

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
| `F` | Pantalla completa |
| `Espacio` | Pausar o seguir |
| `N`, `P` | Video siguiente o anterior |
| `Esc` | Volver |

## Compilar

Necesitas **JDK 21**, con `JAVA_HOME` apuntando a él, y el **SDK de Android** con la plataforma 37.2. Android Studio crea `local.properties` al abrir el proyecto; si no lo usas, créalo tú con `sdk.dir=` y la ruta del SDK.

### Android

```
gradlew :app:assembleDebug
```

Los instaladores quedan en `app/build/outputs/apk/debug`. Para casi todos los móviles actuales es `app-arm64-v8a-debug.apk`.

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

El programa queda en `desktop/build/compose/binaries/main/app/Diamond`.

### Pruebas

```
gradlew :core:model:test   lógica común
gradlew :desktop:test      motor de video e interfaz de Windows (requiere los dos archivos anteriores)
gradlew :app:lintDebug     revisión de Android
```

La variable de entorno `GALERIA_HOME` hace que la app de Windows use solo esa carpeta, para probar sin tocar tus archivos.

## Cómo está organizado

Las dos apps comparten la lógica y el diseño; la interacción es propia de cada una.

| Módulo | Contenido |
|---|---|
| `core:model` | Lógica sin Android: escalado, gestos, bucle A-B, papelera y ajustes |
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
