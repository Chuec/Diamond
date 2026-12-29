package dev.galeria.desktop

import com.sun.jna.platform.win32.KnownFolders
import com.sun.jna.platform.win32.Shell32Util
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.SettingsJson
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Dónde guarda la app sus cosas. La variable GALERIA_HOME permite probarla sin tocar los datos reales. */
class AppFiles(val home: File, val pictures: File, val videos: File) {
    val thumbnails = File(home, "miniaturas")
    val trash = File(home, "papelera")
    /** Dónde se quedó cada video. */
    val positions = File(home, "posiciones.json")
    /** Las copias editadas van siempre aquí; nunca se sobrescribe un original. */
    val exports = File(pictures, "Diamond")
    private val settingsFile = File(home, "ajustes.json")
    private val configFile = File(home, "carpetas.json")

    fun loadSettings(): AppSettings = read(settingsFile, AppSettings()) { SettingsJson.decode(it) }
    fun saveSettings(value: AppSettings) = write(settingsFile, SettingsJson.encode(value))
    fun loadConfig(): DesktopConfig = read(configFile, DesktopConfig(listOf(pictures.path, videos.path).distinct())) { json.decodeFromString(DesktopConfig.serializer(), it) }
    fun saveConfig(value: DesktopConfig) = write(configFile, json.encodeToString(DesktopConfig.serializer(), value))

    private fun <T> read(file: File, default: T, decode: (String) -> T): T {
        if (!file.isFile) return default
        return try { decode(file.readText()) } catch (_: IOException) { default } catch (_: SerializationException) {
            // Se aparta en vez de pisarlo: podría recuperarse a mano.
            file.copyTo(File(file.path + ".dañado"), overwrite = true)
            default
        }
    }

    private fun write(file: File, text: String) {
        file.parentFile.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(text)
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        fun default(): AppFiles {
            System.getenv("GALERIA_HOME")?.let { root -> return File(root).let { AppFiles(File(it, "datos"), File(it, "Imágenes"), File(it, "Videos")) } }
            return AppFiles(
                File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "Diamond"),
                File(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Pictures)), File(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Videos)),
            )
        }
    }
}

@Serializable
data class DesktopConfig(val folders: List<String>, val thumbSize: Int = 170, val volume: Int = 100, val lastVolume: Int = 100, val showPanel: Boolean = true, val showViewerPanel: Boolean = false)
