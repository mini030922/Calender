package app.calender.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.calender.domain.Event
import app.calender.domain.Segment
import app.calender.domain.WEEKDAYS
import app.calender.domain.layoutWeek
import app.calender.domain.long
import app.calender.domain.on
import app.calender.domain.short
import app.calender.domain.titleOrDefault
import app.calender.domain.weeksOf
import java.time.LocalDate
import java.time.YearMonth

private val NumberArea = 28.dp
private val LaneHeight = 16.dp

@Composable
fun WeekdayHeader(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clearAndSetSemantics {}) {
        WEEKDAYS.forEachIndexed { i, name ->
            Text(name, Modifier.weight(1f), color = dayColor(i, palette.sub), style = Type.day, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun dayColor(col: Int, weekday: Color = palette.ink): Color = when (col) {
    0 -> palette.sunday
    6 -> palette.saturday
    else -> weekday
}

@Composable
fun MonthGrid(
    month: YearMonth,
    events: List<Event>,
    today: LocalDate,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weeks = remember(month) { weeksOf(month) }
    val segments = remember(month, events) { weeks.map { layoutWeek(it, events) } }
    BoxWithConstraints(modifier) {
        val cell = maxWidth / 7
        val row = maxHeight / weeks.size
        val lanes = ((row - NumberArea - 2.dp) / LaneHeight).toInt().coerceAtLeast(0)
        Column {
            weeks.forEachIndexed { i, start ->
                Box(Modifier.fillMaxWidth().height(row)) {
                    Row {
                        repeat(7) { col ->
                            val day = start.plusDays(col.toLong())
                            DayCell(
                                day = day, col = col, inMonth = YearMonth.from(day) == month,
                                isToday = day == today, isSelected = day == selected,
                                hidden = segments[i].count { it.lane >= lanes && col in it.startCol..it.endCol },
                                count = { events.on(day).size },
                                onClick = { onSelect(day) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                    segments[i].forEach { s ->
                        if (s.lane < lanes) EventBar(s, start, month, cell)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate, col: Int, inMonth: Boolean, isToday: Boolean, isSelected: Boolean,
    hidden: Int, count: () -> Int, onClick: () -> Unit, modifier: Modifier,
) {
    val p = palette
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .padding(horizontal = 1.dp)
            .clip(shape)
            .background(if (isSelected) p.surface else Color.Transparent)
            .selectable(isSelected, onClick = onClick)
            .semantics {
                val n = count()
                contentDescription = "${day.short()} ${day.dayOfWeek.long()}" +
                    (if (isToday) ", 오늘" else "") + if (n > 0) ", 일정 ${n}개" else ""
            },
    ) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 2.dp).size(24.dp), contentAlignment = Alignment.Center) {
            if (isToday) Box(Modifier.fillMaxSize().background(p.accent, CircleShape))
            Text(
                day.dayOfMonth.toString(),
                Modifier.alpha(if (inMonth || isToday) 1f else .4f).clearAndSetSemantics {},
                color = if (isToday) p.onAccent else dayColor(col),
                style = Type.day,
            )
        }
        if (hidden > 0) {
            Text(
                "+$hidden",
                Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 3.dp).clearAndSetSemantics {},
                color = p.sub, style = Type.chip,
            )
        }
    }
}

@Composable
private fun EventBar(s: Segment, weekStart: LocalDate, month: YearMonth, cell: Dp) {
    val p = palette
    val filled = s.event.allDay || s.event.isMultiDay
    val dim = (s.startCol..s.endCol).none { YearMonth.from(weekStart.plusDays(it.toLong())) == month }
    Box(
        Modifier
            .offset(x = cell * s.startCol, y = NumberArea + LaneHeight * s.lane)
            .width(cell * (s.endCol - s.startCol + 1))
            .height(LaneHeight)
            .padding(horizontal = 2.dp, vertical = .5.dp)
            .alpha(if (dim) .45f else 1f)
            .clip(RoundedCornerShape(4.dp))
            .background(if (filled) p.accentSoft else Color.Transparent)
            .padding(horizontal = if (filled) 4.dp else 2.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            s.event.titleOrDefault(),
            color = if (filled) p.onAccentSoft else p.ink,
            style = Type.chip, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
        )
    }
}
