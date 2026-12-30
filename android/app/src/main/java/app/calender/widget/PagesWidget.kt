package app.calender.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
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
import androidx.glance.text.TextDecoration
import app.calender.MainActivity
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.Todo
import app.calender.domain.endsOn
import app.calender.domain.forToday
import app.calender.domain.label
import app.calender.domain.long
import app.calender.domain.on
import app.calender.domain.overdue
import app.calender.domain.timeOn
import app.calender.domain.titleOrDefault
import app.calender.syncCenter
import app.calender.todos
import app.calender.ui.Shade
import androidx.compose.ui.graphics.Color
import app.calender.ui.EventColor
import app.calender.ui.labelColor
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/** 1쪽은 오늘의 일정과 리마인더, 2쪽은 월간 달력. 홈 화면 위젯은 옆으로 넘길 수 없어서 아래 탭을 눌러 바꾼다. */
class PagesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val firstEvents = monthEvents(context, Widgets.today.value).first()
        val firstTodos = context.todos.all().first()
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val today by Widgets.today.collectAsState()
            val version by Widgets.settings.collectAsState()
            val events by remember(today) { monthEvents(context, today) }.collectAsState(firstEvents)
            val todos by remember { context.todos.all() }.collectAsState(firstTodos)
            val note by Widgets.syncNote.collectAsState()
            PagesContent(remember(version) { Widgets.page(context, widgetId) }, today, todos, events, DateFormat.is24HourFormat(context), widgetOpacity(id), note = note)
        }
    }
}

/** 예전 월간 달력 위젯 자리에서도 같은 위젯이 나온다. */
class MonthWidgetReceiver : PagesWidgetReceiver()

open class PagesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PagesWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Widgets.scheduleDayChange(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        Widgets.forget(context, appWidgetIds)
    }
}

private val PageKey = ActionParameters.Key<Int>("page")
private val TodoKey = ActionParameters.Key<String>("todo")

class ShowPage : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Widgets.setPage(context, GlanceAppWidgetManager(context).getAppWidgetId(glanceId), parameters[PageKey] ?: 0)
        PagesWidget().update(context, glanceId)
    }
}

class ToggleTodo : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        parameters[TodoKey]?.let { context.todos.toggle(it) }
    }
}

/** 앱을 열지 않고 바로 맞춘다. 오래 걸리면 뒤에서 이어서 한다. */
class SyncNow : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (Widgets.syncNote.value != null) return
        val center = context.syncCenter
        try {
            if (!center.state.value.connected) Widgets.syncNote.value = "앱에서 연결 필요" else {
                Widgets.syncNote.value = "맞추는 중"
                PagesWidget().update(context, glanceId)
                val ok = withTimeoutOrNull(6_000) { center.run() }
                if (ok == null) center.soon(0)
                Widgets.syncNote.value = when (ok) { true -> "맞췄어요"; false -> "맞추지 못했어요"; null -> "계속 맞추는 중" }
            }
            PagesWidget().update(context, glanceId)
            delay(2_500)
        } finally {
            Widgets.syncNote.value = null
            withContext(NonCancellable) { PagesWidget().update(context, glanceId) }
        }
    }
}

@Composable
fun SyncButton(note: String?) {
    if (note != null) Text(note, style = text(14.sp, WidgetColor.headSub), maxLines = 1)
    Box(GlanceModifier.size(48.dp).clickable(actionRunCallback<SyncNow>()), contentAlignment = Alignment.Center) {
        Image(ImageProvider(R.drawable.ic_sync), "동기화", GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(WidgetColor.onHead))
    }
}

private val TabsHeight = 44.dp

@Composable
fun PagesContent(page: Int, today: LocalDate, todos: List<Todo>, events: List<Event>, is24: Boolean, opacity: Int = 100, scrolls: Boolean = true, note: String? = null) {
    val size = LocalSize.current
    Column(GlanceModifier.widgetSurface(opacity)) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
            if (page == 0) TodayPage(today, events.on(today), todos.forToday(today), is24, scrolls, note)
            else CompositionLocalProvider(LocalSize provides DpSize(size.width, size.height - TabsHeight)) { MonthBody(today, events, note) }
        }
        Row(GlanceModifier.fillMaxWidth().height(TabsHeight).padding(horizontal = 12.dp)) {
            PageTab("오늘", 0, page)
            PageTab("달력", 1, page)
        }
    }
}

@Composable
private fun RowScope.PageTab(name: String, index: Int, page: Int) {
    val on = index == page
    Column(
        GlanceModifier.defaultWeight().fillMaxHeight().clickable(actionRunCallback<ShowPage>(actionParametersOf(PageKey to index)))
            .semantics { contentDescription = if (on) "$name, 보고 있음" else name },
        horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = text(16.sp, if (on) WidgetColor.accent else WidgetColor.sub, if (on) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
        Spacer(GlanceModifier.height(3.dp))
        Box(if (on) GlanceModifier.width(20.dp).height(3.dp).background(WidgetColor.accent).cornerRadius(2.dp) else GlanceModifier.width(20.dp).height(3.dp)) {}
    }
}

private sealed interface TodayLine {
    data class Section(val name: String, val events: Boolean) : TodayLine
    data class Nothing(val text: String) : TodayLine
    data class Item(val event: Event) : TodayLine
    data class Task(val todo: Todo) : TodayLine
}

@Composable
private fun TodayPage(today: LocalDate, events: List<Event>, todos: List<Todo>, is24: Boolean, scrolls: Boolean, note: String?) {
    val context = LocalContext.current
    val lines = buildList {
        add(TodayLine.Section("일정", events = true))
        if (events.isEmpty()) add(TodayLine.Nothing("오늘 일정이 없어요")) else events.forEach { add(TodayLine.Item(it)) }
        add(TodayLine.Section("리마인더", events = false))
        if (todos.isEmpty()) add(TodayLine.Nothing("할 일이 없어요")) else todos.forEach { add(TodayLine.Task(it)) }
    }
    Column(GlanceModifier.fillMaxSize()) {
        Row(
            GlanceModifier.fillMaxWidth().height(56.dp).widgetHead().padding(start = 18.dp, end = 6.dp).opens(context, today),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${today.dayOfMonth}일", style = text(30.sp, WidgetColor.onHead, FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.width(8.dp))
            Text(today.dayOfWeek.long(), GlanceModifier.defaultWeight(), style = text(18.sp, WidgetColor.headSub), maxLines = 1)
            SyncButton(note)
        }
        if (scrolls) LazyColumn(GlanceModifier.fillMaxSize()) { items(lines) { TodayRow(it, today, is24) } }
        else Column(GlanceModifier.fillMaxSize()) { lines.take(10).forEach { TodayRow(it, today, is24) } }
    }
}

@Composable
private fun TodayRow(line: TodayLine, today: LocalDate, is24: Boolean) {
    val context = LocalContext.current
    when (line) {
        is TodayLine.Section -> Row(GlanceModifier.fillMaxWidth().height(40.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(line.name, GlanceModifier.defaultWeight(), style = text(16.sp, WidgetColor.sub, FontWeight.Medium), maxLines = 1)
            if (line.events) AddButton(MainActivity.intent(context, today, add = true), "일정 추가")
            else AddButton(MainActivity.todoIntent(context, add = true), "리마인더 추가")
        }
        is TodayLine.Nothing -> Text(line.text, GlanceModifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), style = text(17.sp, WidgetColor.sub), maxLines = 1)
        is TodayLine.Item -> EventLine(line.event, today, is24)
        is TodayLine.Task -> TodoLine(line.todo, today, actionStartActivity(MainActivity.todoIntent(context)))
    }
}

/** 시작 시각을 크게, 끝나는 시각을 그 아래 작게 쓴다. */
@Composable
private fun EventLine(event: Event, today: LocalDate, is24: Boolean) {
    val (start, end) = event.timeOn(today, is24)
    val context = LocalContext.current
    val ink = eventColor(event.color) { it.text }
    Box(GlanceModifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
        Row(
            GlanceModifier.fillMaxWidth().height(50.dp).background(eventColor(event.color) { it.soft }).cornerRadius(12.dp).padding(horizontal = 12.dp).opens(context, today),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.width(86.dp)) {
                Text(start, style = text(16.sp, ink, FontWeight.Medium), maxLines = 1)
                if (end != null) Text(end, style = text(13.sp, ink), maxLines = 1)
            }
            Spacer(GlanceModifier.width(8.dp))
            Text(event.titleOrDefault(), GlanceModifier.defaultWeight(), style = text(18.sp, ink, FontWeight.Bold), maxLines = 1)
        }
    }
}

@Composable
private fun TodoLine(todo: Todo, today: LocalDate, open: Action) {
    val title = todo.title.ifBlank { "제목 없음" }
    Row(GlanceModifier.fillMaxWidth().height(44.dp).padding(start = 6.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.width(44.dp).fillMaxHeight().clickable(actionRunCallback<ToggleTodo>(actionParametersOf(TodoKey to todo.id)))
                .semantics { contentDescription = if (todo.done) "$title 완료 취소" else "$title 완료" },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(if (todo.done) R.drawable.ic_check_circle else R.drawable.ic_circle), null, GlanceModifier.size(24.dp),
                colorFilter = ColorFilter.tint(if (todo.done) WidgetColor.faint else WidgetColor.sub),
            )
        }
        Row(GlanceModifier.defaultWeight().fillMaxHeight().clickable(open), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, GlanceModifier.defaultWeight(),
                style = text(19.sp, if (todo.done) WidgetColor.faint else WidgetColor.ink, FontWeight.Medium)
                    .copy(textDecoration = if (todo.done) TextDecoration.LineThrough else TextDecoration.None),
                maxLines = 1,
            )
            Spacer(GlanceModifier.width(8.dp))
            val alert = todo.endsOn(today) || todo.overdue(today)
            fun tag(pick: (Shade) -> Color) = if (alert) dueColor(pick) else eventColor(todo.labelColor.key, pick)
            Box(GlanceModifier.background(tag { if (todo.done) it.soft.copy(alpha = .35f) else it.soft }).cornerRadius(6.dp).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text(
                    todo.label(today),
                    style = text(14.sp, if (todo.done) WidgetColor.sub else tag { it.text }, FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }
}
