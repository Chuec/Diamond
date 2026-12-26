package dev.galeria.core.designsystem

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

/** Lo que se ve detrás de los paneles de cristal. */
class Backdrop(internal val layer: GraphicsLayer) { internal var origin by mutableStateOf(Offset.Zero) }

@Composable
fun rememberBackdrop(): Backdrop { val layer = rememberGraphicsLayer(); return remember(layer) { Backdrop(layer) } }

/** Contenido que un panel [glass] puede desenfocar. [background] lo hace opaco: sin él, el texto se vería nítido a través del panel. */
fun Modifier.behindGlass(backdrop: Backdrop, background: Color): Modifier = onGloballyPositioned { backdrop.origin = it.positionInRoot() }.drawWithContent {
    backdrop.layer.record { drawRect(background); this@drawWithContent.drawContent() }
    drawLayer(backdrop.layer)
}

/** Panel translúcido. Desenfoca solo su propia superficie, así cuesta poco aunque la cuadrícula se mueva debajo. */
@Composable
fun Modifier.glass(shape: Shape, backdrop: Backdrop? = null, tint: Color = glassTint(), border: Boolean = true): Modifier {
    val blurred = if (backdrop != null && LocalBlur.current) rememberGraphicsLayer() else null
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.clip(shape).drawBehind {
        if (blurred != null && backdrop != null) {
            val radius = 24.dp.toPx()
            blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
            blurred.record { translate(backdrop.origin.x - at.x, backdrop.origin.y - at.y) { drawLayer(backdrop.layer) } }
            drawLayer(blurred)
        }
        drawRect(tint)
    }.then(if (border) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), shape) else Modifier)
}
