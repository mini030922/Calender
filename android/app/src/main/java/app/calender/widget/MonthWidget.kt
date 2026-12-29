package app.calender.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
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
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.Segment
import app.calender.domain.WEEKDAYS
import app.calender.domain.hiddenOn
import app.calender.domain.layoutWeek
import app.calender.domain.on
import app.calender.domain.short
import app.calender.domain.shownLanes
import app.calender.domain.titleOrDefault
import app.calender.domain.weeksOf
import app.calender.repository
import app.calender.ui.EventColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

fun monthEvents(context: Context, today: LocalDate): Flow<List<Event>> {
    val weeks = weeksOf(YearMonth.from(today))
    return context.repository.between(weeks.first(), weeks.last().plusDays(6))
}

class MonthWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = monthEvents(context, Widgets.today.value).first()
        provideContent {
            val today by Widgets.today.collectAsState()
            val events by remember(today) { monthEvents(context, today) }.collectAsState(initial)
            MonthContent(today, events, widgetOpacity(id))
        }
    }
}

class MonthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Widgets.scheduleDayChange(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        Widgets.forget(context, appWidgetIds)
    }
}

private val Header = 52.dp
private val Weekdays = 20.dp
private val Bottom = 10.dp
private val Side = 8.dp
private val LaneHeight = 14.dp

@Composable
fun MonthContent(today: LocalDate, events: List<Event>, opacity: Int = 100) = Box(GlanceModifier.widgetSurface(opacity)) { MonthBody(today, events) }

@Composable
fun MonthBody(today: LocalDate, events: List<Event>) {
    val context = LocalContext.current
    val month = YearMonth.from(today)
    val weeks = weeksOf(month)
    val size = LocalSize.current
    val rowHeight = (size.height - Header - Weekdays - Bottom) / weeks.size
    val maxLanes = if (size.width >= 280.dp) ((rowHeight - 23.dp) / LaneHeight).toInt().coerceIn(0, 3) else 0
    Column(GlanceModifier.fillMaxSize()) {
        Row(
            GlanceModifier.fillMaxWidth().height(Header).padding(start = 18.dp, end = 6.dp).opens(context, today),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${month.monthValue}월", GlanceModifier.defaultWeight(), style = text(24.sp, WidgetColor.ink, FontWeight.Bold), maxLines = 1)
            AddButton(today)
        }
        Row(GlanceModifier.fillMaxWidth().height(Weekdays).padding(horizontal = Side)) {
            WEEKDAYS.forEachIndexed { i, name ->
                Text(name, GlanceModifier.defaultWeight(), style = text(11.sp, WidgetColor.day(i, WidgetColor.sub)).copy(textAlign = TextAlign.Center))
            }
        }
        val cell = (size.width - Side * 2) / 7
        Column(GlanceModifier.fillMaxWidth().defaultWeight().padding(start = Side, end = Side, bottom = Bottom)) {
            weeks.forEach { start ->
                val segments = layoutWeek(start, events)
                Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    Row(GlanceModifier.fillMaxWidth().fillMaxHeight()) {
                        repeat(7) { col ->
                            val day = start.plusDays(col.toLong())
                            Day(day, col, today, YearMonth.from(day) == month, events.on(day).size, dot = maxLanes == 0, context, GlanceModifier.defaultWeight().fillMaxHeight())
                        }
                    }
                    if (maxLanes > 0) Titles(segments, maxLanes, start, month, cell)
                }
            }
        }
    }
}

@Composable
private fun Day(
    day: LocalDate, col: Int, today: LocalDate, inMonth: Boolean, count: Int, dot: Boolean,
    context: Context, modifier: GlanceModifier,
) {
    val label = "${day.short()}${if (day == today) ", 오늘" else ""}${if (count == 0) "" else ", 일정 ${count}개"}"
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
        if (dot && count > 0) {
            Spacer(GlanceModifier.height(1.dp))
            Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(4.dp))
        }
    }
}

/** 날짜 위에 겹쳐 그리는 일정 줄. 누르면 아래 날짜 칸이 받는다. */
@Composable
private fun Titles(segments: List<Segment>, maxLanes: Int, weekStart: LocalDate, month: YearMonth, cell: Dp) {
    val shown = shownLanes(segments, maxLanes)
    Column(GlanceModifier.fillMaxWidth().padding(top = 23.dp)) {
        repeat(shown) { lane ->
            Row(GlanceModifier.fillMaxWidth().height(LaneHeight)) {
                var next = 0
                segments.filter { it.lane == lane }.sortedBy { it.startCol }.forEach { s ->
                    if (s.startCol > next) Spacer(GlanceModifier.width(cell * (s.startCol - next)))
                    val inMonth = (s.startCol..s.endCol).any { YearMonth.from(weekStart.plusDays(it.toLong())) == month }
                    Title(s.event, inMonth, GlanceModifier.width(cell * (s.endCol - s.startCol + 1)))
                    next = s.endCol + 1
                }
            }
        }
        if (shown < maxLanes) Row(GlanceModifier.fillMaxWidth().height(LaneHeight)) {
            repeat(7) { col ->
                val hidden = hiddenOn(segments, col, shown)
                Text(
                    if (hidden > 0) "+$hidden" else "", GlanceModifier.width(cell),
                    style = text(9.sp, WidgetColor.sub, FontWeight.Medium).copy(textAlign = TextAlign.Center),
                )
            }
        }
    }
}

@Composable
private fun Title(event: Event, inMonth: Boolean, modifier: GlanceModifier) {
    val filled = event.allDay || event.isMultiDay
    Box(modifier.fillMaxHeight().padding(horizontal = 1.dp, vertical = 1.dp)) {
        val box = GlanceModifier.fillMaxWidth().fillMaxHeight().padding(horizontal = if (filled) 4.dp else 1.dp)
        Box(
            if (filled) box.background(eventColor(event.color) { it.soft }).cornerRadius(3.dp) else box,
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            if (!filled) {
                Box(GlanceModifier.width(2.dp).height(9.dp).background(eventColor(event.color) { it.dot }).cornerRadius(1.dp)) {}
                Spacer(GlanceModifier.width(2.dp))
            }
            Text(event.titleOrDefault(), style = text(9.sp, if (!inMonth) WidgetColor.faint else if (filled || EventColor.of(event.color) != EventColor.DEFAULT) eventColor(event.color) { it.text } else WidgetColor.ink), maxLines = 1)
            }
        }
    }
}
