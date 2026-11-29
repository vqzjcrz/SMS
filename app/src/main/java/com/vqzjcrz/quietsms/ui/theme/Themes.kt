package com.vqzjcrz.quietsms.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.vqzjcrz.quietsms.R

/** Every color the UI uses. Matches the design previews one for one. */
data class Palette(
    val id: String,
    val name: String,
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val inBubble: Color,
    val text: Color,
    val sub: Color,
    val accent: Color,
    val accentText: Color,
    val onAccent: Color,
    val chip: Color,
    val chipText: Color,
    val warnBg: Color,
    val warnText: Color,
    val off: Color,
)

object Themes {
    val DAYLIGHT = Palette(
        "daylight", "Daylight", false,
        bg = Color(0xFFF6F7FB), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEAEDF5), inBubble = Color(0xFFFFFFFF),
        text = Color(0xFF11131A), sub = Color(0xFF555B6B), accent = Color(0xFF3D5AFE), accentText = Color(0xFF2F45D6),
        onAccent = Color(0xFFFFFFFF), chip = Color(0xFFE3E8FF), chipText = Color(0xFF2234B8),
        warnBg = Color(0xFFFDE7E2), warnText = Color(0xFF9A2A12), off = Color(0xFFC9CEDA),
    )
    val MIDNIGHT = Palette(
        "midnight", "Midnight", true,
        bg = Color(0xFF0D1120), surface = Color(0xFF151B2E), surface2 = Color(0xFF1C2340), inBubble = Color(0xFF1C2340),
        text = Color(0xFFEEF1FA), sub = Color(0xFFA3ACC4), accent = Color(0xFF6E98FF), accentText = Color(0xFF8FB0FF),
        onAccent = Color(0xFF0A0F1F), chip = Color(0xFF1E2B52), chipText = Color(0xFFC3D3FF),
        warnBg = Color(0xFF3A1F22), warnText = Color(0xFFFFB4A8), off = Color(0xFF3A4466),
    )
    val OLED = Palette(
        "oled", "OLED", true,
        bg = Color(0xFF000000), surface = Color(0xFF101010), surface2 = Color(0xFF1C1C1C), inBubble = Color(0xFF1A1A1A),
        text = Color(0xFFF2F2F2), sub = Color(0xFFA3A3A3), accent = Color(0xFF3DDC97), accentText = Color(0xFF5BE6A9),
        onAccent = Color(0xFF00160C), chip = Color(0xFF0D2419), chipText = Color(0xFF86F2C4),
        warnBg = Color(0xFF2E1512), warnText = Color(0xFFFFB4A8), off = Color(0xFF3A3A3A),
    )
    val FOREST = Palette(
        "forest", "Forest", true,
        bg = Color(0xFF0E1611), surface = Color(0xFF15211A), surface2 = Color(0xFF1C2B22), inBubble = Color(0xFF1C2B22),
        text = Color(0xFFE8F1EB), sub = Color(0xFFA2B8AA), accent = Color(0xFF9BD88A), accentText = Color(0xFFA9DF9A),
        onAccent = Color(0xFF0C1A0D), chip = Color(0xFF1F3324), chipText = Color(0xFFC4EDB8),
        warnBg = Color(0xFF38201A), warnText = Color(0xFFFFB8A3), off = Color(0xFF34473B),
    )
    val ROSE = Palette(
        "rose", "Rose", false,
        bg = Color(0xFFFFF6F7), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFF9E4E8), inBubble = Color(0xFFFFFFFF),
        text = Color(0xFF2A1418), sub = Color(0xFF6E4F55), accent = Color(0xFFBE1E5A), accentText = Color(0xFFA3184C),
        onAccent = Color(0xFFFFFFFF), chip = Color(0xFFFBDDE5), chipText = Color(0xFF8E1442),
        warnBg = Color(0xFFFDE7E2), warnText = Color(0xFF9A2A12), off = Color(0xFFE3CBD0),
    )
    val LAVENDER = Palette(
        "lavender", "Lavender", false,
        bg = Color(0xFFF7F5FF), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFECE7FB), inBubble = Color(0xFFFFFFFF),
        text = Color(0xFF1B1630), sub = Color(0xFF5A5474), accent = Color(0xFF6A3BEF), accentText = Color(0xFF5A2DDB),
        onAccent = Color(0xFFFFFFFF), chip = Color(0xFFE6DEFF), chipText = Color(0xFF4A1FC2),
        warnBg = Color(0xFFFDE7E2), warnText = Color(0xFF9A2A12), off = Color(0xFFD3CCEA),
    )

    val all = listOf(DAYLIGHT, MIDNIGHT, OLED, FOREST, ROSE, LAVENDER)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: DAYLIGHT
}

val LocalPalette = staticCompositionLocalOf { Themes.DAYLIGHT }

val Manrope = FontFamily(
    Font(R.font.manrope, FontWeight.Normal),
    Font(R.font.manrope, FontWeight.Medium),
    Font(R.font.manrope, FontWeight.SemiBold),
    Font(R.font.manrope, FontWeight.Bold),
    Font(R.font.manrope, FontWeight.ExtraBold),
)

private fun TextStyle.m() = copy(fontFamily = Manrope)

private val AppTypography: Typography = Typography().let { b ->
    Typography(
        displayLarge = b.displayLarge.m(), displayMedium = b.displayMedium.m(), displaySmall = b.displaySmall.m(),
        headlineLarge = b.headlineLarge.m(), headlineMedium = b.headlineMedium.m(), headlineSmall = b.headlineSmall.m(),
        titleLarge = b.titleLarge.m().copy(fontWeight = FontWeight.ExtraBold),
        titleMedium = b.titleMedium.m().copy(fontWeight = FontWeight.Bold),
        titleSmall = b.titleSmall.m().copy(fontWeight = FontWeight.Bold),
        bodyLarge = b.bodyLarge.m(), bodyMedium = b.bodyMedium.m(), bodySmall = b.bodySmall.m(),
        labelLarge = b.labelLarge.m().copy(fontWeight = FontWeight.Bold),
        labelMedium = b.labelMedium.m().copy(fontWeight = FontWeight.Bold),
        labelSmall = b.labelSmall.m(),
    )
}

private fun Palette.scheme(): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = chip, onPrimaryContainer = chipText,
        secondary = accent, onSecondary = onAccent, secondaryContainer = chip, onSecondaryContainer = chipText,
        tertiary = accent, onTertiary = onAccent, tertiaryContainer = chip, onTertiaryContainer = chipText,
        background = bg, onBackground = text, surface = bg, onSurface = text,
        surfaceVariant = surface2, onSurfaceVariant = sub,
        surfaceContainerLowest = bg, surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = surface, surfaceContainerHighest = surface2,
        outline = sub, outlineVariant = surface2,
        error = warnText, onError = warnBg, errorContainer = warnBg, onErrorContainer = warnText,
        inverseSurface = text, inverseOnSurface = bg, inversePrimary = accentText,
    )
}

@Composable
fun QuietTheme(themeId: String, followSystem: Boolean, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val p = if (followSystem) (if (systemDark) Themes.MIDNIGHT else Themes.DAYLIGHT) else Themes.byId(themeId)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val c = WindowCompat.getInsetsController(window, view)
            c.isAppearanceLightStatusBars = !p.dark
            c.isAppearanceLightNavigationBars = !p.dark
        }
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(
            colorScheme = p.scheme(),
            typography = AppTypography,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp),
            ),
            content = content,
        )
    }
}
