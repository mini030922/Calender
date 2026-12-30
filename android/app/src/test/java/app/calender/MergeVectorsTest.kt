package app.calender

import app.calender.data.toEvent as toDomain
import app.calender.domain.Event
import app.calender.domain.Scope
import app.calender.domain.editRepeat
import app.calender.domain.occurrences
import app.calender.sync.Kind
import app.calender.sync.toEvent
import app.calender.sync.toSeries
import app.calender.sync.merge
import app.calender.sync.syncMonths
import app.calender.sync.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** 두 앱이 함께 통과해야 하는 shared/test-vectors */
class MergeVectorsTest {
    private fun load(name: String) = Json.parseToJsonElement(File("../../shared/test-vectors/$name").readText())
    private fun strings(c: Collection<String>) = JsonArray(c.map(::JsonPrimitive))

    private fun run(kind: Kind, file: String) = load(file).jsonArray.map { it.jsonObject }.forEach { c ->
        val input = c.getValue("input").jsonObject
        val expected = c.getValue("expected").jsonObject
        val name = c.str("name")
        val out = merge(
            kind, Instant.parse(input.str("now")), input.getValue("base").jsonArray.map { it.jsonObject }, input.getValue("local").jsonArray.map { it.jsonObject },
            input.getValue("remote").jsonObject.mapValues { (_, f) -> if (f is JsonNull) null else f.jsonObject },
        )
        assertEquals("$name local", expected["local"], JsonArray(out.local.values.sortedWith(kind.order).map(kind::ordered)))
        assertEquals("$name push", expected["push"], JsonObject(out.push))
        assertEquals("$name held", expected["heldIds"], strings(out.held))
        assertEquals("$name need", expected["needMonths"], strings(out.need))
        assertEquals("$name blocked", expected["blockedMonths"], strings(out.blocked))
        assertEquals(
            "$name conflicts", expected.getValue("conflicts").jsonArray.map { x -> x.jsonObject.let { listOf(it.str("id"), it.str("field"), it.str("kept")) } },
            out.conflicts.sortedWith(compareBy({ it.id }, { it.field })).map { listOf(it.id, it.field, it.kept) },
        )
    }

    @Test fun events() = run(Kind.EVENTS, "merge.json")
    @Test fun todos() = run(Kind.TODOS, "merge-todos.json")

    @Test fun repeats() = run(Kind.REPEATS, "merge-repeats.json")

    private fun day(e: kotlinx.serialization.json.JsonElement?) = LocalDate.parse((e as JsonPrimitive).content)

    @Test fun occurrences() = load("repeat.json").jsonArray.map { it.jsonObject }.forEach { c ->
        val (from, to) = c.getValue("range").jsonArray.map(::day)
        val got = c.getValue("repeat").jsonObject.toSeries().occurrences(from, to).map { strings(listOf(it.id, it.date.toString(), it.endDate.toString())) }
        assertEquals(c.str("name"), c["expected"], JsonArray(got))
    }

    @Test fun repeatEdits() = load("repeat-edit.json").jsonArray.map { it.jsonObject }.forEach { c ->
        // 반복을 없앤 경우 freq가 null이라 일반 일정으로 읽는다.
        fun read(o: JsonObject): Event = if (o.str("freq") != null) o.toSeries() else o.toEvent().toDomain()
        fun show(e: Event) = e.copy(updatedAt = Instant.EPOCH)
        val edited = (c["edited"] as? JsonObject)?.let(::read)
        val expected = c.getValue("expected").jsonObject.let { x -> x.getValue("repeats").jsonArray + x.getValue("events").jsonArray }.map { show(read(it.jsonObject)) }
        val got = editRepeat(read(c.getValue("repeat").jsonObject), day(c["day"]), edited, Scope.valueOf(c.str("scope")!!.uppercase()), "new")
        assertEquals(c.str("name"), expected, got.map(::show))
    }

    @Test fun months() = load("sync-months.json").jsonArray.map { it.jsonObject }.forEach { c ->
        assertEquals(c["expected"], strings(syncMonths(c.getValue("centers").jsonArray.map { YearMonth.parse((it as JsonPrimitive).content) }).map { it.toString() }))
    }

    @Test fun serialize() {
        val c = load("serialize.json").jsonObject
        assertEquals(File("../../shared/test-vectors/${c.str("expectedFile")}").readText(), Kind.EVENTS.serialize(c.getValue("input").jsonObject))
    }
}
