package dev.galeria.app

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.galeria.core.designsystem.AppTheme
import dev.galeria.core.designsystem.isAppDark
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.feature.files.BusyDialog
import dev.galeria.feature.files.FilesViewModel
import dev.galeria.feature.files.TrashScreen
import dev.galeria.feature.files.VaultScreen
import dev.galeria.feature.files.rememberFileAccess
import dev.galeria.feature.gallery.GalleryActions
import dev.galeria.feature.gallery.GalleryScreen
import dev.galeria.feature.gallery.GalleryViewModel
import dev.galeria.feature.player.PlayerActions
import dev.galeria.feature.player.PlayerScreen
import dev.galeria.feature.player.PlayerViewModel
import dev.galeria.feature.player.TrimScreen
import dev.galeria.feature.player.TrimViewModel
import dev.galeria.feature.settings.SettingsScreen
import dev.galeria.feature.settings.SettingsViewModel
import dev.galeria.feature.viewer.ResizeViewModel
import dev.galeria.feature.viewer.ViewerActions
import dev.galeria.feature.viewer.ViewerScreen
import dev.galeria.media.library.toEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as GaleriaApp
    private val gallery: GalleryViewModel by viewModels { viewModelFactory { initializer { GalleryViewModel(app.media, app.folders) } } }
    private val files: FilesViewModel by viewModels {
        viewModelFactory { initializer { FilesViewModel(app.files, app.pin, app.exporter, app.wallpaper) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // Hasta leer los ajustes no se dibuja nada: así no parpadea el tema por defecto.
            val loaded by app.settings.settings.collectAsStateWithLifecycle(null)
            val settings = loaded ?: return@setContent
            AppTheme(settings) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Navigation(settings) }
            }
        }
    }

    @Composable
    private fun Navigation(settings: AppSettings) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        val overBlack = route?.startsWith("trim") == true || route?.startsWith("viewer") == true || route?.startsWith("player") == true
        val darkIcons = !overBlack && !isAppDark(settings)
        LaunchedEffect(darkIcons) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
        }
        val uri = entry?.arguments?.getString("uri").orEmpty()
        val secret = route == "vault" || isSecret(uri)
        LaunchedEffect(secret, route) {
            // Impide capturas y la vista previa en recientes; al salir de la zona segura, se bloquea.
            if (secret) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (route != null && !secret) files.lock()
        }
        val message by files.message.collectAsStateWithLifecycle()
        LaunchedEffect(message) {
            message?.let { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show(); files.clearMessage() }
        }
        val withAccess = rememberFileAccess(files::canManage)
        val left = { moved: List<MediaEntry> -> gallery.removed(moved.map { it.uri }) }
        val trashAll = { items: List<MediaEntry> -> withAccess { files.trash(items, left) } }
        // Lo que entra en la zona segura no deja rastro en las posiciones guardadas.
        val hidden = { moved: List<MediaEntry> -> onDisk { moved.forEach { app.resume.forget(it.uri) } }; left(moved) }
        val hideAll = { items: List<MediaEntry> ->
            if (!files.vault.value.hasPin) { files.askForPin(); nav.navigate("vault") } else withAccess { files.hide(items, hidden) }
        }
        val trash = { item: MediaEntry -> trashAll(listOf(item)) }
        val hide = { item: MediaEntry -> hideAll(listOf(item)) }
        val takeOut = { item: MediaEntry -> withAccess { files.takeOut(item, gallery::rescan) } }
        val trim = { item: MediaEntry -> nav.navigate("trim/${Uri.encode(item.uri)}") }
        BusyDialog(files)
        NavHost(
            nav, "gallery",
            // Lo que se abre crece un poco al aparecer; al volver, se encoge.
            enterTransition = { fadeIn(tween(220)) + scaleIn(tween(220), 0.94f) }, exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(200)) }, popExitTransition = { fadeOut(tween(160)) + scaleOut(tween(200), 0.94f) },
        ) {
            composable("gallery") {
                GalleryScreen(
                    gallery, settings.activeProfile.gridColumns,
                    GalleryActions(
                        onSettings = { nav.navigate("settings") }, onTrashScreen = { nav.navigate("trash") }, onVault = { nav.navigate("vault") },
                        onColumns = { n -> lifecycleScope.launch { app.settings.update { it.saveProfile(it.activeProfile.copy(gridColumns = n)) } } },
                        onShare = ::share, onTrash = trashAll, onHide = hideAll, beforeRename = withAccess,
                        onRename = { item, name -> files.rename(item, name) { renamed(item, it) } }, details = files::details,
                    ),
                ) { nav.navigate(it.route()) }
            }
            composable("settings") { entry ->
                SettingsScreen(settings, viewModel(entry) { SettingsViewModel(app.settings) }) { nav.popBackStack() }
            }
            composable("trash") { TrashScreen(files, withAccess, onChanged = gallery::rescan) { nav.popBackStack() } }
            composable("vault") {
                // También los videos: la opción de sacarlos está en el visor.
                VaultScreen(files, onOpen = { nav.navigate("viewer/${Uri.encode(it.uri)}") }) { nav.popBackStack() }
            }
            composable("viewer/{uri}") { entry ->
                val uri = entry.arguments?.getString("uri").orEmpty()
                val secret = isSecret(uri)
                val vault by files.vault.collectAsState()
                val list = if (secret) vault.items.mapNotNull { it.toEntry() } else gallery.queue
                // Se vacía al borrar el último, al bloquearse la zona segura o si Android cerró la app en segundo plano.
                if (list.isEmpty()) LaunchedEffect(Unit) { nav.popBackStack(if (secret) "vault" else "gallery", inclusive = false) }
                else ViewerScreen(
                    list, uri, files::details,
                    actions = if (secret) null else ViewerActions(
                        onShare = { share(listOf(it)) },
                        onTrim = trim, onTrash = trash, onHide = hide,
                        beforeRename = withAccess,
                        onRename = { item, name -> files.rename(item, name) { renamed(item, it) } },
                        onWallpaper = files::setWallpaper, screen = app.wallpaper::screen,
                        resize = { convert -> viewModel(entry, key = "convert=$convert") { ResizeViewModel(app.exporter, app.settings, convert) } },
                    ),
                    onTakeOut = takeOut,
                    onBack = { nav.popBackStack() },
                    onPlay = { nav.navigate(it.route()) },
                )
            }
            composable("trim/{uri}") { entry ->
                val item = gallery.queue.firstOrNull { it.uri == entry.arguments?.getString("uri") }
                // Si Android cerró la app en segundo plano ya no hay lista: se vuelve a la galería.
                if (item == null) LaunchedEffect(Unit) { nav.popBackStack("gallery", inclusive = false) }
                else TrimScreen(settings, viewModel(entry) { TrimViewModel(app, app.trimmer, item) }) { nav.popBackStack() }
            }
            composable("player/{uri}") { entry ->
                val uri = entry.arguments?.getString("uri").orEmpty()
                val secret = isSecret(uri)
                val vault by files.vault.collectAsState()
                if (secret && !vault.unlocked) { LaunchedEffect(Unit) { nav.popBackStack("vault", inclusive = false) }; return@composable }
                val player = viewModel(entry) { PlayerViewModel(app, app.media, app.settings, app.resume) }
                val list = if (secret) vault.items.mapNotNull { it.toEntry() } else gallery.queue
                val working by files.busy.collectAsState()
                PlayerScreen(
                    uri, list.filter { it.kind == MediaKind.VIDEO }, player, files::details,
                    actions = if (secret) null else PlayerActions(
                        onShare = { share(listOf(it)) }, onTrim = trim, onTrash = trash, onHide = hide, beforeRename = withAccess,
                        onRename = { item, name, before -> files.rename(item, name) { before(it); renamed(item, it) } },
                    ),
                    onTakeOut = takeOut, busy = working != null,
                ) { nav.popBackStack() }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) files.lock()
    }

    private fun onDisk(block: () -> Unit) { lifecycleScope.launch(Dispatchers.IO) { block() } }

    /** La posición guardada sigue al archivo. */
    private fun renamed(old: MediaEntry, new: MediaEntry) { onDisk { app.resume.moved(old.uri, new.uri) }; gallery.changed(old.uri, new) }

    private fun MediaEntry.route() = (if (kind == MediaKind.VIDEO) "player/" else "viewer/") + Uri.encode(uri)

    /** Solo la zona segura abre archivos por su ruta; el resto llega por MediaStore o por carpetas añadidas. */
    private fun isSecret(uri: String) = uri.startsWith("file:")

    private fun share(items: List<MediaEntry>) {
        val uris = items.map { Uri.parse(it.uri) }
        val kinds = items.map { it.kind }.distinct()
        val type = items.map { it.mimeType }.distinct().singleOrNull()?.ifEmpty { null }
            ?: when (kinds.singleOrNull()) { MediaKind.IMAGE -> "image/*"; MediaKind.VIDEO -> "video/*"; null -> "*/*" }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        // Android concede la lectura a la app elegida a partir de esta lista.
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        startActivity(Intent.createChooser(send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
}
