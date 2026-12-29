package app.calender.widget

import android.content.Context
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
import app.calender.domain.forToday
import app.calender.domain.label
import app.calender.domain.long
import app.calender.domain.overdue
import app.calender.todos
import app.calender.ui.labelColor
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** 1쪽 리마인더, 2쪽 캘린더. 홈 화면 위젯은 옆으로 넘길 수 없어서 아래 탭을 눌러 바꾼다. */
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
            PagesContent(remember(version) { Widgets.page(context, widgetId) }, today, todos, events, widgetOpacity(id))
        }
    }
}

class PagesWidgetReceiver : GlanceAppWidgetReceiver() {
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

private val TabsHeight = 44.dp

@Composable
fun PagesContent(page: Int, today: LocalDate, todos: List<Todo>, events: List<Event>, opacity: Int = 100, scrolls: Boolean = true) {
    val size = LocalSize.current
    Column(GlanceModifier.widgetSurface(opacity)) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
            if (page == 0) TodoPage(today, todos.forToday(today), scrolls)
            else CompositionLocalProvider(LocalSize provides DpSize(size.width, size.height - TabsHeight)) { MonthBody(today, events) }
        }
        Row(GlanceModifier.fillMaxWidth().height(TabsHeight).padding(horizontal = 12.dp)) {
            PageTab("리마인더", 0, page)
            PageTab("캘린더", 1, page)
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
        Text(name, style = text(13.sp, if (on) WidgetColor.accent else WidgetColor.sub, if (on) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
        Spacer(GlanceModifier.height(3.dp))
        Box(if (on) GlanceModifier.width(20.dp).height(3.dp).background(WidgetColor.accent).cornerRadius(2.dp) else GlanceModifier.width(20.dp).height(3.dp)) {}
    }
}

@Composable
private fun TodoPage(today: LocalDate, todos: List<Todo>, scrolls: Boolean) {
    val context = LocalContext.current
    val open = actionStartActivity(MainActivity.todoIntent(context))
    Column(GlanceModifier.fillMaxSize()) {
        Row(
            GlanceModifier.fillMaxWidth().height(56.dp).padding(start = 18.dp, end = 6.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${today.dayOfMonth}일", style = text(24.sp, WidgetColor.ink, FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.width(8.dp))
            Text(today.dayOfWeek.long(), GlanceModifier.defaultWeight(), style = text(15.sp, WidgetColor.day(today.dayOfWeek.value % 7, WidgetColor.sub)), maxLines = 1)
            AddButton(MainActivity.todoIntent(context, add = true), "리마인더 추가")
        }
        when {
            todos.isEmpty() -> Box(GlanceModifier.fillMaxSize().padding(horizontal = 18.dp).clickable(open), contentAlignment = Alignment.TopStart) {
                Text("할 일이 없어요", style = text(15.sp, WidgetColor.sub))
            }
            scrolls -> LazyColumn(GlanceModifier.fillMaxSize()) { items(todos, { it.id.hashCode().toLong() }) { TodoLine(it, today, open) } }
            else -> Column(GlanceModifier.fillMaxSize()) { todos.take(10).forEach { TodoLine(it, today, open) } }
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
                style = text(15.sp, if (todo.done) WidgetColor.faint else WidgetColor.ink, FontWeight.Medium)
                    .copy(textDecoration = if (todo.done) TextDecoration.LineThrough else TextDecoration.None),
                maxLines = 1,
            )
            Spacer(GlanceModifier.width(8.dp))
            val key = todo.labelColor.key
            Box(GlanceModifier.background(eventColor(key) { if (todo.done) it.soft.copy(alpha = .5f) else it.soft }).cornerRadius(6.dp).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text(
                    todo.label(today),
                    style = text(11.sp, if (todo.done) WidgetColor.faint else if (todo.overdue(today)) WidgetColor.sunday else eventColor(key) { it.text }, FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }
}
