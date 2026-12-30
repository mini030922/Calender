package app.calender.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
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
import app.calender.ui.DueDark
import app.calender.ui.DueLight
import app.calender.ui.EventColor
import app.calender.ui.MonthColor
import app.calender.ui.Palette
import app.calender.ui.Shade
import app.calender.ui.darkPalette
import app.calender.ui.lightPalette
import java.time.LocalDate

private fun both(pick: (Palette) -> Color): ColorProvider =
    Widgets.today.value.monthValue.let { m -> ColorProvider(day = pick(lightPalette(m)), night = pick(darkPalette(m))) }

/** 앱과 같은 색을 밝은 테마와 어두운 테마에 맞춰 쓴다. 강조색은 달마다 바뀌므로 그릴 때마다 계산한다. */
object WidgetColor {
    val ink get() = both { it.ink }
    val sub get() = both { it.sub }
    val accent get() = both { it.accent }
    val onAccent get() = both { it.onAccent }
    val onAccentSoft get() = both { it.onAccentSoft }
    val sunday get() = both { it.sunday }
    val saturday get() = both { it.saturday }
    val faint get() = both { it.sub.copy(alpha = .55f) }

    val onHead = ColorProvider(day = Color.White, night = Color.White)
    val head get() = Widgets.today.value.monthValue.let { m -> ColorProvider(day = MonthColor.head(m, false), night = MonthColor.head(m, true)) }
    val headSub get() = Widgets.today.value.monthValue.let { m -> ColorProvider(day = MonthColor.headSub(m, false), night = MonthColor.headSub(m, true)) }

    fun day(col: Int, weekday: ColorProvider = ink) = when (col) { 0 -> sunday; 6 -> saturday; else -> weekday }
}

fun text(size: TextUnit, color: ColorProvider, weight: FontWeight = FontWeight.Normal) =
    TextStyle(color = color, fontSize = size, fontWeight = weight)

/** 불투명도는 바탕에만 적용한다. 안드로이드 12보다 낮으면 반투명일 때 모서리가 각진다. */
fun GlanceModifier.widgetSurface(opacity: Int): GlanceModifier {
    val base = fillMaxSize().appWidgetBackground()
    if (opacity >= 100) return base.background(ImageProvider(R.drawable.widget_bg))
    val color get() = both { it.bg.copy(alpha = opacity / 100f) }
    return base.background(color).cornerRadius(R.dimen.widget_radius)
}

/** 끝나는 날이거나 지난 할 일. */
fun dueColor(pick: (Shade) -> Color): ColorProvider = ColorProvider(day = pick(DueLight), night = pick(DueDark))

fun eventColor(key: String?, pick: (Shade) -> Color): ColorProvider =
    EventColor.of(key).let { ColorProvider(day = pick(it.light), night = pick(it.dark)) }

@Composable
fun widgetOpacity(id: GlanceId): Int {
    val context = LocalContext.current
    val version by Widgets.settings.collectAsState()
    return remember(version) { Widgets.opacity(context, GlanceAppWidgetManager(context).getAppWidgetId(id)) }
}

fun GlanceModifier.opens(context: Context, day: LocalDate) = clickable(actionStartActivity(MainActivity.intent(context, day)))

@Composable
fun AddButton(day: LocalDate) = AddButton(MainActivity.intent(LocalContext.current, day, add = true), "일정 추가", WidgetColor.onHead)

@Composable
fun AddButton(intent: Intent, label: String, tint: ColorProvider = WidgetColor.accent) {
    Box(
        GlanceModifier.size(48.dp).clickable(actionStartActivity(intent)),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(R.drawable.ic_add), label, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(tint))
    }
}

/** 달의 색으로 채운 위젯 머리. */
fun GlanceModifier.widgetHead(): GlanceModifier = background(WidgetColor.head)
