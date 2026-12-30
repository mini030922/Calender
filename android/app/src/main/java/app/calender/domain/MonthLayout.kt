package app.calender.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** 일요일로 시작하는 주 단위 날짜 묶음. */
fun weeksOf(month: YearMonth): List<LocalDate> {
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value % 7).toLong())
    return generateSequence(start) { it.plusWeeks(1) }.takeWhile { YearMonth.from(it) <= month }.toList()
}

/** 한 주 안에서 일정 하나가 차지하는 칸. */
data class Segment(val event: Event, val startCol: Int, val endCol: Int, val lane: Int)

/** 겹치지 않도록 줄을 배정한다. 여러 날 일정이 위로 오게 해서 막대가 이어져 보이게 한다. */
fun layoutWeek(weekStart: LocalDate, events: List<Event>): List<Segment> {
    val weekEnd = weekStart.plusDays(6)
    val lanes = mutableListOf<Int>()
    return events
        .filter { !it.deleted && it.date <= weekEnd && it.lastVisibleDay >= weekStart }
        .sortedWith(
            compareBy<Event> { maxOf(it.date, weekStart) }
                .thenByDescending { it.lastVisibleDay }
                .thenBy { !it.allDay }
                .thenBy { it.startTime }
                .thenBy { it.id },
        )
        .map { e ->
            val from = ChronoUnit.DAYS.between(weekStart, maxOf(e.date, weekStart)).toInt()
            val to = ChronoUnit.DAYS.between(weekStart, minOf(e.lastVisibleDay, weekEnd)).toInt()
            var lane = lanes.indexOfFirst { it < from }
            if (lane < 0) { lane = lanes.size; lanes += to } else lanes[lane] = to
            Segment(e, from, to, lane)
        }
}

/** 다 들어가지 않는 주는 마지막 줄을 "+n"에 내준다. */
fun shownLanes(segments: List<Segment>, max: Int): Int = if (max > 1 && segments.any { it.lane >= max }) max - 1 else max

fun hiddenOn(segments: List<Segment>, col: Int, shown: Int): Int = segments.count { it.lane >= shown && col in it.startCol..it.endCol }

/** 날짜 조회용 메모리 인덱스. 월 화면은 전체 일정을 훑지 않는다. */
class EventIndex(events: List<Event>, private val series: List<Event> = emptyList()) {
    private val byMonth: Map<YearMonth, List<Event>> = buildMap<YearMonth, MutableList<Event>> {
        for (e in events) {
            if (e.deleted) continue
            var m = YearMonth.from(e.date)
            val last = YearMonth.from(e.lastVisibleDay)
            while (m <= last) { getOrPut(m) { mutableListOf() } += e; m = m.plusMonths(1) }
        }
    }

    fun on(day: LocalDate): List<Event> = (byMonth[YearMonth.from(day)].orEmpty() + series.flatMap { it.occurrences(day, day) }).on(day)

    /** 앞뒤 달 날짜까지 보이는 월 화면에 필요한 일정. */
    fun around(month: YearMonth): List<Event> =
        listOf(month.minusMonths(1), month, month.plusMonths(1)).flatMap { byMonth[it].orEmpty() }.distinctBy { it.id } +
            series.flatMap { it.occurrences(month.minusMonths(1).atDay(1), month.plusMonths(1).atEndOfMonth()) }
}
