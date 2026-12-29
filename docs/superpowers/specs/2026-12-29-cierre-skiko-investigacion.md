# Cierre inesperado de Skiko: investigación

Estado: causa identificada y reproducida. Medidas 1 y 2 aprobadas y aplicadas en `PlayerController.kt` y `Mpv.kt`; pruebas en `PlayerLifecycleTest.kt`.

## Síntoma

El proceso de `UiTest.videos` se cerró 3 veces dentro de `skiko` (`RenderNode_nDrawInto` dos veces, `RenderNode_nEndRecording` una).

## Recorrido de un fotograma

1. `Mpv.paint`, en el hilo `mpv-imagen`, pinta en memoria nueva y crea una `Image` inmutable.
2. `PlayerController` hace `scope.launch { show(image) }`. `show` cambia `frame` y cierra el fotograma anterior.
3. `VideoSurface` lee `frame` y lo dibuja en el hilo de la interfaz.

El diseño exige que los pasos 2 y 3 ocurran en el mismo hilo, pero el código no lo garantiza: depende del `scope` recibido.

## Causa

`runSkikoComposeUiTest` usa por defecto `UnconfinedTestDispatcher`, que ejecuta `show` en el hilo que lo llama: `mpv-imagen`. Ese hilo cierra un fotograma mientras el de la interfaz puede estar grabándolo, y Skia acaba usando un objeto destruido.

| Prueba | Resultado |
|---|---|
| Volcados 1 y 2 | El objeto usado tiene la tabla de una clase base (funciones sin implementar); salto a `0x400000004`, dato que está en esa tabla |
| `UiTest.videos` real | 201 de 201 fotogramas cambiados en `mpv-imagen` |
| Laboratorio, sin libmpv, igual que hoy | 3 de 3 cierres en 3-4 s, con las mismas direcciones que los volcados 1 y 2 |
| Igual, pero cerrando el fotograma después y en el hilo de la interfaz | 0 de 3 cierres |
| Igual, pero con `show` en el hilo de la interfaz | 0 de 3 cierres |

El tercer volcado (`nEndRecording`) tiene otra huella. Encaja con la misma carrera, pero no se ha reproducido por separado.

## ¿Afecta a la app instalada?

No se ha observado. En una ventana real de Compose, 785 de 785 fotogramas se cambiaron en el hilo de la interfaz. `Mpv`, `PlayerController` y `PlayerUi` son iguales en `master`: el riesgo en las pruebas ya existía antes del rediseño.

## Segundo problema, este sí en la app

`PlayerController.close()` cancela la lectura periódica del estado, pero no espera a la que esté en curso. Esa lectura sigue llamando a libmpv después de `mpv_terminate_destroy`. En la ventana real: 1 de cada 35 cierres, 8 llamadas cada vez (dos pasadas). Es memoria liberada y puede cerrar la app, aunque no se ha visto ningún cierre por ello. No es la causa de los tres volcados.

## Hipótesis descartadas

| Hipótesis | Por qué |
|---|---|
| Falta de memoria | El error es un acceso inválido, y se reproduce con memoria libre |
| Demasiados procesos de prueba | También ocurrió con 2 procesos y con uno solo por versión |
| libmpv escribe fuera de su memoria | 0 bytes fuera en 6 tamaños, 25 fotogramas cada uno |
| libmpv es necesario para el fallo | Se reproduce sin él |
| Las piezas visuales de la fase 2 | Ninguna pantalla las usa; el laboratorio tampoco |
| Abrir y cerrar el reproductor | 88 ciclos sin cierre: el fallo ocurre durante la reproducción |

Aquellos 88 ciclos sin fallo no probaban nada: la carrera seguía ahí.

## Medidas

1. `PlayerController`: `scope.launch(Dispatchers.Main) { show(image) }`, para no depender del `scope`.
2. `Mpv`: un cerrojo de lectura y escritura; las llamadas posteriores al cierre no llegan a libmpv.
3. Pruebas: `show` siempre en el hilo de la interfaz, y usar `Mpv` después de cerrarlo sin efecto.

Probadas juntas en la copia: `UiTest` 4/4, `EngineTest` 9/9, y ventana real con 34 cierres sin incidencias. La 1, además, llevó 184 de 184 fotogramas de `UiTest.videos` al hilo de la interfaz.

**Alcance:** ambos archivos son internos del reproductor, pero la pantalla de recorte también los usa. `TrimUi.kt` no se modifica.

## Pruebas y límites

Las cuatro pruebas de `PlayerLifecycleTest` fallaban antes de las medidas: una encontró el fotograma liberado durante el dibujo y las otras tres se bloqueaban, porque libmpv no respondía después de destruirse.

- `Mpv.close()` espera a las consultas en curso; mientras tanto ocupa el hilo de la interfaz. La prueba exige menos de 2 s.
- El tercer volcado (`nEndRecording`) no se ha reproducido por separado.
- La espera «avanza» de `UiTest.videos` falla a ratos, igual antes que después de estas medidas (1 de 5 en ambos casos; con dos procesos a la vez, 3 de 3). No es el reproductor: el doble clic de la prueba se queda en una selección y la app sigue en la galería. Pendiente en la tarea 5.
