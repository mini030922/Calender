package app.calender.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.WEEKDAYS
import app.calender.domain.on
import app.calender.domain.short
import app.calender.domain.titleOrDefault
import app.calender.domain.weeksOf
import app.calender.repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

class MonthWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private fun load(context: Context, today: LocalDate): Flow<List<Event>> {
        val weeks = weeksOf(YearMonth.from(today))
        return context.repository.between(weeks.first(), weeks.last().plusDays(6))
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = load(context, Widgets.today.value).first()
        provideContent {
            val today by Widgets.today.collectAsState()
            val events by remember(today) { load(context, today) }.collectAsState(initial)
            MonthContent(today, events)
        }
    }
}

class MonthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Widgets.scheduleDayChange(context)
    }
}

private val Header = 52.dp
private val Weekdays = 20.dp
private val Bottom = 10.dp

@Composable
fun MonthContent(today: LocalDate, events: List<Event>) {
    val context = LocalContext.current
    val month = YearMonth.from(today)
    val weeks = weeksOf(month)
    val size = LocalSize.current
    val rowHeight = (size.height - Header - Weekdays - Bottom) / weeks.size
    val titles = if (size.width >= 280.dp) ((rowHeight - 24.dp) / 14.dp).toInt().coerceIn(0, 3) else 0
    Column(GlanceModifier.widgetSurface()) {
        Row(
            GlanceModifier.fillMaxWidth().height(Header).padding(start = 18.dp, end = 6.dp).opens(context, today),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${month.monthValue}월", GlanceModifier.defaultWeight(), style = text(24.sp, WidgetColor.ink, FontWeight.Bold), maxLines = 1)
            AddButton(today)
        }
        Row(GlanceModifier.fillMaxWidth().height(Weekdays).padding(horizontal = 8.dp)) {
            WEEKDAYS.forEachIndexed { i, name ->
                Text(name, GlanceModifier.defaultWeight(), style = text(11.sp, WidgetColor.day(i, WidgetColor.sub)).copy(textAlign = TextAlign.Center))
            }
        }
        Column(GlanceModifier.fillMaxWidth().defaultWeight().padding(start = 8.dp, end = 8.dp, bottom = Bottom)) {
            weeks.forEach { start ->
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    repeat(7) { col ->
                        val day = start.plusDays(col.toLong())
                        Day(day, col, today, YearMonth.from(day) == month, events.on(day), titles, context, GlanceModifier.defaultWeight().fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun Day(
    day: LocalDate, col: Int, today: LocalDate, inMonth: Boolean, events: List<Event>, titles: Int,
    context: Context, modifier: GlanceModifier,
) {
    val label = "${day.short()}${if (day == today) ", 오늘" else ""}${if (events.isEmpty()) "" else ", 일정 ${events.size}개"}"
    Column(modifier.opens(context, day).semantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
        val number = GlanceModifier.size(22.dp)
        Box(if (day == today) number.background(ImageProvider(R.drawable.widget_today)) else number, contentAlignment = Alignment.Center) {
            Text(
                day.dayOfMonth.toString(),
                style = text(
                    12.sp,
                    when { day == today -> WidgetColor.onAccent; !inMonth -> WidgetColor.faint; else -> WidgetColor.day(col) },
                    FontWeight.Medium,
                ),
            )
        }
        when {
            events.isEmpty() -> {}
            titles == 0 -> { Spacer(GlanceModifier.height(1.dp)); Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(4.dp)) }
            else -> {
                val shown = if (events.size > titles) titles - 1 else events.size
                events.take(shown).forEach { Title(it.titleOrDefault(), it.allDay || it.isMultiDay, inMonth) }
                if (events.size > shown) Text("+${events.size - shown}", GlanceModifier.height(14.dp), style = text(9.sp, WidgetColor.sub, FontWeight.Medium))
            }
        }
    }
}

@Composable
private fun Title(title: String, filled: Boolean, inMonth: Boolean) {
    Box(GlanceModifier.fillMaxWidth().height(14.dp).padding(horizontal = 1.dp, vertical = 1.dp)) {
        val box = GlanceModifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 2.dp)
        Box(if (filled) box.background(ImageProvider(R.drawable.widget_bar)) else box, contentAlignment = Alignment.CenterStart) {
            Text(title, style = text(9.sp, if (!inMonth) WidgetColor.faint else if (filled) WidgetColor.onAccentSoft else WidgetColor.ink), maxLines = 1)
        }
    }
}
