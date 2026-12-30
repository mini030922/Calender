package app.calender.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** 화면과 위젯이 쓰는 일정. 저장 형식은 shared/schema.md를 따른다. */
data class Event(
    val id: String,
    val title: String,
    val date: LocalDate,
    val endDate: LocalDate = date,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val allDay: Boolean,
    val note: String = "",
    val deleted: Boolean = false,
    /** 색 이름. 없으면 기본색, 모르는 이름이면 기본색으로 보여 주되 값은 지키고 저장한다. */
    val color: String? = null,
    /** 시작 몇 분 전에 알릴지. 종일 일정은 시작 날짜 오전 9시를 기준으로 한다. */
    val reminders: List<Int> = emptyList(),
    val updatedAt: Instant = Instant.EPOCH,
    /** 반복 규칙. 저장된 반복 일정과 거기서 계산한 회차에 있다. */
    val repeat: Repeat? = null,
    /** 반복 일정의 한 회차면 원래 기록의 id. */
    val seriesId: String? = null,
) {
    /** 00:00에 끝나는 일정은 끝나는 날에 표시하지 않는다. */
    val lastVisibleDay: LocalDate
        get() = if (!allDay && endDate > date && endTime == LocalTime.MIDNIGHT) endDate.minusDays(1) else endDate

    val isMultiDay: Boolean get() = lastVisibleDay > date

    fun visibleOn(day: LocalDate) = !deleted && day >= date && day <= lastVisibleDay
}

/** 그날 목록 순서: 종일, 시작 시각, id. 전날부터 이어진 일정은 00:00으로 본다. */
fun List<Event>.on(day: LocalDate): List<Event> =
    filter { it.visibleOn(day) }.sortedWith(
        compareBy(
            { !it.allDay },
            { if (it.allDay || it.date != day) LocalTime.MIDNIGHT else it.startTime ?: LocalTime.MIDNIGHT },
            { it.id },
        ),
    )
