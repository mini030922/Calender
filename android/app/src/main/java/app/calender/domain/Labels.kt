package app.calender.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

val WEEKDAYS = listOf("일", "월", "화", "수", "목", "금", "토")

fun DayOfWeek.short() = WEEKDAYS[value % 7]
fun DayOfWeek.long() = short() + "요일"

fun LocalTime.label(is24: Boolean): String {
    val mm = minute.toString().padStart(2, '0')
    if (is24) return "${hour.toString().padStart(2, '0')}:$mm"
    return "${if (hour < 12) "오전" else "오후"} ${(hour + 11) % 12 + 1}:$mm"
}

fun LocalDate.short() = "${monthValue}월 ${dayOfMonth}일"

fun relativeDay(day: LocalDate, today: LocalDate): String? = when (ChronoUnit.DAYS.between(today, day)) {
    0L -> "오늘"; 1L -> "내일"; -1L -> "어제"; else -> null
}

fun Event.titleOrDefault() = title.ifBlank { "제목 없음" }

/** 목록에서 그날 기준으로 보여 줄 시각. first는 크게, second는 작게 쓴다. */
fun Event.timeOn(day: LocalDate, is24: Boolean): Pair<String, String?> = when {
    allDay -> "종일" to if (isMultiDay) "${endDate.short()}까지" else null
    !isMultiDay -> (startTime?.label(is24) ?: "") to endTime?.takeIf { it != startTime }?.label(is24)
    day == date -> (startTime?.label(is24) ?: "") to "${endDate.short()}까지"
    day == lastVisibleDay && endDate == day -> "계속" to "${endTime?.label(is24)}까지"
    else -> "계속" to "${endDate.short()}까지"
}
