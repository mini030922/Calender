package app.calender.sync

import app.calender.data.EventEntity
import app.calender.data.toEvent as toDomain
import app.calender.domain.Event
import app.calender.domain.Repeat
import app.calender.data.TodoEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun text(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull
private fun extras(json: String?): Map<String, JsonElement> = json?.let { Json.parseToJsonElement(it).jsonObject }.orEmpty()
private fun Rec.extra(known: Set<String>): String? = (this - known).ifEmpty { null }?.let { JsonObject(it).toString() }
private fun Rec.flag(key: String) = this[key] == JsonPrimitive(true)

private val EventKeys = setOf("id", "title", "date", "endDate", "startTime", "endTime", "allDay", "note", "createdAt", "updatedAt", "deleted")
private val TodoKeys = setOf("id", "title", "date", "dueDate", "done", "doneAt", "createdAt", "updatedAt", "deleted")

fun EventEntity.toRecord(): Rec = JsonObject(
    extras(extraJson) + buildMap {
        put("id", text(id)); put("title", text(title)); put("date", text(date)); put("endDate", text(endDate))
        put("startTime", text(startTime)); put("endTime", text(endTime)); put("allDay", JsonPrimitive(allDay)); put("note", text(note))
        put("createdAt", text(createdAt)); put("updatedAt", text(updatedAt)); put("deleted", JsonPrimitive(deleted))
        // 기본값이면 쓰지 않는다
        color?.let { put("color", JsonPrimitive(it)) }
        reminders?.let { list -> put("reminders", JsonArray(list.split(',').mapNotNull(String::toIntOrNull).map(::JsonPrimitive))) }
    },
)

fun Rec.toEvent(): EventEntity {
    // 형식이 다른 값은 모르는 필드로 두어 그대로 돌려준다.
    val color = (this["color"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val reminders = (this["reminders"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull }?.takeIf { it.isNotEmpty() && null !in it }
    val known = EventKeys + listOfNotNull("color".takeIf { color != null }, "reminders".takeIf { reminders != null })
    return EventEntity(
        id = str("id")!!, title = str("title").orEmpty(), date = str("date")!!, endDate = str("endDate") ?: str("date")!!,
        startTime = str("startTime"), endTime = str("endTime"), allDay = flag("allDay") || str("startTime") == null, note = str("note").orEmpty(),
        createdAt = str("createdAt")!!, updatedAt = str("updatedAt")!!, deleted = flag("deleted"),
        extraJson = extra(known), dirty = false, color = color, reminders = reminders?.joinToString(","),
    )
}

fun TodoEntity.toRecord(): Rec = JsonObject(
    extras(extraJson) + mapOf(
        "id" to text(id), "title" to text(title), "date" to text(date), "dueDate" to text(dueDate),
        "done" to JsonPrimitive(done), "doneAt" to text(doneAt),
        "createdAt" to text(createdAt), "updatedAt" to text(updatedAt), "deleted" to JsonPrimitive(deleted),
    ),
)

fun Rec.toTodo() = TodoEntity(
    id = str("id")!!, title = str("title").orEmpty(), date = str("date"), dueDate = str("dueDate"), done = flag("done"), doneAt = str("doneAt"),
    createdAt = str("createdAt")!!, updatedAt = str("updatedAt")!!, deleted = flag("deleted"), extraJson = extra(TodoKeys), dirty = false,
)

private val HourMinute: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** 반복 일정 기록. 규칙이 빠졌거나 형식이 다르면 예외를 던진다. */
fun Rec.toSeries(): Event = toEvent().toDomain().copy(
    repeat = Repeat(
        requireNotNull(str("freq")), getValue("every").jsonPrimitive.int, getValue("weekdays").jsonArray.map { it.jsonPrimitive.int },
        str("until")?.let(LocalDate::parse), getValue("skip").jsonArray.map { LocalDate.parse(it.jsonPrimitive.content) },
    ),
)

/** 모르는 필드는 이전 기록에서 이어받는다. */
fun seriesRecord(e: Event, old: Rec?, stamp: String): Rec {
    val r = e.repeat!!
    val times = e.reminders.distinct().sorted()
    return JsonObject(
        old.orEmpty() - setOf("color", "reminders") + buildMap {
            put("id", text(e.id)); put("title", text(e.title.trim())); put("date", text(e.date.toString())); put("endDate", text(e.endDate.toString()))
            put("startTime", text(e.startTime?.format(HourMinute))); put("endTime", text(e.endTime?.format(HourMinute))); put("allDay", JsonPrimitive(e.allDay))
            put("freq", text(r.freq)); put("every", JsonPrimitive(r.every)); put("weekdays", JsonArray(r.weekdays.map(::JsonPrimitive)))
            put("until", text(r.until?.toString())); put("skip", JsonArray(r.skip.map { JsonPrimitive(it.toString()) })); put("note", text(e.note.trim()))
            put("createdAt", old?.get("createdAt") ?: text(stamp)); put("updatedAt", text(stamp)); put("deleted", JsonPrimitive(e.deleted))
            e.color?.let { put("color", JsonPrimitive(it)) }
            if (times.isNotEmpty()) put("reminders", JsonArray(times.map(::JsonPrimitive)))
        },
    )
}
