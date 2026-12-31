package dev.galeria.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.galeria.core.designsystem.*
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.datatransfer.DataFlavor
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.io.File
import kotlinx.coroutines.delay

fun main(args: Array<String>) = application {
    val scope = rememberCoroutineScope()
    val app = remember { AppModel(AppFiles.default(), scope).also { m -> args.firstOrNull()?.let(m::openFile) } }
    val screen = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val window = rememberWindowState(WindowPlacement.Maximized, position = WindowPosition(Alignment.Center), size = floatingSize(DpSize(screen.width.dp, screen.height.dp)))
    val frame = remember(window) { WindowFrame(window) }
    val keys = remember { Keys() }
    val icon = rememberAppIcon()
    Window(::exitApplication, window, title = "Diamond", icon = icon, onPreviewKeyEvent = { keys.handle(it) }) {
        DisposableEffect(Unit) {
            this@Window.window.minimumSize = Dimension(640, 480)
            frame.window = this@Window.window
            // Al volver a la ventana se buscan cambios hechos desde otros programas.
            val listener = object : WindowFocusListener {
                override fun windowGainedFocus(e: WindowEvent) = app.rescan()
                override fun windowLostFocus(e: WindowEvent) = Unit
            }
            this@Window.window.addWindowFocusListener(listener)
            onDispose { this@Window.window.removeWindowFocusListener(listener) }
        }
        LaunchedEffect(window.placement) { frame.restoreNormal() }
        App(app, keys, frame.fullscreen, frame::fullscreen)
    }
}

/** Teclas de toda la app ([global]) y de la pantalla que se está viendo ([handler]). Lo que no usen llega a los campos de texto. */
class Keys {
    var global: ((KeyEvent) -> Boolean)? = null
    var handler: ((KeyEvent) -> Boolean)? = null
    fun handle(e: KeyEvent) = e.type == KeyEventType.KeyDown && (global?.invoke(e) == true || handler?.invoke(e) == true)
}

@Composable
fun OnKeys(keys: Keys, handler: (KeyEvent) -> Boolean) {
    val current by rememberUpdatedState(handler)
    DisposableEffect(keys) {
        val mine: (KeyEvent) -> Boolean = { current(it) }
        keys.handler = mine
        onDispose { if (keys.handler === mine) keys.handler = null }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun App(app: AppModel, keys: Keys, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val icon = rememberAppIcon()
    var dropping by remember { mutableStateOf(false) }
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { dropping = true }
            override fun onExited(event: DragAndDropEvent) { dropping = false }
            override fun onEnded(event: DragAndDropEvent) { dropping = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val files = (event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>).orEmpty().filterIsInstance<File>()
                if (files.isNotEmpty()) app.dropped(files)
                return files.isNotEmpty()
            }
        }
    }
    DisposableEffect(keys) {
        keys.global = { e ->
            val browsing = app.screen.let { it == Screen.Gallery || it == Screen.Trash || it == Screen.Settings }
            val tab = when (e.key) { Key.One -> Tab.PHOTOS; Key.Two -> Tab.VIDEOS; Key.Three -> Tab.ALBUMS; else -> null }
            when {
                !e.isCtrlPressed || e.isAltPressed || !browsing -> false // AltGr llega como Ctrl+Alt: es para escribir
                tab != null -> { app.switchTo(Screen.Gallery); app.gallery.open(tab); true }
                e.key == Key.Comma -> { app.switchTo(Screen.Settings); true }
                else -> false
            }
        }
        onDispose { keys.global = null }
    }
    LaunchedEffect(Unit) { if (app.entries == null) app.rescan() }
    LaunchedEffect(app.message) { app.message?.let { app.message = null; snackbar.showSnackbar(it) } }
    AppTheme(app.settings) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize().dragAndDropTarget({ !app.gallery.draggingOut && it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }, target)) {
                val compact = maxWidth < 900.dp
                AnimatedContent(app.screen, transitionSpec = { fade }, contentKey = { it.layer }) { screen ->
                    when (screen) {
                        Screen.Gallery, Screen.Trash, Screen.Settings -> Row {
                            Sidebar(app, screen, compact, icon)
                            AnimatedContent(screen, Modifier.weight(1f), transitionSpec = { fade }) { part ->
                                when (part) { Screen.Trash -> TrashScreen(app, keys); Screen.Settings -> SettingsScreen(app); else -> GalleryScreen(app, keys) }
                            }
                        }
                        is Screen.Trim -> TrimScreen(app, screen.item)
                        is Screen.Viewing -> {
                            val item = app.queue.firstOrNull { it.uri == screen.uri }
                            if (item == null) LaunchedEffect(screen) { if (app.screen == screen) app.back() }
                            else if (item.isVideo) PlayerScreen(app, item, keys, fullscreen, onFullscreen)
                            else ViewerScreen(app, item, keys, fullscreen, onFullscreen)
                        }
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
                AnimatedVisibility(dropping, enter = fadeIn(), exit = fadeOut()) { DropHint() }
            }
        }
        BusyDialog(app.busy)
    }
}

private val fade = ContentTransform(fadeIn(tween(180)), fadeOut(tween(120)), sizeTransform = null)

/** Las pantallas con la misma capa comparten estructura y no se animan al pasar de una a otra. */
private val Screen.layer get() = when (this) { is Screen.Viewing -> "ver"; is Screen.Trim -> "recortar"; else -> "explorar" }

@Composable
fun rememberAppIcon() = remember { BitmapPainter(AppModel::class.java.getResourceAsStream("/icono.png")!!.use { it.readBytes() }.decodeToImageBitmap(), filterQuality = FilterQuality.High) }

@Composable
private fun DropHint() = Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.85f)).padding(24.dp).border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large)) {
    EmptyState(Symbols.Download, "Suéltalo aquí", "Las carpetas se añaden a la galería; las fotos y los videos se abren. Nada se mueve de su sitio.")
}

/** Solo aparece si la operación tarda. */
@Composable
private fun BusyDialog(label: String?) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(label) { visible = false; if (label != null) { delay(500); visible = true } }
    if (visible && label != null) Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large) {
            Row(Modifier.padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) { CircularProgressIndicator(); Text(label) }
        }
    }
}
