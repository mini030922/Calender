package app.calender.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.label
import app.calender.domain.reminderChoices
import app.calender.domain.reminderLabel
import app.calender.domain.short
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private enum class Picker { StartDate, StartTime, EndDate, EndTime, Reminders }

private val Event.start: LocalDateTime get() = date.atTime(startTime ?: LocalTime.MIDNIGHT)
private val Event.end: LocalDateTime get() = endDate.atTime(endTime ?: LocalTime.MIDNIGHT)

/** 시작을 옮기면 길이를 유지한 채 종료도 함께 옮긴다. */
private fun Event.moveStart(to: LocalDateTime): Event {
    if (allDay) {
        val days = ChronoUnit.DAYS.between(date, endDate)
        return copy(date = to.toLocalDate(), endDate = to.toLocalDate().plusDays(days))
    }
    val newEnd = to.plusMinutes(ChronoUnit.MINUTES.between(start, end).coerceAtLeast(0))
    return copy(date = to.toLocalDate(), startTime = to.toLocalTime(), endDate = newEnd.toLocalDate(), endTime = newEnd.toLocalTime())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    initial: Event,
    isNew: Boolean,
    is24: Boolean,
    onSave: (Event) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    autoFocus: Boolean = isNew,
) {
    var draft by remember { mutableStateOf(initial) }
    // 종일을 껐다 켜도 원래 시각이 돌아오도록 따로 들고 있는다.
    var times by remember { mutableStateOf((initial.startTime ?: LocalTime.of(9, 0)) to (initial.endTime ?: LocalTime.of(10, 0))) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    // 직접 고르기 전까지는 제목을 보고 라벨을 추천한다.
    var labelPicked by remember { mutableStateOf(!isNew) }
    var confirmClose by remember { mutableStateOf(false) }
    val valid = if (draft.allDay) draft.endDate >= draft.date else draft.end >= draft.start
    val close = { if (draft != initial) confirmClose = true else onClose() }
    BackHandler(onBack = close)

    // Surface가 터치를 받아 아래에 깔린 달력이 눌리지 않게 한다.
    Surface(Modifier.fillMaxSize(), color = palette.bg) { Column(Modifier.systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), "닫기", tint = palette.ink) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onSave(draft) }, enabled = valid) { Text("저장", style = Type.bodyStrong) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            val focus = remember { FocusRequester() }
            if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
            PlainField(draft.title, { t -> draft = draft.copy(title = t, color = if (labelPicked) draft.color else EventColor.suggest(t).key) }, "제목", Type.title, Modifier.focusRequester(focus).padding(top = 8.dp, bottom = 20.dp))
            HorizontalDivider(color = palette.line)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).height(56.dp).toggleable(draft.allDay, role = Role.Switch) { on ->
                    draft = if (on) {
                        times = (draft.startTime ?: times.first) to (draft.endTime ?: times.second)
                        draft.copy(allDay = true, startTime = null, endTime = null, reminders = draft.reminders.filter { it in reminderChoices(true) })
                    } else {
                        draft.copy(allDay = false, startTime = times.first, endTime = times.second)
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("종일", Modifier.weight(1f), color = palette.ink, style = Type.body)
                Switch(draft.allDay, onCheckedChange = null)
            }
            WhenRow("시작", draft.date, draft.startTime, is24, true, { picker = Picker.StartDate }, { picker = Picker.StartTime })
            WhenRow("종료", draft.endDate, draft.endTime, is24, valid, { picker = Picker.EndDate }, { picker = Picker.EndTime })
            if (!valid) Text("종료가 시작보다 빨라요. 종료를 바꿔 주세요.", Modifier.padding(bottom = 8.dp), color = palette.sunday, style = Type.label)
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("알림", Modifier.weight(1f), color = palette.ink, style = Type.body)
                val first = draft.reminders.minOrNull()
                val more = draft.reminders.size - 1
                ValueChip(if (first == null) "없음" else reminderLabel(first, draft.allDay) + if (more > 0) " 외 ${more}개" else "", true) { picker = Picker.Reminders }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("라벨", Modifier.weight(1f), color = palette.ink, style = Type.body)
                Text(EventColor.of(draft.color).label, color = EventColor.of(draft.color).shade.text, style = Type.bodyStrong)
            }
            ColorRow(draft.color) { labelPicked = true; draft = draft.copy(color = it) }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = palette.line)
            PlainField(draft.note, { draft = draft.copy(note = it) }, "메모", Type.body, Modifier.padding(vertical = 20.dp), singleLine = false, minHeight = 72.dp)
            if (!isNew) {
                TextButton(onClick = onDelete, Modifier.offset(x = (-12).dp)) { Text("일정 삭제", color = palette.sunday, style = Type.bodyStrong) }
            }
        }
    } }

    when (picker) {
        Picker.StartDate -> DateDialog(draft.date, { picker = null }) { draft = draft.moveStart(it.atTime(draft.startTime ?: LocalTime.MIDNIGHT)) }
        Picker.EndDate -> DateDialog(draft.endDate, { picker = null }) { draft = draft.copy(endDate = it) }
        Picker.StartTime -> TimeDialog(draft.startTime ?: times.first, is24, { picker = null }) { draft = draft.moveStart(draft.date.atTime(it)) }
        Picker.EndTime -> TimeDialog(draft.endTime ?: times.second, is24, { picker = null }) { draft = draft.copy(endTime = it) }
        Picker.Reminders -> ReminderDialog(draft.reminders, draft.allDay, { picker = null }) { draft = draft.copy(reminders = it) }
        null -> {}
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text("저장하지 않고 닫을까요?", style = Type.heading) },
        text = { Text("바꾼 내용이 사라집니다.", style = Type.label) },
        confirmButton = { TextButton(onClick = onClose) { Text("저장 안 함", color = palette.sunday) } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("계속 편집") } },
    )
}


@Composable
private fun WhenRow(label: String, date: LocalDate, time: LocalTime?, is24: Boolean, valid: Boolean, onDate: () -> Unit, onTime: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = palette.ink, style = Type.body)
        ValueChip("${date.year}년 ${date.short()} (${date.dayOfWeek.short()})".removePrefix("${LocalDate.now().year}년 "), valid, onDate)
        if (time != null) ValueChip(time.label(is24), valid, onTime)
    }
}

@Composable
internal fun ValueChip(text: String, valid: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(palette.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (valid) palette.ink else palette.sunday, style = Type.bodyStrong, maxLines = 1) }
}

@Composable
internal fun PlainField(
    value: String, onChange: (String) -> Unit, hint: String, style: TextStyle, modifier: Modifier = Modifier,
    singleLine: Boolean = true, minHeight: Dp = 0.dp,
) {
    BasicTextField(
        value, onChange, modifier.fillMaxWidth().heightIn(min = minHeight),
        textStyle = style.copy(color = palette.ink), singleLine = singleLine, cursorBrush = SolidColor(palette.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { field ->
            Box { if (value.isEmpty()) Text(hint, color = palette.sub.copy(alpha = .8f), style = style); field() }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(initial: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onClose()
            }) { Text("확인") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("취소") } },
    ) { DatePicker(state, title = null, showModeToggle = false) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, is24: Boolean, onClose: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24)
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onClose() }) { Text("확인") } },
        dismissButton = { TextButton(onClick = onClose) { Text("취소") } },
        text = { TimePicker(state) },
    )
}

@Composable
private fun ColorRow(selected: String?, onPick: (String?) -> Unit) {
    val current = EventColor.of(selected)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically) {
        EventColor.entries.forEach { c ->
            Box(
                Modifier.weight(1f).height(48.dp).clip(CircleShape).selectable(c == current, role = Role.RadioButton) { onPick(c.key) }
                    .semantics { contentDescription = "라벨 ${c.label}" },
                contentAlignment = Alignment.Center,
            ) {
                // 고른 색은 바깥 고리로 표시한다.
                if (c == current) {
                    Box(Modifier.size(34.dp).background(c.shade.dot, CircleShape))
                    Box(Modifier.size(30.dp).background(palette.bg, CircleShape))
                }
                Box(Modifier.size(24.dp).background(c.shade.dot, CircleShape))
            }
        }
    }
}

@Composable
private fun ReminderDialog(initial: List<Int>, allDay: Boolean, onClose: () -> Unit, onPick: (List<Int>) -> Unit) {
    var chosen by remember { mutableStateOf(initial.toSet()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("알림", style = Type.heading) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (reminderChoices(allDay) + initial).distinct().sorted().forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().height(48.dp).toggleable(m in chosen, role = Role.Checkbox) { chosen = if (it) chosen + m else chosen - m },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(m in chosen, onCheckedChange = null)
                        Text(reminderLabel(m, allDay), color = palette.ink, style = Type.body)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(chosen.sorted()); onClose() }) { Text("확인") } },
        dismissButton = { TextButton(onClick = onClose) { Text("취소") } },
    )
}
