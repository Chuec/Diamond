package dev.galeria.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.galeria.core.model.settings.UiProfile
import dev.galeria.core.model.settings.isHexColor

/** Colores base de «Material Future». Las dos aplicaciones, móvil y escritorio, compilan este mismo archivo. */
object Future {
    val Ink = Color(0xFF121116)
    val Surface = Color(0xFF201D26)
    val Purple = Color(0xFFA855F7)
    val DeepPurple = Color(0xFF7136B5)
    val Text = Color(0xFFF5F3F8)
    val TextMuted = Color(0xFFAAA4B2)
    val Border = Color(0xFF38323F)
}

/** Falso en Android 11 o anterior, que no sabe desenfocar: los paneles se vuelven casi opacos. */
val LocalBlur = staticCompositionLocalOf { false }

fun hexColor(text: String, fallback: Color = Future.Purple): Color =
    if (isHexColor(text)) Color(0xFF000000 or text.drop(1).toLong(16)) else fallback

/** [accent] es el color del perfil; con el morado de la marca salen exactamente los colores de [Future]. */
fun futureScheme(accent: Color, dark: Boolean, oled: Boolean = false): ColorScheme {
    val brand = accent == hexColor(UiProfile.BRAND)
    if (!dark) {
        val primary = readable(accent, Color.White, Color.Black)
        val container = lerp(accent, Color.White, 0.84f)
        return lightColorScheme(
            primary = primary, onPrimary = onColor(primary), primaryContainer = readable(lerp(primary, Color.Black, 0.1f), Color.White, Color.Black), onPrimaryContainer = Color.White,
            secondary = primary, onSecondary = onColor(primary), secondaryContainer = container, onSecondaryContainer = Color(0xFF1B1820),
            tertiary = primary, onTertiary = onColor(primary),
            background = Color(0xFFFAF8FD), onBackground = Color(0xFF1B1820), surface = Color(0xFFFAF8FD), onSurface = Color(0xFF1B1820),
            surfaceVariant = Color(0xFFEAE4F1), onSurfaceVariant = Color(0xFF5E5768), surfaceTint = primary,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F1FA), surfaceContainer = Color(0xFFF1ECF7),
            surfaceContainerHigh = Color(0xFFECE6F3), surfaceContainerHighest = Color(0xFFE6DFEE),
            outline = Color(0xFF857D90), outlineVariant = Color(0xFFDDD6E6),
            inverseSurface = Future.Surface, inverseOnSurface = Future.Text, inversePrimary = Future.Purple,
        )
    }
    val ink = if (oled) Color.Black else Future.Ink
    val primary = readable(accent, ink, Color.White)
    val container = if (brand) Future.DeepPurple else readable(lerp(primary, Color.Black, 0.35f), Color.White, Color.Black)
    val surface = if (oled) Color(0xFF17151C) else Future.Surface
    return darkColorScheme(
        primary = primary, onPrimary = if (onColor(primary) == Color.White) Color.White else Color(0xFF16101F),
        primaryContainer = container, onPrimaryContainer = Color.White,
        secondary = primary, onSecondary = onColor(primary), secondaryContainer = lerp(surface, primary, 0.26f), onSecondaryContainer = Future.Text,
        tertiary = primary, onTertiary = onColor(primary), tertiaryContainer = container, onTertiaryContainer = Color.White,
        background = ink, onBackground = Future.Text, surface = ink, onSurface = Future.Text,
        surfaceVariant = lerp(surface, Color.White, 0.05f), onSurfaceVariant = Future.TextMuted, surfaceTint = primary,
        surfaceContainerLowest = ink, surfaceContainerLow = lerp(ink, surface, 0.6f), surfaceContainer = surface,
        surfaceContainerHigh = surface, surfaceContainerHighest = lerp(surface, Color.White, 0.07f),
        outline = Color(0xFF7D748A), outlineVariant = Future.Border, error = Color(0xFFFF8A94), onError = Color(0xFF3B0509),
        inverseSurface = lerp(surface, Color.White, 0.09f), inverseOnSurface = Future.Text, inversePrimary = primary,
    )
}

/** El acento, aclarado lo justo para textos pequeños sobre tarjetas y diálogos. */
val ColorScheme.accentText: Color get() = readable(primary, surfaceContainerHigh, if (background.luminance() < 0.5f) Color.White else Color.Black)

private fun contrast(a: Color, b: Color): Float {
    val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
    return (high + 0.05f) / (low + 0.05f)
}

/** Acerca [color] a [toward] hasta que el texto en ese color se lea sobre [surface] (4.5:1, el mínimo de WCAG AA). */
fun readable(color: Color, surface: Color, toward: Color): Color {
    var c = color
    repeat(20) { if (contrast(c, surface) < 4.5f) c = lerp(c, toward, 0.1f) }
    return c
}

private fun onColor(c: Color) = if (contrast(c, Color.Black) > contrast(c, Color.White)) Color.Black else Color.White

private fun futureTypography(family: FontFamily): Typography {
    fun TextStyle.inter(weight: FontWeight? = null, tight: Boolean = false) =
        copy(fontFamily = family, fontWeight = weight ?: fontWeight, letterSpacing = if (tight) (-0.02).em else 0.em)
    return Typography().run {
        copy(
            displayLarge = displayLarge.inter(FontWeight.SemiBold, true), displayMedium = displayMedium.inter(FontWeight.SemiBold, true), displaySmall = displaySmall.inter(FontWeight.SemiBold, true),
            headlineLarge = headlineLarge.inter(FontWeight.SemiBold, true), headlineMedium = headlineMedium.inter(FontWeight.SemiBold, true), headlineSmall = headlineSmall.inter(FontWeight.SemiBold, true),
            titleLarge = titleLarge.inter(FontWeight.SemiBold, true), titleMedium = titleMedium.inter(FontWeight.SemiBold), titleSmall = titleSmall.inter(FontWeight.SemiBold),
            bodyLarge = bodyLarge.inter(), bodyMedium = bodyMedium.inter(), bodySmall = bodySmall.inter(),
            labelLarge = labelLarge.inter(FontWeight.Medium), labelMedium = labelMedium.inter(FontWeight.Medium), labelSmall = labelSmall.inter(FontWeight.Medium),
        )
    }
}

private val futureShapes = Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(12.dp), RoundedCornerShape(16.dp), RoundedCornerShape(24.dp), RoundedCornerShape(28.dp))

@Composable
fun FutureTheme(scheme: ColorScheme, family: FontFamily, blur: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalBlur provides blur) { MaterialTheme(scheme, shapes = futureShapes, typography = futureTypography(family), content = content) }

/** Panel flotante: translúcido, para que se adivine lo que hay detrás. */
@Composable @ReadOnlyComposable
fun glassTint(): Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (LocalBlur.current) 0.72f else 0.95f)
