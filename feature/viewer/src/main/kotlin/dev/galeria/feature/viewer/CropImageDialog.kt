package dev.galeria.feature.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.galeria.core.designsystem.CropOverlay
import dev.galeria.core.designsystem.CropShape
import dev.galeria.core.designsystem.CropShapes
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.video.CropRect
import kotlin.math.min

/** Recorte de una foto a pantalla completa. Guarda siempre una copia. */
@Composable
internal fun CropImageDialog(item: MediaEntry, viewModel: ResizeViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var shape by remember { mutableStateOf(CropShape.FREE) }
    var crop by remember { mutableStateOf(CropRect(0.1f, 0.1f, 0.9f, 0.9f)) }
    LaunchedEffect(item.uri) { viewModel.open(item) }
    val close = { viewModel.cancel(); onClose() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(Symbols.ArrowBack, "Volver") }
                    Text("Recortar foto", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Button({ viewModel.saveCrop(crop) }, enabled = state.source != null && !crop.isWhole && state.progress == null) { Text("Guardar copia") }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), Alignment.Center) {
                    state.source?.let { size ->
                        val aspect = size.width.toFloat() / size.height
                        val height = min(maxWidth.value / aspect, maxHeight.value)
                        Box(Modifier.size((height * aspect).dp, height.dp)) {
                            AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                            if (shape != CropShape.WHOLE) CropOverlay(crop, shape.aspect?.let { it / aspect }) { crop = it }
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp)) {
                    state.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
                    state.message?.let { Text(it) }
                    state.source?.let { Text("Quedará de ${(crop.width * it.width).toInt()} × ${(crop.height * it.height).toInt()} píxeles", style = MaterialTheme.typography.bodySmall) }
                    CropShapes(shape, { shape = it; state.source?.let { s -> crop = it.startingCrop(crop, s.width.toFloat() / s.height) } })
                }
            }
        }
    }
}
