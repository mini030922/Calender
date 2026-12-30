package app.calender.data

import app.calender.domain.Event
import app.calender.domain.Scope
import app.calender.domain.editRepeat
import app.calender.domain.occurrences
import app.calender.domain.snapped
import app.calender.sync.seriesRecord
import app.calender.sync.str
import app.calender.sync.toSeries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

class EventRepository(
    private val dao: EventDao,
    private val now: () -> Instant = Instant::now,
    private val onChanged: suspend () -> Unit = {},
) {
    fun all(): Flow<List<Event>> = dao.live().map { rows -> rows.map(EventEntity::toEvent) }

    fun between(from: LocalDate, to: LocalDate): Flow<List<Event>> =
        combine(dao.between(from.toString(), to.toString()), series()) { rows, series -> rows.map(EventEntity::toEvent) + series.flatMap { it.occurrences(from, to) } }

    /** 저장된 반복 일정. 날짜별 회차는 occurrences로 푼다. */
    fun series(): Flow<List<Event>> = dao.liveRepeats().map { rows -> rows.map(::toSeries) }

    suspend fun withReminders(): List<Event> {
        val today = now().atZone(ZoneId.systemDefault()).toLocalDate()
        return dao.withReminders().map(EventEntity::toEvent) +
            series().first().filter { it.reminders.isNotEmpty() }.flatMap { it.occurrences(today.minusDays(2), today.plusDays(40)) }
    }

    suspend fun save(event: Event) { write(event); onChanged() }

    /**
     * 화면에서 고치거나(edited) 지운(null) 일정을 저장한다. scope는 반복 일정의 회차일 때만 쓴다.
     * 돌려주는 함수를 부르면 바꾸기 전으로 되돌린다.
     */
    suspend fun edit(original: Event, edited: Event?, scope: Scope = Scope.ONE): suspend () -> Unit {
        val fresh = UUID.randomUUID().toString()
        val series = original.seriesId?.let { dao.findRepeat(it) }?.takeIf { !it.deleted }?.let(::toSeries)
        val list = when {
            series != null -> editRepeat(series, original.date, edited, scope, fresh)
            original.seriesId != null -> listOfNotNull(edited?.copy(id = fresh, seriesId = null, repeat = null))
            edited == null -> listOf(original.copy(deleted = true))
            edited.repeat == null -> listOf(edited)
            // 일반 일정을 반복으로 바꾸면 파일이 달라지므로 지우고 새로 만든다.
            dao.find(original.id) != null -> listOf(original.copy(deleted = true), edited.copy(id = fresh).snapped())
            else -> listOf(edited.snapped())
        }
        val before = list.map { e ->
            val old = if (e.repeat == null) dao.find(e.id)?.toEvent() else dao.findRepeat(e.id)?.let(::toSeries)
            old ?: e.copy(deleted = true)
        }
        list.forEach { write(it) }
        onChanged()
        return { before.forEach { write(it) }; onChanged() }
    }

    private suspend fun write(event: Event) {
        if (event.repeat == null) return writeSingle(event)
        val old = dao.findRepeat(event.id)?.let(::recordOf)
        val record = seriesRecord(event, old, nextStamp(old?.str("updatedAt"), now()))
        dao.putRepeat(RepeatEntity(event.id, record.toString(), event.deleted, dirty = true))
    }

    private suspend fun writeSingle(event: Event) = write(event.id) { old, stamp ->
        EventEntity(
            id = event.id,
            title = event.title.trim(),
            date = event.date.toString(),
            endDate = event.endDate.toString(),
            startTime = event.startTime?.format(TIME),
            endTime = event.endTime?.format(TIME),
            allDay = event.allDay,
            note = event.note.trim(),
            createdAt = old?.createdAt ?: stamp,
            updatedAt = stamp,
            deleted = event.deleted,
            extraJson = old?.extraJson,
            color = event.color,
            reminders = event.reminders.distinct().sorted().joinToString(",").ifEmpty { null },
        )
    }

    private suspend fun write(id: String, build: (EventEntity?, String) -> EventEntity) {
        val old = dao.find(id)
        dao.put(build(old, nextStamp(old?.updatedAt, now())))
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

internal fun recordOf(row: RepeatEntity) = Json.parseToJsonElement(row.json).jsonObject
private fun toSeries(row: RepeatEntity) = recordOf(row).toSeries()

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** max(현재 시각, 이전 updatedAt + 1ms). 기기 시계가 뒤로 가도 값이 줄지 않는다. */
internal fun nextStamp(previous: String?, now: Instant): String {
    val current = now.truncatedTo(ChronoUnit.MILLIS)
    val floor = previous?.let { Instant.parse(it).plusMillis(1) } ?: current
    return STAMP.format(maxOf(current, floor))
}
