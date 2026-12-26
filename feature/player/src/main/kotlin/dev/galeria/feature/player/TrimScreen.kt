@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.galeria.feature.player

import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.galeria.core.designsystem.AppTheme
import dev.galeria.core.designsystem.CropOverlay
import dev.galeria.core.designsystem.CropShape
import dev.galeria.core.designsystem.CropShapes
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.designsystem.shadeOutside
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.ThemeMode
import dev.galeria.core.model.video.CropRect
import dev.galeria.media.player.PlayerEngine
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

private fun formatPrecise(ms: Long) = formatTime(ms) + String.format(Locale.ROOT, ".%d", ms / 100 % 10)

@Composable
fun TrimScreen(settings: AppSettings, viewModel: TrimViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback by viewModel.engine.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.engine.pause() }
    KeepScreenOn(playback.isPlaying || state.progress != null)

    // Oscuro siempre, como el reproductor: así se juzga mejor la imagen.
    AppTheme(settings.copy(theme = settings.theme.copy(mode = ThemeMode.DARK))) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack) { Icon(Symbols.ArrowBack, "Volver") }
                    Text("Recortar video", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Button(viewModel::save, enabled = state.canSave && state.progress == null) { Text("Guardar copia") }
                }
                BoxWithConstraints(Modifier.weight(1f)) {
                    if (maxWidth > maxHeight) Row {
                        Preview(viewModel.engine, playback.videoAspect, playback.error, state, viewModel::setCrop, Modifier.weight(1f).fillMaxHeight())
                        Tools(state, playback.positionMs, playback.isPlaying, viewModel, Modifier.width(380.dp).verticalScroll(rememberScrollState()))
                    } else Column {
                        Preview(viewModel.engine, playback.videoAspect, playback.error, state, viewModel::setCrop, Modifier.weight(1f).fillMaxWidth())
                        Tools(state, playback.positionMs, playback.isPlaying, viewModel, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        state.progress?.let { p ->
            AlertDialog(
                {}, confirmButton = { TextButton(viewModel::cancel) { Text("Cancelar") } }, title = { Text("Recortando…") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearProgressIndicator({ p }, Modifier.fillMaxWidth())
                        Text("${(p * 100).toInt()} %. No cierres la app hasta que termine.")
                    }
                },
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            )
        }
        state.message?.let { text ->
            val close = { viewModel.clearMessage(); if (state.saved) onBack() }
            AlertDialog(close, confirmButton = { TextButton(close) { Text("Aceptar") } }, title = { Text(if (state.saved) "Listo" else "No se pudo recortar") }, text = { Text(text) })
        }
    }
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
}

@Composable
private fun Preview(engine: PlayerEngine, aspect: Float, error: String?, state: TrimState, onCrop: (CropRect) -> Unit, modifier: Modifier) {
    // El margen deja espacio para coger las esquinas sin activar el gesto «atrás».
    BoxWithConstraints(modifier.padding(horizontal = 24.dp, vertical = 12.dp), Alignment.Center) {
        val a = if (aspect > 0) aspect else 16f / 9
        val height = min(maxWidth.value / a, maxHeight.value)
        Box(Modifier.size((height * a).dp, height.dp)) {
            AndroidView({ SurfaceView(it).also(engine.player::setVideoSurfaceView) }, Modifier.fillMaxSize(), onRelease = engine.player::clearVideoSurfaceView)
            if (state.shape != CropShape.WHOLE) CropOverlay(state.crop, state.shape.aspect?.let { it / a }, Modifier.systemGestureExclusion(), onCrop)
        }
        if (error != null) Text(error, Modifier.background(Color.Black.copy(alpha = 0.8f)).padding(16.dp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Tools(state: TrimState, position: Long, playing: Boolean, viewModel: TrimViewModel, modifier: Modifier) {
    Column(modifier.padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledIconButton(viewModel::togglePlay) { Icon(if (playing) Symbols.PauseFill else Symbols.PlayArrowFill, if (playing) "Pausar" else "Reproducir el tramo") }
            Text("${formatPrecise(position)} / ${formatPrecise(state.durationMs)}", Modifier.weight(1f))
            Text("Quedan ${formatPrecise(state.range.lengthMs)}", color = MaterialTheme.colorScheme.primary)
        }
        Timeline(state, position, viewModel)
        Edge("Inicio", state.range.startMs) { viewModel.setEdge(true, it, exact = true) }
        Edge("Final", state.range.endMs) { viewModel.setEdge(false, it, exact = true) }
        CropShapes(state.shape, viewModel::setShape)
    }
}

/** Ajuste fino: en un video largo, un píxel de la tira equivale a más de un segundo. */
@Composable
private fun Edge(label: String, ms: Long, onChange: (Long) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    @Composable fun Step(text: String, delta: Long) = TextButton({ onChange(ms + delta) }, Modifier.semantics { contentDescription = "$label $text segundos" }) { Text(text) }
    Text(label, Modifier.width(48.dp))
    Step("−1", -1000); Step("−0.1", -100)
    Text(formatPrecise(ms), Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1)
    Step("+0.1", 100); Step("+1", 1000)
}

@Composable
private fun Timeline(state: TrimState, position: Long, viewModel: TrimViewModel) {
    val current by rememberUpdatedState(state)
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxWidth().height(56.dp).systemGestureExclusion().semantics { contentDescription = "Tira de tiempo: arrastra el inicio o el final" }
            .pointerInput(Unit) { detectTapGestures { viewModel.seek((it.x / size.width * current.durationMs).toLong(), exact = true) } }
            .pointerInput(Unit) {
                var start = true
                var ms = 0f
                detectHorizontalDragGestures(
                    onDragStart = { at ->
                        val x = at.x / size.width * current.durationMs
                        start = abs(x - current.range.startMs) <= abs(x - current.range.endMs)
                        ms = (if (start) current.range.startMs else current.range.endMs).toFloat()
                    },
                    onDragEnd = { viewModel.setEdge(start, ms.toLong(), exact = true) },
                ) { change, dx ->
                    change.consume()
                    ms += dx / size.width * current.durationMs
                    viewModel.setEdge(start, ms.toLong(), exact = false)
                }
            },
    ) {
        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            state.frames.forEach { Image(it.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) }
        }
        if (state.durationMs > 0) Canvas(Modifier.fillMaxSize()) {
            fun x(ms: Long) = ms.toFloat() / state.durationMs * size.width
            val r = Rect(x(state.range.startMs), 0f, x(state.range.endMs), size.height)
            shadeOutside(r)
            drawRect(accent, r.topLeft, r.size, style = Stroke(3.dp.toPx()))
            for (edge in listOf(r.left, r.right)) drawLine(accent, Offset(edge, 0f), Offset(edge, size.height), 8.dp.toPx())
            drawLine(Color.White, Offset(x(position), 0f), Offset(x(position), size.height), 2.dp.toPx())
        }
    }
}
