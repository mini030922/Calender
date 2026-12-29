package app.calender.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.calender.R
import app.calender.domain.Todo
import app.calender.domain.endsOn
import app.calender.domain.forToday
import app.calender.domain.label
import app.calender.domain.long
import app.calender.domain.overdue
import app.calender.domain.short
import app.calender.domain.upcoming
import java.time.LocalDate

/** 공용과 날짜 지정을 가르는 라벨 색. 위젯도 같은 색을 쓴다. */
val Todo.labelColor: EventColor get() = if (shared) EventColor.PURPLE else EventColor.ORANGE

@Composable
fun TodoScreen(
    todos: List<Todo>,
    today: LocalDate,
    snackbar: SnackbarHostState,
    onAdd: () -> Unit,
    onToggle: (Todo) -> Unit,
    onOpen: (Todo) -> Unit,
    onClearDone: () -> Unit,
    settings: @Composable () -> Unit = {},
) {
    val now = remember(todos, today) { todos.forToday(today) }
    val later = remember(todos, today) { todos.upcoming(today) }
    Scaffold(
        containerColor = palette.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd, shape = CircleShape, containerColor = palette.accent, contentColor = palette.onAccent,
                elevation = FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 3.dp),
            ) { Icon(painterResource(R.drawable.ic_add), "리마인더 추가") }
        },
    ) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
            item(key = "header") {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f)) {
                        Text("${today.dayOfMonth}일", Modifier.alignByBaseline().semantics { heading() }, color = palette.ink, style = Type.month)
                        Text("${today.monthValue}월 ${today.dayOfWeek.long()}", Modifier.alignByBaseline().padding(start = 8.dp), color = palette.sub, style = Type.body)
                    }
                    if (now.any { it.done }) TextButton(onClick = onClearDone) { Text("완료 지우기", color = palette.sub, style = Type.labelStrong) }
                    settings()
                }
            }
            if (now.isEmpty()) item(key = "empty") {
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onAdd).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
                    Text("할 일이 없어요. 눌러서 추가하세요.", color = palette.sub, style = Type.label)
                }
            }
            items(now, key = { it.id }) { t -> TodoRow(t, today, { onToggle(t) }, { onOpen(t) }, Modifier.animateItem()) }
            if (later.isNotEmpty()) item(key = "later") {
                Text("예정", Modifier.padding(start = 20.dp, top = 28.dp, bottom = 4.dp).semantics { heading() }, color = palette.ink, style = Type.heading)
            }
            items(later, key = { it.id }) { t -> TodoRow(t, today, { onToggle(t) }, { onOpen(t) }, Modifier.animateItem()) }
        }
    }
}

@Composable
fun TodoRow(todo: Todo, today: LocalDate, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier, day: LocalDate = today) {
    val p = palette
    Row(
        modifier.fillMaxWidth().clickable(onClickLabel = "고치기", onClick = onOpen).heightIn(min = 52.dp).padding(start = 8.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).toggleable(todo.done, role = Role.Checkbox) { onToggle() }.semantics { contentDescription = todo.title },
            contentAlignment = Alignment.Center,
        ) {
            if (todo.done) {
                Box(Modifier.size(22.dp).alpha(.5f).background(p.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp), tint = p.onAccent)
                }
            } else {
                Box(Modifier.size(22.dp).border(2.dp, p.sub, CircleShape))
            }
        }
        Text(
            todo.title.ifBlank { "제목 없음" }, Modifier.weight(1f).padding(vertical = 8.dp),
            color = if (todo.done) p.sub.copy(alpha = .6f) else p.ink,
            style = Type.bodyStrong.copy(textDecoration = if (todo.done) TextDecoration.LineThrough else null),
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        TodoLabel(todo, today, day)
    }
}

@Composable
private fun TodoLabel(todo: Todo, today: LocalDate, day: LocalDate) {
    val ends = todo.endsOn(day)
    val shade = (if (ends) EventColor.RED else todo.labelColor).shade
    val late = !ends && todo.overdue(today)
    Text(
        todo.label(today, day) + if (late) " 지남" else "",
        Modifier.padding(start = 12.dp).alpha(if (todo.done) .5f else 1f).background(shade.soft, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        color = if (late) palette.sunday else shade.text, style = Type.day, maxLines = 1,
    )
}

private enum class TodoPicker { Date, Due }

@Composable
fun TodoEditor(
    initial: Todo, isNew: Boolean, today: LocalDate,
    onSave: (Todo) -> Unit, onDelete: () -> Unit, onClose: () -> Unit, autoFocus: Boolean = isNew,
) {
    var draft by remember { mutableStateOf(initial) }
    var picker by remember { mutableStateOf<TodoPicker?>(null) }
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = palette.bg) {
        Column(Modifier.systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "닫기", tint = palette.ink) }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onSave(draft) }, enabled = draft.title.isNotBlank()) { Text("저장", style = Type.bodyStrong) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                val focus = remember { FocusRequester() }
                if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
                PlainField(draft.title, { draft = draft.copy(title = it) }, "할 일", Type.title, Modifier.focusRequester(focus).padding(top = 8.dp, bottom = 20.dp))
                HorizontalDivider(color = palette.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp).background(palette.surface, RoundedCornerShape(12.dp)).padding(4.dp)) {
                    Kind("공용", draft.shared, EventColor.PURPLE, Modifier.weight(1f)) { draft = draft.copy(date = null) }
                    Kind("날짜 지정", !draft.shared, EventColor.ORANGE, Modifier.weight(1f)) { draft = draft.copy(date = draft.date ?: today, dueDate = null) }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val date = draft.date
                    val due = draft.dueDate
                    Text(if (date != null) "날짜" else "종료 날짜", Modifier.weight(1f), color = palette.ink, style = Type.body)
                    if (date != null) {
                        ValueChip(dayText(date), true) { picker = TodoPicker.Date }
                    } else {
                        if (due != null) IconButton(onClick = { draft = draft.copy(dueDate = null) }) { Icon(painterResource(R.drawable.ic_close), "종료 날짜 없애기", Modifier.size(20.dp), tint = palette.sub) }
                        ValueChip(due?.let(::dayText) ?: "안 정함", true) { picker = TodoPicker.Due }
                    }
                }
                Text(
                    if (draft.shared) "날짜와 상관없이 계속 보여요. 종료 날짜를 정하면 라벨에 함께 표시돼요." else "그날 리마인더에 나오고, 못 끝내면 다음 날에도 남아요.",
                    Modifier.padding(top = 4.dp, bottom = 16.dp), color = palette.sub, style = Type.label,
                )
                if (!isNew) TextButton(onClick = onDelete, Modifier.offset(x = (-12).dp)) { Text("리마인더 삭제", color = palette.sunday, style = Type.bodyStrong) }
            }
        }
    }
    when (picker) {
        TodoPicker.Date -> DateDialog(draft.date ?: today, { picker = null }) { draft = draft.copy(date = it) }
        TodoPicker.Due -> DateDialog(draft.dueDate ?: today, { picker = null }) { draft = draft.copy(dueDate = it) }
        null -> {}
    }
}

private fun dayText(d: LocalDate) = "${d.short()} (${d.dayOfWeek.short()})"

@Composable
private fun Kind(text: String, on: Boolean, color: EventColor, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(9.dp)).background(if (on) palette.bg else Color.Transparent).selectable(on, role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(color.shade.dot, CircleShape))
        Text(text, Modifier.padding(start = 8.dp), color = if (on) palette.ink else palette.sub, style = Type.bodyStrong)
    }
}

enum class Tab(val label: String, val icon: Int) {
    Todos("리마인더", R.drawable.ic_check_circle), Calendar("캘린더", R.drawable.ic_calendar)
}

@Composable
fun BottomTabs(current: Tab, onPick: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.background(palette.bg)) {
        HorizontalDivider(color = palette.line)
        Row(Modifier.fillMaxWidth().height(60.dp)) {
            Tab.entries.forEach { t ->
                val color = if (t == current) palette.accent else palette.sub
                Column(
                    Modifier.weight(1f).height(60.dp).selectable(t == current, role = Role.Tab) { onPick(t) },
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(painterResource(t.icon), null, Modifier.size(24.dp), tint = color)
                    Text(t.label, color = color, style = Type.day)
                }
            }
        }
    }
}
