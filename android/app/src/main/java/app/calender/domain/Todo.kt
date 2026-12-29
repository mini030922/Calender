package app.calender.domain

import java.time.Instant
import java.time.LocalDate

/** 체크하는 할 일. date가 있으면 그날의 할 일, 없으면 공용이다. 공용만 종료 날짜를 가질 수 있다. */
data class Todo(
    val id: String,
    val title: String,
    val date: LocalDate? = null,
    val dueDate: LocalDate? = null,
    val done: Boolean = false,
    val doneAt: Instant? = null,
    val createdAt: Instant = Instant.EPOCH,
    val deleted: Boolean = false,
) {
    val shared: Boolean get() = date == null
}

/** 끝내지 않은 것이 위, 끝낸 것은 맨 아래. */
private val TodoOrder = compareBy<Todo>({ it.done }, { it.date ?: it.dueDate ?: LocalDate.MAX }, { it.shared }, { it.createdAt }, { it.id })

/** 오늘 볼 목록. 지난 날짜의 끝내지 않은 할 일은 남고, 끝낸 할 일은 그 날짜나 종료 날짜까지 보인다. */
fun List<Todo>.forToday(today: LocalDate): List<Todo> = filter { t ->
    when {
        t.deleted -> false
        t.date == null -> !(t.done && t.dueDate != null && t.dueDate < today)
        else -> t.date == today || (t.date < today && !t.done)
    }
}.sortedWith(TodoOrder)

fun List<Todo>.upcoming(today: LocalDate): List<Todo> = filter { !it.deleted && it.date != null && it.date > today }.sortedWith(TodoOrder)

/** 달력에서 고른 날짜의 할 일. 그날이 종료 날짜인 공용도 함께 보여 준다. */
@JvmName("todosOn")
fun List<Todo>.on(day: LocalDate): List<Todo> = filter { !it.deleted && (it.date == day || it.dueDate == day) }.sortedWith(TodoOrder)

/** 끝내지 않은 공용이 그날 끝나는지. 화면에서 빨간색으로 알린다. */
fun Todo.endsOn(day: LocalDate): Boolean = !done && shared && dueDate == day

/** day는 지금 보고 있는 날짜. */
fun Todo.label(today: LocalDate, day: LocalDate = today): String =
    if (endsOn(day)) { if (day == today) "오늘 종료" else "이날 종료" }
    else if (date == null) "공용" + (dueDate?.let { " ~${it.short()}" } ?: "") else relativeDay(date, today) ?: date.short()

fun Todo.overdue(today: LocalDate): Boolean = !done && (date ?: dueDate)?.let { it < today } == true
