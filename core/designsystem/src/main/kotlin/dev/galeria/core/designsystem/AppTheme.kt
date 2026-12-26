package dev.galeria.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.ThemeMode

@Composable
fun isAppDark(settings: AppSettings): Boolean = when (settings.theme.mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.OLED -> true
}

/** Incluida en la app: así no hereda la letra que el usuario haya puesto en el teléfono. */
@OptIn(ExperimentalTextApi::class)
private val inter = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.inter, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

@Composable
fun AppTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isAppDark(settings)
    val oled = settings.theme.mode == ThemeMode.OLED
    val context = LocalContext.current
    val scheme = if (settings.theme.useDynamicColor && Build.VERSION.SDK_INT >= 31) {
        val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (oled) dynamic.copy(background = Color.Black, surface = Color.Black) else dynamic
    } else futureScheme(hexColor(settings.activeProfile.accent), dark, oled)
    FutureTheme(scheme, inter, blur = Build.VERSION.SDK_INT >= 31, content = content)
}
