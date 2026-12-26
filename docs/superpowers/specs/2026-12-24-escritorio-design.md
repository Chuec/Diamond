# Galería Universal para PC (Windows): diseño

Decisiones tomadas por Claude el 2026-12-24 sin confirmación, porque el usuario estaba fuera y pidió avanzar así. Todas se pueden revisar.

**Objetivo:** la misma galería y el mismo reproductor del móvil, en Windows, todo local y sin sobrescribir originales al editar.

| Decisión | Motivo | Alternativa descartada |
|---|---|---|
| Compose Desktop en el módulo `:desktop`, dentro del mismo proyecto | Reutiliza `core:model` sin copiarlo | Electron o .NET: habría que reescribir la lógica |
| Reproductor libmpv, pintado en memoria | Admite casi cualquier formato y deja los menús por encima del video | Ventana nativa incrustada: tapa los menús |
| FFmpeg para miniaturas, recortes y fotos HEIC/AVIF | Un solo componente para todo | Una librería por formato |
| Papelera propia, con apartados de imágenes y videos | Igual que en el móvil: nada se borra solo | Papelera de Windows |
| Sin zona segura en esta versión | En un PC, ocultar una carpeta no protege nada: hay que cifrarla | Carpeta oculta con PIN: daría una seguridad falsa |
| Carpeta con `.exe`, sin instalador | No cambia nada en el equipo sin permiso | MSI (`gradlew :desktop:packageMsi`, sin probar) |

**Límites conocidos:** el video se pinta por software, a un máximo de 2560 px de ancho; los datos del tema y del marco de recorte están repetidos respecto a `core:designsystem`, que depende de Android.

**Pendiente:** zona segura cifrada, cola de conversión (fase 4) e instalador.
