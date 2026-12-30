package app.calender.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import app.calender.R
import java.time.LocalDate

/** DESIGN.md의 색. 빨강과 파랑은 일요일과 토요일에만 쓴다(빨강은 삭제와 오류, 끝나는 할 일에도). */
@Immutable
data class Palette(
    val dark: Boolean, val bg: Color, val surface: Color, val ink: Color, val sub: Color, val line: Color,
    val accent: Color, val onAccent: Color, val accentSoft: Color, val onAccentSoft: Color,
    val sunday: Color, val saturday: Color,
)

/** 달마다 다른 머리 색. 흰 글자를 얹으며, 강조색도 이번 달의 색에서 만든다. */
object MonthColor {
    private val all = longArrayOf(
        0xFF2B67AE, 0xFF5A57B8, 0xFF4F7A1C, 0xFF8156AE, 0xFF2B7549, 0xFF0B7079,
        0xFF0A689B, 0xFF2857B0, 0xFF76680F, 0xFFA35A10, 0xFF6A5B47, 0xFF17614A,
    )

    fun of(month: Int) = Color(all[month - 1])
    fun head(month: Int, dark: Boolean) = if (dark) lerp(of(month), Color.Black, .23f) else of(month)
    /** 머리 위의 보조 글자. */
    fun headSub(month: Int, dark: Boolean) = lerp(head(month, dark), Color.White, if (dark) .8f else .9f)
}

fun lightPalette(month: Int) = MonthColor.of(month).let { c ->
    Palette(
        dark = false, bg = Color.White, surface = Color(0xFFF2F6F4), ink = Color(0xFF18221F), sub = Color(0xFF566661), line = Color(0xFFE3EAE7),
        accent = c, onAccent = Color.White, accentSoft = lerp(c, Color.White, .85f), onAccentSoft = lerp(c, Color.Black, .25f),
        sunday = Color(0xFFC5362B), saturday = Color(0xFF2E66CC),
    )
}

fun darkPalette(month: Int) = MonthColor.of(month).let { c ->
    Palette(
        dark = true, bg = Color(0xFF131917), surface = Color(0xFF1E2624), ink = Color(0xFFEDF3F0), sub = Color(0xFF9FAFA9), line = Color(0xFF2B3532),
        accent = lerp(c, Color.White, .55f), onAccent = lerp(c, Color.Black, .65f), accentSoft = lerp(c, Color.Black, .5f), onAccentSoft = lerp(c, Color.White, .8f),
        sunday = Color(0xFFFF9A8F), saturday = Color(0xFF94B8FF),
    )
}

private val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
)

/** 달과 날짜의 큰 숫자, 날짜 제목에만 쓴다. */
private val DoHyeon = FontFamily(Font(R.font.dohyeon))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Pretendard, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** 글자 역할. 화면에서는 이 이름만 쓴다. */
object Type {
    /** 색 머리의 큰 숫자. 크기는 머리 높이에 맞춰 정한다. */
    val number = style(72, 76).copy(fontFamily = DoHyeon)
    val numberUnit = style(24, 30).copy(fontFamily = DoHyeon)
    val dayTitle = style(22, 30).copy(fontFamily = DoHyeon)
    val title = style(24, 32, FontWeight.SemiBold)
    val heading = style(18, 26, FontWeight.SemiBold)
    val body = style(16, 24)
    val bodyStrong = style(16, 24, FontWeight.Medium)
    val label = style(14, 20)
    val labelStrong = style(14, 20, FontWeight.Medium)
    val day = style(13, 18, FontWeight.Medium)
    val chip = style(10, 14, FontWeight.Medium)
}

val LocalPalette = staticCompositionLocalOf { lightPalette(LocalDate.now().monthValue) }
val palette: Palette @Composable get() = LocalPalette.current

@Composable
fun CalenderTheme(dark: Boolean = isSystemInDarkTheme(), month: Int = LocalDate.now().monthValue, content: @Composable () -> Unit) {
    val p = remember(dark, month) { if (dark) darkPalette(month) else lightPalette(month) }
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
        displaySmall = d.displaySmall.copy(fontFamily = Pretendard), headlineLarge = Type.title, headlineMedium = Type.title,
        headlineSmall = Type.title, titleLarge = Type.title, titleMedium = Type.heading, titleSmall = Type.labelStrong,
        bodyLarge = Type.body, bodyMedium = Type.label, bodySmall = Type.label,
        labelLarge = Type.labelStrong, labelMedium = Type.labelStrong, labelSmall = Type.day,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
