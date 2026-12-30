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
import androidx.compose.material3.RadioButton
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
import app.calender.domain.Repeat
import app.calender.domain.Scope
import app.calender.domain.WEEKDAYS
import app.calender.domain.label
import app.calender.domain.reminderChoices
import app.calender.domain.reminderLabel
import app.calender.domain.short
import app.calender.domain.weekday
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private enum class Picker { StartDate, StartTime, EndDate, EndTime, Reminders, Repeat, Until }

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

/** 반복 요일이 하나면 시작 날짜를 따라간다. */
private fun Event.followDay(before: LocalDate): Event {
    val r = repeat ?: return this
    return if (r.freq == "weekly" && r.weekdays == listOf(before.weekday)) copy(repeat = r.copy(weekdays = listOf(date.weekday))) else this
}

@Composable
private fun WeekdayRow(chosen: List<Int>, onChange: (List<Int>) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        WEEKDAYS.forEachIndexed { d, name ->
            val on = d in chosen
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(if (on) palette.accent else palette.surface)
                    .toggleable(on, role = Role.Checkbox) { onChange(if (it) (chosen + d).sorted() else chosen - d) }.semantics { contentDescription = "${name}요일" },
                contentAlignment = Alignment.Center,
            ) { Text(name, color = if (on) palette.onAccent else palette.ink, style = Type.bodyStrong) }
        }
    }
}

@Composable
private fun RepeatDialog(now: Repeat?, date: LocalDate, onClose: () -> Unit, onPick: (Repeat?) -> Unit) {
    val choices = listOf("안 함" to null, "매일" to ("daily" to 1), "매주" to ("weekly" to 1), "격주" to ("weekly" to 2), "매월" to ("monthly" to 1), "매년" to ("yearly" to 1))
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("반복", style = Type.heading) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices.forEach { (name, rule) ->
                    val on = rule == now?.let { it.freq to it.every }
                    Row(
                        Modifier.fillMaxWidth().height(48.dp).selectable(on, role = Role.RadioButton) {
                            onPick(rule?.let { (freq, every) ->
                                val days = if (freq == "weekly") now?.weekdays?.ifEmpty { null } ?: listOf(date.weekday) else emptyList()
                                Repeat(freq, every, days, now?.until, now?.skip.orEmpty())
                            })
                            onClose()
                        },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(on, onClick = null)
                        Text(name, color = palette.ink, style = Type.body)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("닫기") } },
    )
}

/** 반복 방법을 바꿨으면 한 회차만 바꿀 수는 없다. */
@Composable
private fun ScopeDialog(one: Boolean, onClose: () -> Unit, onPick: (Scope) -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("어디까지 바꿀까요?", style = Type.heading) },
    text = {
        Column {
            listOfNotNull(("이 일정만" to Scope.ONE).takeIf { one }, "이후 모두" to Scope.AFTER, "모두" to Scope.ALL).forEach { (name, scope) ->
                Box(Modifier.fillMaxWidth().height(52.dp).clickable(role = Role.Button) { onPick(scope) }, contentAlignment = Alignment.CenterStart) { Text(name, color = palette.ink, style = Type.bodyStrong) }
            }
        }
    },
    confirmButton = { TextButton(onClick = onClose) { Text("취소") } },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    initial: Event,
    isNew: Boolean,
    is24: Boolean,
    onSave: (Event, Scope) -> Unit,
    onDelete: (Scope) -> Unit,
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
    val timesValid = if (draft.allDay) draft.endDate >= draft.date else draft.end >= draft.start
    val rule = draft.repeat
    val untilValid = rule?.until == null || rule.until >= draft.date
    val valid = timesValid && untilValid && !(rule?.freq == "weekly" && rule.weekdays.isEmpty())
    // 반복 일정의 회차면 저장하거나 지울 때 어디까지 바꿀지 묻는다.
    var asking by remember { mutableStateOf<((Scope) -> Unit)?>(null) }
    var askOne by remember { mutableStateOf(true) }
    val close = { if (draft != initial) confirmClose = true else onClose() }
    BackHandler(onBack = close)

    // Surface가 터치를 받아 아래에 깔린 달력이 눌리지 않게 한다.
    Surface(Modifier.fillMaxSize(), color = palette.bg) { Column(Modifier.systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), "닫기", tint = palette.ink) }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                if (initial.seriesId == null) onSave(draft, Scope.ONE) else {
                    askOne = initial.repeat!!.sameRule(rule)
                    asking = { onSave(draft, it) }
                }
            }, enabled = valid) { Text("저장", style = Type.bodyStrong) }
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
            WhenRow("종료", draft.endDate, draft.endTime, is24, timesValid, { picker = Picker.EndDate }, { picker = Picker.EndTime })
            if (!timesValid) Text("종료가 시작보다 빨라요. 종료를 바꿔 주세요.", Modifier.padding(bottom = 8.dp), color = palette.sunday, style = Type.label)
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("반복", Modifier.weight(1f), color = palette.ink, style = Type.body)
                ValueChip(rule?.copy(until = null)?.label(draft.date) ?: "안 함", true) { picker = Picker.Repeat }
            }
            if (rule?.freq == "weekly") WeekdayRow(rule.weekdays) { draft = draft.copy(repeat = rule.copy(weekdays = it)) }
            if (rule != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("반복 종료", Modifier.weight(1f), color = palette.ink, style = Type.body)
                    ValueChip(rule.until?.let { "${it.year}년 ${it.short()}" } ?: "계속", untilValid) { picker = Picker.Until }
                    if (rule.until != null) IconButton(onClick = { draft = draft.copy(repeat = rule.copy(until = null)) }) { Icon(painterResource(R.drawable.ic_close), "반복 종료 없애기", Modifier.size(20.dp), tint = palette.sub) }
                }
                if (!untilValid) Text("반복이 끝나는 날이 시작보다 빨라요.", Modifier.padding(bottom = 8.dp), color = palette.sunday, style = Type.label)
                if (rule.freq == "weekly" && rule.weekdays.isEmpty()) Text("반복할 요일을 골라 주세요.", Modifier.padding(bottom = 8.dp), color = palette.sunday, style = Type.label)
            }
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
                TextButton(onClick = { if (initial.seriesId == null) onDelete(Scope.ONE) else { askOne = true; asking = onDelete } }, Modifier.offset(x = (-12).dp)) { Text("일정 삭제", color = palette.sunday, style = Type.bodyStrong) }
            }
        }
    } }

    when (picker) {
        Picker.StartDate -> DateDialog(draft.date, { picker = null }) { draft = draft.moveStart(it.atTime(draft.startTime ?: LocalTime.MIDNIGHT)).followDay(draft.date) }
        Picker.EndDate -> DateDialog(draft.endDate, { picker = null }) { draft = draft.copy(endDate = it) }
        Picker.StartTime -> TimeDialog(draft.startTime ?: times.first, is24, { picker = null }) { draft = draft.moveStart(draft.date.atTime(it)) }
        Picker.EndTime -> TimeDialog(draft.endTime ?: times.second, is24, { picker = null }) { draft = draft.copy(endTime = it) }
        Picker.Reminders -> ReminderDialog(draft.reminders, draft.allDay, { picker = null }) { draft = draft.copy(reminders = it) }
        Picker.Repeat -> RepeatDialog(rule, draft.date, { picker = null }) { draft = draft.copy(repeat = it) }
        Picker.Until -> DateDialog(rule?.until ?: draft.date.plusMonths(3), { picker = null }) { draft = draft.copy(repeat = rule?.copy(until = it)) }
        null -> {}
    }
    asking?.let { apply -> ScopeDialog(askOne, { asking = null }) { asking = null; apply(it) } }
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
