package dev.galeria.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.files.freeFile
import dev.galeria.core.model.player.AbLoop
import dev.galeria.core.model.video.CropRect
import dev.galeria.core.model.video.TrimRange
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.*

private const val FRAMES = 10
private fun precise(ms: Long) = formatTime(ms) + ".${ms.coerceAtLeast(0) / 100 % 10}"

@Composable
fun TrimScreen(app: AppModel, item: MediaEntry) {
    val scope = rememberCoroutineScope()
    val created = remember { runCatching { PlayerController(scope, app.config.volume, silentPlayback) } }
    val player = created.getOrNull() ?: return Note(created.exceptionOrNull()?.message ?: "No se pudo abrir el video")
    val state = player.state
    val duration = state.durationMs
    var range by remember { mutableStateOf(TrimRange(0, 0)) }
    var shape by remember { mutableStateOf(CropShape.WHOLE) }
    var crop by remember { mutableStateOf(CropRect()) }
    var fast by remember { mutableStateOf(false) }
    var frames by remember { mutableStateOf(emptyList<ImageBitmap>()) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val aspect = if (state.height > 0) state.width.toFloat() / state.height else 16f / 9

    DisposableEffect(player) { player.open(item.uri, paused = true); onDispose { player.close() } }
    LaunchedEffect(duration > 0) { if (duration > 0) { range = TrimRange(0, duration); loadFrames(item, duration) { frames = frames + it } } }
    SideEffect { player.onEnded = { player.seekTo(range.startMs); player.play() } }

    fun setEdge(start: Boolean, ms: Long, exact: Boolean) {
        if (duration <= 0) return
        range = if (start) range.withStart(ms) else range.withEnd(ms, duration)
        player.repeatBetween(if (range.isWhole(duration)) AbLoop() else AbLoop().withA(range.startMs).withB(range.endMs))
        player.pause(); player.seekTo(if (start) range.startMs else range.endMs, exact)
    }
    fun save() {
        player.pause(); progress = 0f
        val asCopy = fast && crop.isWhole
        job = scope.launch {
            var target: File? = null
            var done = false
            try {
                withContext(Dispatchers.IO) { if (!app.files.exports.isDirectory && !app.files.exports.mkdirs()) throw IOException("No se pudo crear ${app.files.exports.path}") }
                target = freeFile(app.files.exports, "${item.file.nameWithoutExtension}_recorte.${if (asCopy) item.file.extension else "mp4"}")
                Ffmpeg.run(
                    Ffmpeg.trimArgs(item.file, target, range.takeUnless { it.isWhole(duration) }, crop.takeUnless { it.isWhole }, state.width, state.height, asCopy), range.lengthMs,
                ) { p -> scope.launch { if (progress != null) progress = p } }
                done = true
                app.message = "Copia guardada: ${target.path}"
                app.rescan(); app.back()
            } catch (e: IOException) { app.message = e.message ?: "No se pudo recortar el video" } finally { progress = null; if (!done) target?.delete() }
        }
    }

    AppTheme(app.settings, dark = true) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                Toolbar("Recortar video", item.name, app::back) {
                    Button(::save, Modifier.padding(end = 12.dp), enabled = duration > 0 && progress == null && (!range.isWhole(duration) || !crop.isWhole)) { Text("Guardar copia") }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(20.dp), Alignment.Center) {
                    val height = min(maxWidth.value / aspect, maxHeight.value)
                    Box(Modifier.size((height * aspect).dp, height.dp)) {
                        VideoSurface(player, Modifier.fillMaxSize())
                        if (shape != CropShape.WHOLE) CropOverlay(crop, shape.aspect?.let { it / aspect }) { crop = it }
                    }
                    state.error?.let { Text(it) }
                }
                Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp).background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large).padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilledIconButton({
                            if (!state.playing && state.positionMs !in range.startMs until range.endMs - 100) player.seekTo(range.startMs)
                            player.toggle()
                        }) { Icon(if (state.playing) Symbols.PauseFill else Symbols.PlayArrowFill, if (state.playing) "Pausar" else "Reproducir el tramo") }
                        Text("${precise(state.positionMs)} / ${precise(duration)}", Modifier.weight(1f))
                        Text("Quedan ${precise(range.lengthMs)}", color = MaterialTheme.colorScheme.accentText)
                    }
                    Timeline(frames, duration, range, state.positionMs, { player.pause(); player.seekTo(it) }, ::setEdge)
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Edge("Inicio", range.startMs, Modifier.weight(1f)) { setEdge(true, it, true) }
                        Edge("Final", range.endMs, Modifier.weight(1f)) { setEdge(false, it, true) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Chips(CropShape.entries.map { it to it.label }, shape) { shape = it; crop = it.startingCrop(crop, aspect) } }
                        Text(if (crop.isWhole) "Corte rápido: sin pérdida, pero puede empezar un poco antes" else "Al cambiar el encuadre hay que recodificar", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodySmall)
                        Switch(fast && crop.isWhole, { fast = it }, enabled = crop.isWhole)
                    }
                }
            }
        }
        progress?.let { p ->
            AlertDialog(
                {}, confirmButton = { TextButton({ job?.cancel() }) { Text("Cancelar") } }, title = { Text("Recortando…") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { LinearProgressIndicator({ p }, Modifier.fillMaxWidth()); Text("${(p * 100).toInt()} %") } },
            )
        }
    }
}

private suspend fun loadFrames(item: MediaEntry, durationMs: Long, onFrame: (ImageBitmap) -> Unit) {
    for (i in 0 until FRAMES) {
        val temp = withContext(Dispatchers.IO) { File.createTempFile("tira", ".jpg") }
        try {
            Ffmpeg.run(listOf("-ss", "%.3f".format(java.util.Locale.ROOT, durationMs * (2 * i + 1) / (2.0 * FRAMES) / 1000), "-noaccurate_seek", "-i", item.uri, "-frames:v", "1", "-vf", "scale=-2:120", "-update", "1", temp.path))
            onFrame(Images.decode(temp).asComposeImageBitmap())
        } catch (_: IOException) { return } finally { temp.delete() } // sin tira se puede recortar igual
    }
}

@Composable
private fun Edge(label: String, ms: Long, modifier: Modifier, onChange: (Long) -> Unit) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    @Composable fun Step(text: String, delta: Long) = TextButton({ onChange(ms + delta) }, Modifier.semantics { contentDescription = "$label $text segundos" }) { Text(text) }
    Text(label); Step("−1", -1000); Step("−0.1", -100)
    Text(precise(ms), Modifier.weight(1f), textAlign = TextAlign.Center)
    Step("+0.1", 100); Step("+1", 1000)
}

@Composable
private fun Timeline(frames: List<ImageBitmap>, duration: Long, range: TrimRange, position: Long, onSeek: (Long) -> Unit, onEdge: (Boolean, Long, Boolean) -> Unit) {
    val current by rememberUpdatedState(range)
    val total by rememberUpdatedState(duration)
    val edge by rememberUpdatedState(onEdge)
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = "Tira de tiempo: arrastra el inicio o el final" }
            .pointerInput(Unit) { detectTapGestures { onSeek((it.x / size.width * total).toLong()) } }
            .pointerInput(Unit) {
                var start = true
                var ms = 0f
                detectHorizontalDragGestures(
                    onDragStart = { at ->
                        val x = at.x / size.width * total
                        start = abs(x - current.startMs) <= abs(x - current.endMs)
                        ms = (if (start) current.startMs else current.endMs).toFloat()
                    },
                    onDragEnd = { edge(start, ms.toLong(), true) },
                ) { change, dx -> change.consume(); ms += dx / size.width * total; edge(start, ms.toLong(), false) }
            },
    ) {
        Row(Modifier.fillMaxSize().clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHighest)) { frames.forEach { Image(it, null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) } }
        if (duration > 0) Canvas(Modifier.fillMaxSize()) {
            fun x(ms: Long) = ms.toFloat() / duration * size.width
            val r = Rect(x(range.startMs), 0f, x(range.endMs), size.height)
            shadeOutside(r)
            drawRect(accent, r.topLeft, r.size, style = Stroke(3.dp.toPx()))
            for (e in listOf(r.left, r.right)) drawLine(accent, Offset(e, 0f), Offset(e, size.height), 8.dp.toPx())
            drawLine(Color.White, Offset(x(position), 0f), Offset(x(position), size.height), 2.dp.toPx())
        }
    }
}
