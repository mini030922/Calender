package app.calender.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import app.calender.R

/** DESIGN.md의 색. 빨강과 파랑은 일요일과 토요일에만 쓴다(빨강은 삭제와 오류에도). */
@Immutable
data class Palette(
    val bg: Color, val surface: Color, val ink: Color, val sub: Color, val line: Color,
    val accent: Color, val onAccent: Color, val accentSoft: Color, val onAccentSoft: Color,
    val sunday: Color, val saturday: Color,
)

val LightPalette = Palette(
    bg = Color(0xFFFFFFFF), surface = Color(0xFFF3F5F4), ink = Color(0xFF1A1C1E), sub = Color(0xFF5F656D), line = Color(0xFFE6E9EB),
    accent = Color(0xFF1E6B52), onAccent = Color(0xFFFFFFFF), accentSoft = Color(0xFFDCEEE6), onAccentSoft = Color(0xFF154D3B),
    sunday = Color(0xFFC8372D), saturday = Color(0xFF2C62B4),
)
val DarkPalette = Palette(
    bg = Color(0xFF121416), surface = Color(0xFF1D2023), ink = Color(0xFFECEEF0), sub = Color(0xFF9BA2AA), line = Color(0xFF2A2E32),
    accent = Color(0xFF7FCBAE), onAccent = Color(0xFF0B3225), accentSoft = Color(0xFF1F3F33), onAccentSoft = Color(0xFFBFE6D6),
    sunday = Color(0xFFF08A80), saturday = Color(0xFF8DB4F0),
)

private val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Pretendard, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** 글자 역할. 화면에서는 이 이름만 쓴다. */
object Type {
    val month = style(32, 40, FontWeight.SemiBold)
    val title = style(24, 32, FontWeight.SemiBold)
    val heading = style(18, 26, FontWeight.SemiBold)
    val body = style(16, 24)
    val bodyStrong = style(16, 24, FontWeight.Medium)
    val label = style(14, 20)
    val labelStrong = style(14, 20, FontWeight.Medium)
    val day = style(13, 18, FontWeight.Medium)
    val chip = style(10, 14, FontWeight.Medium)
}

val LocalPalette = staticCompositionLocalOf { LightPalette }
val palette: Palette @Composable get() = LocalPalette.current

@Composable
fun CalenderTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentSoft, onPrimaryContainer = p.onAccentSoft,
        secondary = p.accent, onSecondary = p.onAccent, secondaryContainer = p.accentSoft, onSecondaryContainer = p.onAccentSoft,
        tertiary = p.accent, onTertiary = p.onAccent, tertiaryContainer = p.accentSoft, onTertiaryContainer = p.onAccentSoft,
        background = p.bg, onBackground = p.ink, surface = p.bg, onSurface = p.ink,
        surfaceVariant = p.surface, onSurfaceVariant = p.sub, surfaceTint = p.bg,
        surfaceContainerLowest = p.bg, surfaceContainerLow = p.bg, surfaceContainer = p.surface,
        surfaceContainerHigh = p.bg, surfaceContainerHighest = p.surface,
        outline = p.sub, outlineVariant = p.line, error = p.sunday, onError = p.bg,
        inverseSurface = p.ink, inverseOnSurface = p.bg, inversePrimary = p.accentSoft,
    )
    val d = Typography()
    val type = Typography(
        displayLarge = d.displayLarge.copy(fontFamily = Pretendard), displayMedium = d.displayMedium.copy(fontFamily = Pretendard),
        displaySmall = d.displaySmall.copy(fontFamily = Pretendard), headlineLarge = Type.month, headlineMedium = Type.title,
        headlineSmall = Type.title, titleLarge = Type.title, titleMedium = Type.heading, titleSmall = Type.labelStrong,
        bodyLarge = Type.body, bodyMedium = Type.label, bodySmall = Type.label,
        labelLarge = Type.labelStrong, labelMedium = Type.labelStrong, labelSmall = Type.day,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
