package dev.galeria.core.settings

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.SettingsJson
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow

private object AppSettingsSerializer : Serializer<AppSettings> {
    override val defaultValue = AppSettings()

    override suspend fun readFrom(input: InputStream): AppSettings = try {
        SettingsJson.decode(input.readBytes().decodeToString())
    } catch (e: IllegalArgumentException) { // SerializationException hereda de esta
        throw CorruptionException("Ajustes ilegibles", e)
    }

    override suspend fun writeTo(t: AppSettings, output: OutputStream) = output.write(SettingsJson.encode(t).encodeToByteArray())
}

private val Context.settingsStore: DataStore<AppSettings> by dataStore(
    fileName = "settings.json",
    serializer = AppSettingsSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { AppSettings() },
)

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore
    val settings: Flow<AppSettings> = store.data
    suspend fun update(transform: (AppSettings) -> AppSettings) { store.updateData { transform(it) } }
}
