package dev.galeria.core.model.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 2: identidad «Material Future», morada y oscura. */
private const val SCHEMA = 2

/** Raíz del archivo de ajustes. Todo campo tiene valor por defecto para tolerar archivos antiguos. */
@Serializable
data class AppSettings(
    val schemaVersion: Int = SCHEMA,
    val theme: ThemeSettings = ThemeSettings(),
    val activeProfileId: String = "clasica",
    val profiles: List<UiProfile> = UiProfile.defaults,
    val player: PlayerSettings = PlayerSettings(),
    val export: ExportSettings = ExportSettings(),
) {
    val activeProfile: UiProfile
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull() ?: UiProfile.defaults.first()

    /** Sustituye el perfil con el mismo id o lo añade al final. */
    fun saveProfile(profile: UiProfile): AppSettings {
        val clean = profile.sanitized()
        return copy(profiles = if (profiles.any { it.id == clean.id }) profiles.map { if (it.id == clean.id) clean else it } else profiles + clean)
    }

    /** Los perfiles de fábrica no se borran. Si se borra el activo, pasa a serlo el primero. */
    fun deleteProfile(id: String): AppSettings {
        if (UiProfile.isBuiltIn(id)) return this
        val left = profiles.filter { it.id != id }
        return copy(profiles = left, activeProfileId = if (activeProfileId == id) left.firstOrNull()?.id.orEmpty() else activeProfileId)
    }

    fun resetProfile(id: String): AppSettings = UiProfile.defaults.firstOrNull { it.id == id }?.let(::saveProfile) ?: this
}

private val hexColor = Regex("#[0-9A-Fa-f]{6}")
fun isHexColor(text: String): Boolean = hexColor.matches(text)

@Serializable enum class ThemeMode { SYSTEM, LIGHT, DARK, OLED }

@Serializable
data class ThemeSettings(val mode: ThemeMode = ThemeMode.DARK, val useDynamicColor: Boolean = false)

@Serializable
data class UiProfile(
    val id: String,
    val name: String,
    /** Color de acento como #RRGGBB. */
    val accent: String = BRAND,
    val gridColumns: Int = 3,
    val hudOpacity: Float = 0.6f,
) {
    fun sanitized() = copy(
        name = name.trim().take(40).ifEmpty { "Sin nombre" },
        accent = accent.takeIf(::isHexColor) ?: BRAND,
        gridColumns = gridColumns.coerceIn(MIN_COLUMNS, MAX_COLUMNS),
        hudOpacity = hudOpacity.coerceIn(0f, 1f),
    )

    companion object {
        const val BRAND = "#A855F7"
        const val MIN_COLUMNS = 1
        const val MAX_COLUMNS = 8
        fun isBuiltIn(id: String) = defaults.any { it.id == id }
        val defaults = listOf(
            UiProfile("clasica", "Diamond", BRAND),
            UiProfile("cine", "Cine Minimal", "#E0A030", 2, 0.35f),
            UiProfile("compacto", "Compacto", "#00897B", 5, 0.75f),
        )
    }
}

@Serializable
data class PlayerSettings(
    /** Salto de los botones, las flechas y el doble toque. */
    val doubleTapSeconds: Int = 5,
    val subtitles: SubtitleStyle = SubtitleStyle(),
    /** Al terminar un video empieza el siguiente de la lista. */
    val autoplayNext: Boolean = true,
)

@Serializable enum class SubtitleFont { SANS, SERIF, MONO, CASUAL }

@Serializable enum class SubtitleEdge { NONE, OUTLINE, SHADOW }

@Serializable
data class SubtitleStyle(
    /** 1.0 es el tamaño normal. */
    val sizeScale: Float = 1f,
    val font: SubtitleFont = SubtitleFont.SANS,
    val textColor: String = "#FFFFFF",
    val backgroundColor: String = "#000000",
    val backgroundOpacity: Float = 0f,
    val edge: SubtitleEdge = SubtitleEdge.OUTLINE,
    /** Respeta colores, cursivas y negritas que traiga el archivo. El tamaño siempre es el elegido aquí. */
    val useFileStyles: Boolean = true,
)

@Serializable data class ResolutionPreset(val name: String, val shortSide: Int)

@Serializable
data class ExportSettings(
    val maxMegapixels: Int = 200,
    /** Porcentaje de la RAM libre del dispositivo que puede ocupar una exportación. */
    val ramBudgetPercent: Int = 50,
    val quality: Int = 92,
    val presets: List<ResolutionPreset> = listOf(
        ResolutionPreset("720p", 720), ResolutionPreset("1080p", 1080),
        ResolutionPreset("2K", 1440), ResolutionPreset("4K", 2160),
    ),
    val factors: List<Double> = listOf(0.5, 1.5, 2.0, 4.0),
)

object SettingsJson {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true; coerceInputValues = true }
    fun encode(value: AppSettings): String = json.encodeToString(AppSettings.serializer(), value)
    fun decode(text: String): AppSettings = json.decodeFromString(AppSettings.serializer(), text).migrated()

    /** Estrena la identidad nueva una sola vez, y solo donde seguían los valores de fábrica. Lo que el usuario cambió se respeta. */
    private fun AppSettings.migrated(): AppSettings {
        if (schemaVersion >= SCHEMA) return this
        val old = UiProfile("clasica", "Galería Clásica", "#9C27B0")
        return copy(
            schemaVersion = SCHEMA, theme = if (theme.mode == ThemeMode.SYSTEM) theme.copy(mode = ThemeMode.DARK) else theme,
            profiles = profiles.map { p ->
                if (p.id != old.id) p
                else p.copy(name = if (p.name == old.name) "Diamond" else p.name, accent = if (p.accent.equals(old.accent, true)) UiProfile.BRAND else p.accent)
            },
        )
    }
}
