package app.calender.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

private val AllDayBase: LocalTime = LocalTime.of(9, 0)

const val DAY = 24 * 60

fun reminderChoices(allDay: Boolean): List<Int> = if (allDay) listOf(0, DAY, 7 * DAY) else listOf(0, 10, 30, 60, DAY, 7 * DAY)

fun reminderLabel(minutes: Int, allDay: Boolean): String {
    val before = when {
        minutes == 0 -> if (allDay) "당일" else "시작할 때"
        minutes == 7 * DAY -> "일주일 전"
        minutes % DAY == 0 -> if (minutes == DAY) "하루 전" else "${minutes / DAY}일 전"
        minutes % 60 == 0 -> "${minutes / 60}시간 전"
        else -> "${minutes}분 전"
    }
    return if (allDay) "$before 오전 9시" else before
}

data class Reminder(val event: Event, val at: Instant)

fun Event.reminderTimes(zone: ZoneId): List<Reminder> {
    if (deleted) return emptyList()
    val start = date.atTime(if (allDay) AllDayBase else startTime ?: AllDayBase).atZone(zone).toInstant()
    return reminders.distinct().map { Reminder(this, start.minus(Duration.ofMinutes(it.toLong()))) }
}

/** 지난번 확인 뒤로 울릴 때가 된 알림. 이미 지난 시각으로 새로 맞춘 알림과 하루 넘게 놓친 알림은 뺀다. */
fun dueReminders(events: List<Event>, since: Instant, now: Instant, zone: ZoneId): List<Reminder> =
    events.flatMap { it.reminderTimes(zone) }
        .filter { it.at > since && it.at <= now && it.at >= it.event.updatedAt && it.at >= now.minus(Duration.ofDays(1)) }
        .sortedBy { it.at }

fun nextReminder(events: List<Event>, now: Instant, zone: ZoneId): Instant? =
    events.flatMap { it.reminderTimes(zone) }.map { it.at }.filter { it > now }.minOrNull()
