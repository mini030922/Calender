package app.calender.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.calender.MainActivity
import app.calender.R
import app.calender.ui.DarkPalette
import app.calender.ui.LightPalette
import app.calender.ui.Palette
import java.time.LocalDate

private fun both(pick: (Palette) -> Color): ColorProvider = ColorProvider(day = pick(LightPalette), night = pick(DarkPalette))

/** 앱과 같은 색을 밝은 테마와 어두운 테마에 맞춰 쓴다. */
object WidgetColor {
    val ink = both { it.ink }
    val sub = both { it.sub }
    val accent = both { it.accent }
    val onAccent = both { it.onAccent }
    val onAccentSoft = both { it.onAccentSoft }
    val sunday = both { it.sunday }
    val saturday = both { it.saturday }
    val faint = both { it.sub.copy(alpha = .55f) }

    fun day(col: Int, weekday: ColorProvider = ink) = when (col) { 0 -> sunday; 6 -> saturday; else -> weekday }
}

fun text(size: TextUnit, color: ColorProvider, weight: FontWeight = FontWeight.Normal) =
    TextStyle(color = color, fontSize = size, fontWeight = weight)

fun GlanceModifier.widgetSurface() = fillMaxSize().appWidgetBackground().background(ImageProvider(R.drawable.widget_bg))

fun GlanceModifier.opens(context: Context, day: LocalDate) = clickable(actionStartActivity(MainActivity.intent(context, day)))

@Composable
fun AddButton(day: LocalDate) {
    Box(
        GlanceModifier.size(48.dp).clickable(actionStartActivity(MainActivity.intent(LocalContext.current, day, add = true))),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(R.drawable.ic_add), "일정 추가", GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(WidgetColor.accent))
    }
}
