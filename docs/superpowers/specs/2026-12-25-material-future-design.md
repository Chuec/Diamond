# Diamond: rediseño Material Future

**Objetivo:** misma identidad en Android y Windows, con la interacción propia de cada uno. No se quita ninguna función ni cambia el acceso a los archivos.

## Compartido (`core/designsystem/src/shared`)
Paleta (#121116, #201D26, #A855F7, #7136B5, #F5F3F8, #AAA4B2, #38323F), letra, iconos, miniaturas, tarjetas de álbum, menús, encuadre, controles de ajustes y formatos de fecha y tamaño.
Es una carpeta de código y no un módulo multiplataforma: las dos versiones de Compose usan los mismos nombres de paquete, así que basta con compilarla dos veces, sin plugins ni dependencias nuevas.

## Android
Barra inferior flotante (lateral desde 600 dp), selección arrastrando, pellizco para cambiar columnas, visor inmersivo (deslizar abajo cierra, arriba muestra detalles).

## Escritorio
Barra lateral fija (solo iconos por debajo de 900 dp), barra superior, panel de propiedades, tira de miniaturas en el visor.
Un clic selecciona y el doble clic abre. Ctrl y Mayús amplían la selección. Soltar una carpeta la añade a la galería; soltar archivos los abre; arrastrar hacia fuera copia. Nada se mueve.
La duración de los videos se lee con FFmpeg y se guarda junto a las miniaturas.

## Decisiones
- Tema oscuro por defecto; los ajustes de fábrica se migran una sola vez y los personalizados se respetan.
- El desenfoque solo se calcula en la superficie del panel.
- Animaciones de 120 a 200 ms.
