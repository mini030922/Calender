package app.calender.data

import app.calender.domain.Event
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class EventRepository(
    private val dao: EventDao,
    private val now: () -> Instant = Instant::now,
    private val onChanged: suspend () -> Unit = {},
) {
    fun all(): Flow<List<Event>> = dao.live().map { rows -> rows.map(EventEntity::toEvent) }

    fun between(from: LocalDate, to: LocalDate): Flow<List<Event>> =
        dao.between(from.toString(), to.toString()).map { rows -> rows.map(EventEntity::toEvent) }

    suspend fun withReminders(): List<Event> = dao.withReminders().map(EventEntity::toEvent)

    suspend fun save(event: Event) = write(event.id) { old, stamp ->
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
        dao.put(build(old, nextStamp(old?.updatedAt)))
        onChanged()
    }

    /** max(현재 시각, 이전 updatedAt + 1ms). 기기 시계가 뒤로 가도 값이 줄지 않는다. */
    private fun nextStamp(previous: String?): String {
        val current = now().truncatedTo(ChronoUnit.MILLIS)
        val floor = previous?.let { Instant.parse(it).plusMillis(1) } ?: current
        return STAMP.format(maxOf(current, floor))
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
    }
}
