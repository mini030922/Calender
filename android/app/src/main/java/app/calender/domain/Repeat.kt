package app.calender.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 반복 규칙. weekdays는 0(일요일)부터 6까지이고 매주 반복에서만 쓴다. until은 그날 포함. */
data class Repeat(
    val freq: String, val every: Int = 1, val weekdays: List<Int> = emptyList(),
    val until: LocalDate? = null, val skip: List<LocalDate> = emptyList(),
) {
    fun sameRule(other: Repeat?) = other != null && freq == other.freq && every == other.every && until == other.until && weekdays.toSet() == other.weekdays.toSet()

    fun label(date: LocalDate): String {
        val each = when (freq) {
            "daily" -> if (every == 1) "매일" else "${every}일마다"
            "weekly" -> (when (every) { 1 -> "매주"; 2 -> "격주"; else -> "${every}주마다" }) + " " +
                weekdays.sorted().ifEmpty { listOf(date.weekday) }.joinToString(", ") { WEEKDAYS[it] }
            "monthly" -> if (every == 1) "매월" else "${every}개월마다"
            "yearly" -> if (every == 1) "매년" else "${every}년마다"
            else -> "반복"
        }
        return if (until == null) each else "$each, ${until.short()}까지"
    }
}

/** 반복 일정의 한 회차를 고치거나 지울 때 바꿀 범위. */
enum class Scope { ONE, AFTER, ALL }

/*
 * shared/schema.md 4.1절. shared/reference/calendar_ref.py와 같은 순서이고 repeat.json, repeat-edit.json을 통과해야 한다.
 */

val LocalDate.weekday: Int get() = dayOfWeek.value % 7
private fun sunday(d: LocalDate) = d.minusDays(d.weekday.toLong())
private fun months(d: LocalDate) = d.year * 12 + d.monthValue - 1

/** day에 새로 시작하는 회차가 있는지. */
fun Event.startsOn(day: LocalDate): Boolean {
    val r = repeat ?: return false
    if (day < date || r.until != null && day > r.until || day in r.skip) return false
    val every = r.every.coerceAtLeast(1)
    val n = months(day) - months(date)
    fun monthly(step: Int) = n % step == 0 && day == date.plusMonths(n.toLong())
    return when (r.freq) {
        "daily" -> ChronoUnit.DAYS.between(date, day) % every == 0L
        "weekly" -> (if (r.weekdays.isEmpty()) day.dayOfWeek == date.dayOfWeek else day.weekday in r.weekdays) && ChronoUnit.WEEKS.between(sunday(date), sunday(day)) % every == 0L
        "monthly" -> monthly(every)
        "yearly" -> monthly(every * 12)
        else -> false
    }
}

/** from부터 to까지 하루라도 보이는 회차. */
fun Event.occurrences(from: LocalDate, to: LocalDate): List<Event> {
    if (deleted || repeat == null) return emptyList()
    val length = ChronoUnit.DAYS.between(date, endDate)
    return generateSequence(maxOf(from.minusDays(length), date)) { it.plusDays(1) }.takeWhile { it <= to }.filter(::startsOn)
        .map { copy(id = "$id@$it", seriesId = id, date = it, endDate = it.plusDays(length)) }.filter { it.lastVisibleDay >= from }.toList()
}

/** 매주 반복의 시작 날짜를 고른 요일로 맞춘다. */
fun Event.snapped(): Event {
    val r = repeat!!.let { it.copy(weekdays = if (it.freq == "weekly") it.weekdays.distinct().sorted() else emptyList()) }
    val n = if (r.weekdays.isEmpty()) 0L else (0L..6L).first { date.plusDays(it).weekday in r.weekdays }
    return copy(date = date.plusDays(n), endDate = endDate.plusDays(n), repeat = r, seriesId = null)
}

/** day 회차를 고치거나(edited) 지울 때(null) 저장할 기록. edited의 repeat가 null이면 반복을 없앤다는 뜻이다. */
fun editRepeat(series: Event, day: LocalDate, edited: Event?, scope: Scope, newId: String): List<Event> {
    val rule = series.repeat!!
    fun single() = edited!!.copy(id = newId, seriesId = null, repeat = null)
    if (scope == Scope.ONE) {
        val kept = series.copy(repeat = rule.copy(skip = (rule.skip + day).distinct().sorted()))
        return listOfNotNull(kept, if (edited == null) null else single())
    }
    val delta = if (edited == null) 0L else ChronoUnit.DAYS.between(day, edited.date)
    fun shift(days: List<LocalDate>) = days.map { it.plusDays(delta) }.sorted()
    val next = edited?.repeat
    if (scope == Scope.AFTER && series.date < day && series.occurrences(series.date, day.minusDays(1)).any { it.date < day }) {
        val old = series.copy(repeat = rule.copy(until = day.minusDays(1)))
        return when {
            edited == null -> listOf(old)
            next == null -> listOf(old, single())
            else -> listOf(old, edited.copy(id = newId, repeat = next.copy(skip = shift(rule.skip.filter { it > day }))).snapped())
        }
    }
    if (edited == null) return listOf(series.copy(deleted = true))
    if (next == null) return listOf(series.copy(deleted = true), single())
    var start = series.date.plusDays(delta)
    val unit = when (next.freq) { "monthly" -> 1; "yearly" -> 12; else -> 0 }
    if (unit > 0 && next.freq == rule.freq) {
        start = if (delta == 0L) series.date else edited.date.plusMonths((months(series.date) - months(day)).toLong())
    } else if (unit > 0) {
        val n = ((months(edited.date) - months(series.date)) / unit * unit).coerceAtLeast(0)
        start = edited.date.minusMonths(n.toLong())
        if (start < series.date && n > 0) start = edited.date.minusMonths((n - unit).toLong())
    }
    val length = ChronoUnit.DAYS.between(edited.date, edited.endDate)
    fun made(from: LocalDate) = edited.copy(id = series.id, date = from, endDate = from.plusDays(length), repeat = next.copy(skip = shift(rule.skip))).snapped()
    // 간격을 바꿔도 지금 고친 회차가 남도록 시작 주나 시작 날짜를 맞춘다.
    val step = if (next.freq == "weekly") 7L else 1L
    if (unit == 0) (0L until next.every).firstOrNull { made(start.plusDays(step * it)).startsOn(edited.date) }?.let { start = start.plusDays(step * it) }
    return listOf(made(start))
}
