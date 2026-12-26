# Galería Universal: diseño

Estado: aprobado el 2026-12-24.

## Intención

App nativa de Android que funciona como galería y reproductor universal de imágenes y videos,
100 % local, sin telemetría, personalizable y con edición básica. Uso personal o código abierto.
La lógica pura debe poder reutilizarse en una futura versión de escritorio.

## Objetivos

- Reproducir y mostrar la mayor cantidad posible de formatos.
- Exportar imágenes re-escaladas sin cierres por memoria y sin tocar nunca el original.
- Interfaz bonita, con temas y perfiles intercambiables.

## No objetivos

- Nube, cuentas, anuncios o analítica. La app no declara el permiso `INTERNET`.
- Versión de escritorio en este proyecto (solo se deja el núcleo portable).
- Modelo de upscaling por IA (solo se deja la interfaz `ImageScaler`).

Sería un fracaso: perder o sobrescribir un original, o cerrarse por `OutOfMemoryError` al exportar.

## Restricciones

- minSdk 26 (Android 8).
- FFmpegKit original está retirado: cualquier fork queda aislado tras una interfaz en su propio módulo.
- Media3 fijado a la versión estable que soporte NextLib (1.11.1 al escribir esto).
- FFmpeg con componentes GPL: si la app se distribuye, su código debe publicarse con licencia compatible.
- `Bitmap.compress` exige el resultado completo en RAM: las salidas grandes usan un codificador por franjas.
- `-c copy` solo corta con exactitud en keyframes: el corte preciso exige recodificar.

## Enfoques considerados

1. **FFmpeg completo (GPL), aislado en un módulo.** Más formatos y calidad; obliga a abrir el código al distribuir. **Elegido.**
2. **Build LGPL con códecs H.264/HEVC del móvil.** Permite código cerrado; más limitado.

## Módulos

- `app`: actividad, navegación, permisos, inyección manual de dependencias.
- `core`: modelo y cálculos en Kotlin puro; ajustes (DataStore + JSON); tema.
- `media`: MediaStore, reproductor, procesamiento de imagen, FFmpeg.
- `feature`: galería, reproductor, visor, ajustes.

MVVM: pantalla Compose -> ViewModel -> caso de uso o repositorio -> fuente de datos.

## Fases

| Fase | Contenido |
|---|---|
| 1 | Cuadrícula simple, reproductor y re-escalado seguro; esquemas de ajustes |
| 2 | Filtros por carpeta/tipo/fecha, SAF, perfiles y temas en UI, estilo de subtítulos |
| 3 | Recorte temporal y espacial, compartir, repetir carpeta |
| 4 | Conversión en cola con WorkManager, upscaling avanzado |

## Fase 1: reproductor

- Arrastre vertical: izquierda brillo, derecha volumen, con indicador discreto.
- Doble toque lateral: -/+10 s (configurable). Arrastre horizontal: búsqueda. Pellizco: zoom; con zoom, arrastrar desplaza.
- Selección de pistas de audio y subtítulos; archivos externos `.srt`, `.ass`, `.vtt`; desfase en ms.
- Velocidad de 0.25x a 4.0x en pasos de 0.05x, conservando el tono.
- Bucle A-B.
- Bloqueo: oculta controles y barras del sistema y anula todos los gestos. Se abre manteniendo pulsado 1.5 s, con anillo de progreso.

## Fase 1: re-escalado

- Presets (720p, 1080p, 1440p, 2160p), factores (0.5x, 1.5x, 2x, 4x) o medida propia; candado de proporción y recorte opcional.
- Modos: rápido (bilineal) y nítido (Lanczos).
- Antes de exportar: dimensiones, RAM necesaria y MB estimados, con estado seguro / advertencia / bloqueado.
- Proceso fuera del hilo principal, cancelable, con progreso y límite de seguridad configurable.
- Dentro del presupuesto de RAM: JPG, PNG o WebP. Por encima: PNG escrito por franjas.
- Guardado como copia nueva vía MediaStore; si falla o se cancela, se elimina la entrada parcial.

## Pruebas

- Unitarias (JVM) para dimensiones, estimación, gestos, bucle A-B, desfase, Lanczos y codificador PNG.
- Compilación del APK y prueba manual en dispositivo o emulador para reproducción y gestos.

## A criterio de quien construye

Nombres, detalles visuales, estructura interna de cada módulo y versiones exactas compatibles entre sí.
