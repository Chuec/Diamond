# Diamond: reproductor cinematográfico

**Estado:** aprobado el 2026-12-29.
**Objetivo:** un reproductor de video sobrio y cómodo, donde manda el video y los controles aparecen solo cuando hacen falta, en Android y Windows.
**Plan:** [../plans/2026-12-29-reproductor-cinematografico.md](../plans/2026-12-29-reproductor-cinematografico.md)

## Alcance

**Entra:** la pantalla del reproductor en cada app, su motor, y los ajustes y piezas comunes que necesita.
**No entra:** galería, visor de fotos, pantalla de Ajustes, navegación, recorte de video, audio independiente ni dependencias nuevas.
**Sería un fracaso:** perder una función actual, dejar los controles parpadeando, o retomar un video donde no toca.

## Enfoque

| Opción | Resultado |
|---|---|
| **Elegida:** conservar motores y pantallas; compartir solo las piezas visuales | Mismo aspecto, con interacción propia de cada plataforma y riesgo acotado |
| Una sola pantalla para las dos apps | Mezcla lo táctil con ratón y teclado, y los dos motores tienen estados distintos |
| Pintar por GPU en Windows | Aliviaría la CPU, pero obliga a rehacer cómo se muestra el video |

Motores: Media3/ExoPlayer con FFmpeg de respaldo (Android) y libmpv (Windows). Las piezas comunes van en `core/designsystem/src/shared`, que ya compilan las dos apps.

## Aspecto

- Fondo `#000000`. Barra y panel negros translúcidos, borde de 1 dp `#38323F`, esquinas de 16 dp.
- Texto `#F5F3F8`; secundario `#AAA4B2`.
- Acento: el del perfil activo (`#A855F7` en Diamond). Solo en progreso, volumen y elemento elegido. `#7136B5` para el fondo de lo elegido.
- Se respetan el acento, los colores dinámicos y la «Oscuridad de los controles del video» que ya se eligen en Ajustes.
- Botones sin relleno; reproducir es mayor, no de otro color.
- Aparecer 160 ms, desaparecer 220 ms, solo con fundido. Sin brillos ni desenfoque sobre el video.

```
Windows y Android horizontal
 ←  Nombre del video                         3 de 12
                       (video)
 ╭─────────────────────────────────────────────────╮
 │ 12:04 ━━━━━━━━━━●───────────────────────  48:30 │
 │ 🔊 ━━●─       ⏮  ↺5   ▶   5↻  ⏭          ⚙  ⛶  │
 ╰─────────────────────────────────────────────────╯

Android vertical                 Panel ⚙
 ╭────────────────────────────╮   ╭──────────────────────────╮
 │ 12:04 / 48:30     🔊  ⚙  ⛶ │   │ Velocidad          1x  › │
 │ ━━━━━━━●────────────────── │   │ Subtítulos    Español  › │
 │    ⏮   ↺5   ▶   5↻   ⏭    │   │ Audio         Estéreo  › │
 ╰────────────────────────────╯   │ Aspecto       Ajustar  › │
                                  │ Repetir            No    │
                                  │ Repetir un tramo (A-B)   │
                                  │ Siguiente video      ●─  │
                                  │ Información            › │
                                  │ ── Archivo ──            │
                                  ╰──────────────────────────╯
```

- En Android el botón de volumen abre un deslizador; en Windows está siempre a la vista si la ventana mide al menos 760 dp de ancho.
- «Marcar B» y «Quitar A-B» aparecen como una pastilla sobre la barra mientras se usa el bucle.
- El panel ⚙ sustituye a los tres puntos y al panel lateral, y conserva **todas** sus opciones: sincronización y estilo de subtítulos, velocidad fina de 0.25x a 4x, girar, bloquear, compartir, recortar, renombrar, zona segura y borrar. En la zona segura sigue ofreciendo solo «Sacar».
- En Windows, el clic derecho sigue abriendo el menú donde está el puntero.

## Comportamiento

### Visibilidad de los controles
Se ocultan tras 2.5 s sin actividad en Windows y 3.5 s en Android (o más, si el sistema lo pide por accesibilidad). **No se ocultan** si:
- el video está en pausa, cargando o con error;
- el cursor está sobre la barra o el título, o hay un dedo o botón pulsado en ellos;
- se arrastra el progreso o el volumen;
- hay abierto un panel, menú, diálogo o selector de archivos;
- hay una operación de archivo en marcha.

Reaparecen al mover el ratón, hacer clic, tocar o usar un atajo. En Windows el clic sigue pausando y el doble clic sigue cambiando a pantalla completa. Los subtítulos suben según el alto real de la barra.

### Saltos
- 5 s en instalaciones nuevas. Un archivo de ajustes existente conserva su valor.
- Afecta a botones, flechas y doble toque; el icono muestra el número elegido.
- Hoy el valor se guarda junto con cualquier otro ajuste, así que un 10 guardado no revela si se eligió. **Se conserva siempre.** En Android, quien nunca cambió ningún ajuste no tiene archivo y pasa a 5.

### Reanudar
- Se retoma en el punto guardado con un aviso de 8 s: «Continúas en 12:04», **Continuar** (cierra el aviso) y **Empezar de nuevo**.
- Se guarda si el video dura al menos 60 s, se han visto al menos 10 s y queda más de 15 s y más del 5 %. Fuera de eso se borra la marca, también al terminar.
- Se guarda cada 5 s de reproducción y al pausar, buscar, cambiar de video, pasar a segundo plano y salir. Un cierre forzado pierde como mucho unos 5 s.
- El archivo se escribe aparte y luego sustituye al anterior: un corte no lo deja a medias. Si se daña, se empieza de cero sin avisar.
- No se escribe nada hasta que el motor informa de una posición real, para no pisar la marca con un cero al abrir.
- Un archivo se reconoce por su dirección, su tamaño y su **fecha de modificación**. Si cambia cualquiera, se empieza de cero. Los tres datos ya vienen con la lista de la galería (MediaStore, carpetas añadidas y Windows): no se lee el archivo. Si uno no se conoce (vale 0), no se compara.
- Al renombrar, la marca se conserva. Máximo 500 videos; sale el más antiguo.
- **Zona segura:** nunca se guarda, y al esconder un video se borra su marca.
- Todo queda en el dispositivo: `posiciones.json`, en los datos de la app.

### Al terminar un video

| Repetir | Siguiente video activado | Desactivado |
|---|---|---|
| No | Pasa al siguiente; se detiene en el último | Se detiene |
| Este video | Repite | Repite |
| Toda la lista | Sigue y vuelve al primero | Igual |

El interruptor está en ⚙, empieza activado y se recuerda.

### Volumen
- Quitar el silencio devuelve el último volumen audible. Bajar el deslizador a 0 cuenta como silenciar, y se recuerda el nivel previo al arrastre.
- **Windows:** se recuerda entre sesiones.
- **Android:** el deslizador y el gesto usan el volumen multimedia del sistema. Silenciar solo calla el reproductor, sin tocar el del sistema; subir el volumen por cualquier vía quita el silencio.

### Pantalla completa
- **Windows:** como ahora (botón, F, F11, doble clic; Esc sale).
- **Android:** mantiene ocultas las barras del sistema aunque aparezcan los controles. **Nunca cambia la orientación**: gira solo si el móvil lo permite. «Girar pantalla» sigue en ⚙ como acción manual.

### Aspecto
Ajustar (por defecto): entero, sin deformar. Original: a su tamaño real en píxeles, reducido solo si no cabe. Llenar: ocupa todo y recorta. Se mantiene el zoom con dos dedos en Android.

### Vista previa al buscar
- **Windows:** miniatura y tiempo sobre la barra, al pasar el cursor y al arrastrar. La produce una segunda instancia de libmpv, sin sonido, creada al primer uso y cerrada tras 10 s sin usarse. Si falla, queda solo el tiempo.
- **Android:** el propio video se mueve al arrastrar, como hoy, y se añade el tiempo sobre el dedo. Un segundo decodificador puede dejar sin recursos a algunos móviles.

### Información
Nombre, resolución, formato, códec de video, códec de audio, **fotogramas por segundo**, duración y tamaño, más la fecha y la carpeta que ya se muestran. Lo que el motor no dé, no aparece.

### Carga y errores
- Anillo discreto en el centro, solo si la espera supera 400 ms.
- Tarjeta con el motivo y **Reintentar**, **Siguiente** (si hay) y **Volver**. No se salta solo al siguiente.
- Motivos: archivo ausente, sin permiso, formato no reconocido, sin pista reproducible, el dispositivo no puede decodificarlo u otro (con código).

## Limitaciones conocidas
- Windows pinta por CPU con un máximo de 2560 px de ancho: 4K a 60 fps depende del equipo, y en ventanas mayores «Original» no es exactamente 1:1.
- Los fotogramas por segundo pueden faltar en algunos archivos, sobre todo en Android con el lector FFmpeg.
- No se detecta un archivo reemplazado por otro con la misma dirección, el mismo tamaño y la misma fecha, en segundos: por ejemplo, con una herramienta que copie también la fecha. Distinguirlo exigiría leer el contenido. A la inversa, si un programa cambia la fecha sin tocar el video, se pierde la marca.
- Android no reproduce WMV.
- Detectado y fuera de alcance: en Windows, al salir de pantalla completa la ventana queda flotante aunque antes estuviera maximizada. Está en el código común con el visor de fotos.

## Se da por bueno cuando
1. Las 81 pruebas actuales siguen pasando. Solo cambian los pasos que abrían el menú de tres puntos del reproductor.
2. Pasan las pruebas nuevas del plan.
3. Subtítulos, audio, bucle A-B, repetición, bloqueo y gestos se comprueban uno a uno en el emulador.
4. Las capturas de galería, visor, papelera, ajustes y recorte no muestran cambios.
