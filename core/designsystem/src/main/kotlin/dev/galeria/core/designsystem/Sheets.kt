package dev.galeria.core.designsystem

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.galeria.core.model.MediaEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsSheet(item: MediaEntry, load: suspend (MediaEntry) -> List<Pair<String, String>>, onClose: () -> Unit) {
    val rows by produceState(emptyList<Pair<String, String>>(), item.uri) { value = load(item) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.spacedBy(18.dp)) {
                Text("Detalles", style = MaterialTheme.typography.titleLarge)
                DetailRows(listOf("Nombre" to item.name, "Fecha" to formatDate(item.dateSeconds)) + rows)
            }
        }
    }
}

/** Oculta las barras del sistema mientras se mira una foto o un video, y las devuelve al salir. */
@Composable
fun ImmersiveBars(activity: Activity, visible: Boolean) {
    fun controller() = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    LaunchedEffect(visible) {
        controller().apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
            if (visible) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity) { onDispose { controller().show(WindowInsetsCompat.Type.systemBars()) } }
}
