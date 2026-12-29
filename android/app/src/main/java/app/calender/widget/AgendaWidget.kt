package app.calender.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.long
import app.calender.domain.on
import app.calender.domain.relativeDay
import app.calender.domain.timeOn
import app.calender.domain.titleOrDefault
import app.calender.repository
import kotlinx.coroutines.flow.first
import java.time.LocalDate

private const val DAYS = 7L

class AgendaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val start = Widgets.today.value
        val initial = context.repository.between(start, start.plusDays(DAYS)).first()
        provideContent {
            val today by Widgets.today.collectAsState()
            val events by remember(today) { context.repository.between(today, today.plusDays(DAYS)) }.collectAsState(initial)
            AgendaContent(today, events, DateFormat.is24HourFormat(context), widgetOpacity(id))
        }
    }
}

class AgendaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Widgets.scheduleDayChange(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        Widgets.forget(context, appWidgetIds)
    }
}

private sealed interface Line {
    data class Day(val day: LocalDate) : Line
    data class Item(val event: Event, val day: LocalDate) : Line
    data object NothingToday : Line
}

/** 여러 날 일정은 처음 보이는 날에 한 번만 넣는다. */
private fun lines(today: LocalDate, events: List<Event>): List<Line> = buildList {
    val now = events.on(today)
    if (now.isEmpty()) add(Line.NothingToday) else now.forEach { add(Line.Item(it, today)) }
    for (n in 1..DAYS) {
        val day = today.plusDays(n)
        val starting = events.on(day).filter { it.date == day }
        if (starting.isNotEmpty()) { add(Line.Day(day)); starting.forEach { add(Line.Item(it, day)) } }
    }
}

@Composable
fun AgendaContent(today: LocalDate, events: List<Event>, is24: Boolean, opacity: Int = 100, scrolls: Boolean = true) {
    val context = LocalContext.current
    val narrow = LocalSize.current.width < 220.dp
    val lines = lines(today, events)
    Column(GlanceModifier.widgetSurface(opacity)) {
        Row(
            GlanceModifier.fillMaxWidth().height(56.dp).padding(start = 18.dp, end = 6.dp).opens(context, today),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${today.dayOfMonth}일", style = text(28.sp, WidgetColor.ink, FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.width(8.dp))
            Text(today.dayOfWeek.long(), GlanceModifier.defaultWeight(), style = text(18.sp, WidgetColor.day(today.dayOfWeek.value % 7, WidgetColor.sub)), maxLines = 1)
            AddButton(today)
        }
        if (lines.none { it is Line.Item }) {
            Box(GlanceModifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, bottom = 12.dp).opens(context, today), contentAlignment = Alignment.TopStart) {
                Text("예정된 일정 없음", style = text(18.sp, WidgetColor.sub))
            }
        } else if (scrolls) {
            LazyColumn(GlanceModifier.fillMaxSize()) { items(lines) { AgendaLine(it, today, is24, narrow, context) } }
        } else {
            // 이미지 검수용. 스크롤 목록은 홈 화면 밖에서 그려지지 않는다.
            Column(GlanceModifier.fillMaxSize()) { lines.take(10).forEach { AgendaLine(it, today, is24, narrow, context) } }
        }
    }
}

@Composable
private fun AgendaLine(line: Line, today: LocalDate, is24: Boolean, narrow: Boolean, context: Context) {
    when (line) {
        is Line.Day -> Text(
            listOfNotNull(relativeDay(line.day, today), "${line.day.dayOfMonth}일 ${line.day.dayOfWeek.long()}").joinToString(" "),
            GlanceModifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 2.dp).opens(context, line.day),
            style = text(16.sp, WidgetColor.sub, FontWeight.Medium), maxLines = 1,
        )
        Line.NothingToday -> Text(
            "오늘은 일정이 없어요",
            GlanceModifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp).opens(context, today),
            style = text(18.sp, WidgetColor.sub), maxLines = 1,
        )
        is Line.Item -> AgendaRow(line, is24, narrow, context)
    }
}

@Composable
private fun AgendaRow(item: Line.Item, is24: Boolean, narrow: Boolean, context: Context) {
    val time = item.event.timeOn(item.day, is24).first
    val base = GlanceModifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp).opens(context, item.day)
    if (narrow) {
        Column(base) {
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(item.event); Text(item.event.titleOrDefault(), style = text(18.sp, WidgetColor.ink, FontWeight.Medium), maxLines = 1) }
            Text(time, style = text(16.sp, WidgetColor.sub), maxLines = 1)
        }
    } else {
        Row(base, verticalAlignment = Alignment.CenterVertically) {
            Text(time, GlanceModifier.width(88.dp), style = text(16.sp, WidgetColor.sub), maxLines = 1)
            Dot(item.event)
            Text(item.event.titleOrDefault(), GlanceModifier.defaultWeight(), style = text(18.sp, WidgetColor.ink, FontWeight.Medium), maxLines = 1)
        }
    }
}

@Composable
private fun Dot(event: Event) {
    Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(8.dp), colorFilter = ColorFilter.tint(eventColor(event.color) { it.dot }))
    Spacer(GlanceModifier.width(8.dp))
}
