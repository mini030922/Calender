package app.calender.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.EventIndex
import app.calender.domain.Todo
import app.calender.domain.long
import app.calender.domain.on
import app.calender.domain.relativeDay
import app.calender.domain.timeOn
import app.calender.domain.titleOrDefault
import java.time.LocalDate
import java.time.YearMonth

private val Epoch = YearMonth.of(1970, 1)
private const val Pages = 12 * 200
private fun page(m: YearMonth) = ((m.year - Epoch.year) * 12 + m.monthValue - 1).coerceIn(0, Pages - 1)
private fun month(page: Int): YearMonth = Epoch.plusMonths(page.toLong())

private val Gutter = 20.dp

@Composable
fun CalendarScreen(
    index: EventIndex,
    today: LocalDate,
    selected: LocalDate,
    is24: Boolean,
    snackbar: SnackbarHostState,
    onSelect: (LocalDate) -> Unit,
    onAdd: () -> Unit,
    onOpen: (Event) -> Unit,
    todos: List<Todo> = emptyList(),
    onToggleTodo: (Todo) -> Unit = {},
    onOpenTodo: (Todo) -> Unit = {},
    settings: @Composable () -> Unit = {},
) {
    val todoDays = remember(todos) { todos.filter { !it.done && !it.deleted }.mapNotNullTo(HashSet()) { it.date ?: it.dueDate } }
    val endDays = remember(todos) { todos.filter { !it.done && !it.deleted && it.shared }.mapNotNullTo(HashSet()) { it.dueDate } }
    val pager = rememberPagerState(initialPage = page(YearMonth.from(selected))) { Pages }
    val current by rememberUpdatedState(selected)
    // 옆으로 넘기면 그 달의 1일(이번 달이면 오늘)을 고르고, 다른 달 날짜를 고르면 그 달로 넘긴다.
    LaunchedEffect(pager.settledPage) {
        val m = month(pager.settledPage)
        if (YearMonth.from(current) != m) onSelect(if (YearMonth.from(today) == m) today else m.atDay(1))
    }
    LaunchedEffect(selected) {
        val target = page(YearMonth.from(selected))
        if (pager.currentPage != target) pager.animateScrollToPage(target)
    }
    val shown = month(pager.currentPage)

    Scaffold(
        containerColor = palette.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd, shape = CircleShape,
                containerColor = palette.accent, contentColor = palette.onAccent,
                elevation = FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 3.dp),
            ) { Icon(painterResource(R.drawable.ic_add), "일정 추가") }
        },
    ) { inner ->
        Column(Modifier.padding(inner).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = Gutter - 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var picking by remember { mutableStateOf(false) }
                if (picking) MonthPickerDialog(shown, today, { picking = false }) { m ->
                    picking = false
                    if (m != YearMonth.from(selected)) onSelect(if (YearMonth.from(today) == m) today else m.atDay(1))
                }
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "다른 달로 이동") { picking = true }
                        .heightIn(min = 48.dp).padding(horizontal = 8.dp),
                ) {
                    Text("${shown.monthValue}월", Modifier.alignByBaseline().semantics { heading() }, color = palette.ink, style = Type.month)
                    Spacer(Modifier.width(8.dp))
                    Text("${shown.year}", Modifier.alignByBaseline(), color = palette.sub, style = Type.body)
                    Icon(painterResource(R.drawable.ic_expand), null, Modifier.align(Alignment.CenterVertically).padding(start = 4.dp).size(20.dp), tint = palette.sub)
                }
                Spacer(Modifier.weight(1f))
                if (selected != today) {
                    TextButton(onClick = { onSelect(today) }) { Text("오늘", color = palette.accent, style = Type.bodyStrong) }
                }
                settings()
            }
            WeekdayHeader(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp))
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(.58f), beyondViewportPageCount = 1, key = { it }) { p ->
                val m = month(p)
                val events = remember(index, m) { index.around(m) }
                MonthGrid(m, events, today, selected, onSelect, Modifier.fillMaxSize().padding(horizontal = 8.dp), todoDays, endDays)
            }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = palette.line)
            DayList(index, today, selected, is24, onAdd, onOpen, todos, onToggleTodo, onOpenTodo, Modifier.weight(.42f))
        }
    }
}

@Composable
private fun DayList(
    index: EventIndex, today: LocalDate, day: LocalDate, is24: Boolean,
    onAdd: () -> Unit, onOpen: (Event) -> Unit,
    todos: List<Todo>, onToggleTodo: (Todo) -> Unit, onOpenTodo: (Todo) -> Unit, modifier: Modifier,
) {
    val events = remember(index, day) { index.on(day) }
    val dayTodos = remember(todos, day) { todos.on(day) }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 16.dp, bottom = 88.dp)) {
        item {
            Row(Modifier.padding(horizontal = Gutter).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${day.dayOfMonth}일 ${day.dayOfWeek.long()}", Modifier.semantics { heading() }, color = palette.ink, style = Type.heading)
                relativeDay(day, today)?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(it, color = palette.accent, style = Type.labelStrong)
                }
            }
        }
        if (events.isEmpty() && dayTodos.isEmpty()) item {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "일정 추가", onClick = onAdd).padding(horizontal = Gutter), contentAlignment = Alignment.CenterStart) {
                Text("일정이 없어요. 눌러서 추가하세요.", color = palette.sub, style = Type.label)
            }
        }
        items(events, key = { it.id }) { EventRow(it, day, is24) { onOpen(it) } }
        items(dayTodos, key = { "todo-" + it.id }) { t -> TodoRow(t, today, { onToggleTodo(t) }, { onOpenTodo(t) }, day = day) }
    }
}

@Composable
private fun EventRow(event: Event, day: LocalDate, is24: Boolean, onClick: () -> Unit) {
    val (first, second) = event.timeOn(day, is24)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Gutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(80.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))) {
            Text(first, color = palette.ink, style = Type.labelStrong.copy(lineHeight = Type.body.lineHeight), maxLines = 1)
            if (second != null) Text(second, color = palette.sub, style = Type.day, maxLines = 1)
        }
        Box(Modifier.padding(top = 7.dp).size(10.dp).background(EventColor.of(event.color).shade.dot, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(event.titleOrDefault(), color = palette.ink, style = Type.bodyStrong, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val more = listOfNotNull(event.repeat?.label(event.date), event.note.lineSequence().first().takeIf { it.isNotBlank() }).joinToString(", ")
            if (more.isNotEmpty()) Text(more, color = palette.sub, style = Type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
