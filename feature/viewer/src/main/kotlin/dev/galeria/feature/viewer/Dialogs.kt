package dev.galeria.feature.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.image.PixelSize
import dev.galeria.media.image.WallpaperPlace

@Composable
internal fun WallpaperDialog(item: MediaEntry, screen: PixelSize, onSet: (Boolean, WallpaperPlace) -> Unit, onClose: () -> Unit) {
    var fill by rememberSaveable { mutableStateOf(true) }
    var place by remember { mutableStateOf(WallpaperPlace.BOTH) }
    AlertDialog(
        onClose, title = { Text("Establecer como fondo") },
        confirmButton = { TextButton({ onSet(fill, place) }) { Text("Establecer") } }, dismissButton = { TextButton(onClose) { Text("Cancelar") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                AsyncImage(
                    item.uri, "Vista previa",
                    Modifier.height(260.dp).aspectRatio(screen.width.toFloat() / screen.height).background(Color.Black).border(1.dp, MaterialTheme.colorScheme.outline),
                    contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
                )
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    FilterChip(fill, { fill = true }, { Text("Llenar pantalla") })
                    FilterChip(!fill, { fill = false }, { Text("Imagen completa") })
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    for ((p, label) in listOf(WallpaperPlace.HOME to "Inicio", WallpaperPlace.LOCK to "Bloqueo", WallpaperPlace.BOTH to "Ambos"))
                        FilterChip(place == p, { place = p }, { Text(label) })
                }
                Text("Se ajusta a tu pantalla (${screen.width} × ${screen.height}); si es más pequeña, se amplía. La foto original no cambia.", style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
