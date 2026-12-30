package app.calender.sync

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.time.Duration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/*
 * shared/schema.md 5절의 병합 규칙. shared/reference/calendar_ref.py와 같은 순서로 옮겼고,
 * shared/test-vectors를 모두 통과해야 한다. 규칙을 바꾸려면 그쪽을 먼저 고친다.
 */

typealias Rec = JsonObject

const val SCHEMA_VERSION = 1
private val Purge: Duration = Duration.ofDays(90)
private val Stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

internal fun Rec.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private val Rec.id get() = str("id")!!
private val Rec.updated get() = str("updatedAt")!!
private val Rec.deleted get() = this["deleted"] == JsonPrimitive(true)
private fun Rec.with(vararg pairs: Pair<String, JsonElement>) = JsonObject(this + pairs)
private fun Rec.without(key: String) = JsonObject(this - key)

/** 일정, 리마인더, 반복 일정은 묶음과 파일 나누는 방법만 다르다. sets는 양쪽에서 넣고 뺀 것을 모두 반영하는 목록 필드다. */
enum class Kind(val array: String, val groups: List<Pair<String, List<String>>>, val keyOrder: List<String>, val sets: Set<String> = emptySet()) {
    EVENTS(
        "events", listOf("time" to listOf("date", "endDate", "startTime", "endTime", "allDay")),
        listOf("id", "title", "date", "endDate", "startTime", "endTime", "allDay", "note", "createdAt", "updatedAt", "deleted", "movedTo"),
    ),
    TODOS(
        "todos", listOf("when" to listOf("date", "dueDate"), "done" to listOf("done", "doneAt")),
        listOf("id", "title", "date", "dueDate", "done", "doneAt", "createdAt", "updatedAt", "deleted"),
    ),
    REPEATS(
        "repeats", listOf("time" to listOf("date", "endDate", "startTime", "endTime", "allDay", "freq", "every", "weekdays")),
        listOf("id", "title", "date", "endDate", "startTime", "endTime", "allDay", "freq", "every", "weekdays", "until", "skip", "note", "createdAt", "updatedAt", "deleted"),
        setOf("skip"),
    );

    val special: Set<String> = groups.flatMap { it.second }.toSet() + setOf("id", "createdAt", "updatedAt", "deleted", "movedTo")

    fun fileOf(rec: Rec): String = if (this == EVENTS) rec.str("date")!!.take(7) else array

    val order: Comparator<Rec> =
        if (name == "EVENTS") compareBy({ it.str("date") }, { it.str("startTime") ?: "" }, { it.str("id") })
        else compareBy({ it.str("createdAt") }, { it.str("id") })

    fun normalize(rec: Rec): Rec {
        val out = LinkedHashMap(rec)
        if (this != TODOS && "endDate" !in out) out["endDate"] = out.getValue("date")
        for (k in listOf("createdAt", "updatedAt")) out[k] = JsonPrimitive(Stamp.format(Instant.parse(rec.str(k)!!)))
        return JsonObject(out)
    }

    fun ordered(rec: Rec): Rec = JsonObject(
        LinkedHashMap<String, JsonElement>().apply {
            keyOrder.forEach { k -> rec[k]?.let { put(k, it) } }
            rec.keys.sorted().forEach { k -> if (k !in this) put(k, rec.getValue(k)) }
        },
    )

    fun serialize(file: JsonObject): String {
        val out = LinkedHashMap<String, JsonElement>()
        for (k in listOf("schemaVersion", "month")) file[k]?.let { out[k] = it }
        file.keys.sorted().forEach { k -> if (k != array && k !in out) out[k] = file.getValue(k) }
        out[array] = JsonArray((file.getValue(array) as JsonArray).map { it as JsonObject }.sortedWith(order).map(::ordered))
        return StringBuilder().also { write(JsonObject(out), 0, it) }.append('\n').toString()
    }
}

private fun quote(text: String, out: StringBuilder) {
    out.append('"')
    for (c in text) when {
        c == '"' -> out.append("\\\"")
        c == '\\' -> out.append("\\\\")
        c == '\n' -> out.append("\\n")
        c == '\r' -> out.append("\\r")
        c == '\t' -> out.append("\\t")
        c == '\b' -> out.append("\\b")
        c == '\u000C' -> out.append("\\f")
        c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
        else -> out.append(c)
    }
    out.append('"')
}

/** 들여쓰기 2칸. 두 앱과 참조 구현의 출력이 바이트까지 같아야 한다. */
private fun write(e: JsonElement, depth: Int, out: StringBuilder) {
    fun line(d: Int) { out.append('\n'); repeat(d) { out.append("  ") } }
    when (e) {
        is JsonObject -> if (e.isEmpty()) out.append("{}") else {
            out.append('{')
            e.entries.forEachIndexed { i, (k, v) ->
                if (i > 0) out.append(',')
                line(depth + 1); quote(k, out); out.append(": "); write(v, depth + 1, out)
            }
            line(depth); out.append('}')
        }
        is JsonArray -> if (e.isEmpty()) out.append("[]") else {
            out.append('[')
            e.forEachIndexed { i, v -> if (i > 0) out.append(','); line(depth + 1); write(v, depth + 1, out) }
            line(depth); out.append(']')
        }
        is JsonPrimitive -> if (e.isString) quote(e.content, out) else out.append(e.content)
    }
}

/** 끝까지 같은 값일 때 순서를 정하는 용도. */
private fun canon(e: JsonElement): String = when (e) {
    is JsonObject -> e.keys.sorted().joinToString(", ", "{", "}") { k -> buildString { quote(k, this) } + ": " + canon(e.getValue(k)) }
    is JsonArray -> e.joinToString(", ", "[", "]", transform = ::canon)
    is JsonPrimitive -> if (e.isString) buildString { quote(e.content, this) } else e.content
}

private fun content(r: Rec): Map<String, JsonElement> = r - setOf("updatedAt", "movedTo")
private fun same(a: Rec, b: Rec) = content(a) == content(b)

private val Freshest: Comparator<Rec> = compareBy({ it.updated }, { !it.deleted }, { it.str("date") ?: "" }, { canon(it) })
private fun collapse(copies: List<Rec>): Rec = copies.maxWith(Freshest)

data class Conflict(val id: String, val field: String, val kept: String, val lost: JsonElement)

class MergeResult(
    val local: Map<String, Rec>, val push: Map<String, JsonObject>, val conflicts: List<Conflict>,
    val held: Set<String>, val need: Set<String>, val blocked: Set<String>,
)

private class Merger(private val kind: Kind) {
    val conflicts = mutableListOf<Conflict>()

    private fun conflict(id: String, field: String, localWins: Boolean, l: JsonElement, r: JsonElement) {
        conflicts += Conflict(id, field, if (localWins) "local" else "remote", if (localWins) r else l)
    }

    private fun stamp(out: Rec, l: Rec, r: Rec): Rec = when {
        same(out, r) -> r
        same(out, l) && l.updated > r.updated -> l
        else -> out.with("updatedAt" to JsonPrimitive(Stamp.format(Instant.parse(maxOf(l.updated, r.updated)).plusMillis(1))))
    }

    private fun fields(b: Rec, l: Rec, r: Rec): Rec {
        val localLater = l.updated > r.updated
        val out = LinkedHashMap<String, JsonElement>()
        out["id"] = r.getValue("id")
        val singles = (b.keys + l.keys + r.keys - kind.special).sorted().map { it to listOf(it) }
        for ((name, keys) in kind.groups + singles) {
            if (name in kind.sets) {
                fun items(e: Rec) = (e[name] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }.toSet()
                val sb = items(b); val sl = items(l); val sr = items(r)
                out[name] = JsonArray((sb + sl + sr).filter { it !in sb || it in sl && it in sr }.sorted().map(::JsonPrimitive))
                continue
            }
            fun pick(e: Rec) = JsonObject(keys.mapNotNull { k -> e[k]?.let { k to it } }.toMap())
            val vb = pick(b); val vl = pick(l); val vr = pick(r)
            out += when {
                vl == vr || vl == vb -> vr
                vr == vb -> vl
                else -> { conflict(r.id, name, localLater, vl, vr); if (localLater) vl else vr }
            }
        }
        out["createdAt"] = JsonPrimitive(minOf(l.str("createdAt")!!, r.str("createdAt")!!))
        out["deleted"] = JsonPrimitive(false)
        return JsonObject(out)
    }

    /** b는 마지막 동기화 때의 사본, l은 로컬, r은 원격. */
    fun record(b: Rec?, local: Rec?, r: Rec?): Rec? {
        val l = local ?: b ?: return r
        if (r == null) {
            if (b == null) return if (l.deleted) null else l
            if (same(l, b) || l.deleted) return null
            conflicts += Conflict(l.id, "deleted", "local", JsonNull)
            return l
        }
        if (same(l, r)) return r
        val localWins = compareValuesBy(l, r, { it.updated }, { it.deleted }) > 0
        if (b == null) { conflict(r.id, "record", localWins, l, r); return if (localWins) l else r }
        if (same(l, b)) return r
        if (same(r, b)) return stamp(l, l, r)
        if (l.deleted || r.deleted) {
            if (l.deleted != r.deleted) conflict(r.id, "deleted", localWins, l, r)
            return if (localWins) l else r
        }
        return stamp(fields(b, l, r), l, r)
    }
}

/** remote에서 빠진 파일은 아직 받지 않은 것, null은 저장소에 없는 것이다. */
fun merge(kind: Kind, now: Instant, baseList: List<Rec>, localList: List<Rec>, remote: Map<String, JsonObject?>): MergeResult {
    val base = baseList.map(kind::normalize).associateBy { it.id }
    val local = localList.map(kind::normalize).associateBy { it.id }
    val baseFiles = base.values.mapTo(HashSet(), kind::fileOf)
    val blocked = sortedSetOf<String>()
    val fetched = sortedMapOf<String, JsonObject>()
    val files = sortedMapOf<String, LinkedHashMap<String, Rec>>()
    for ((name, file) in remote) {
        if (file == null && name in baseFiles || file != null && ((file["schemaVersion"] as? JsonPrimitive)?.intOrNull ?: Int.MAX_VALUE) > SCHEMA_VERSION) {
            blocked += name
            continue
        }
        fetched[name] = file ?: JsonObject(
            buildMap {
                put("schemaVersion", JsonPrimitive(SCHEMA_VERSION))
                if (kind == Kind.EVENTS) put("month", JsonPrimitive(name))
                put(kind.array, JsonArray(emptyList()))
            },
        )
        files[name] = (fetched.getValue(name).getValue(kind.array) as JsonArray).map { kind.normalize(it as JsonObject) }
            .groupBy { it.id }.mapValuesTo(LinkedHashMap()) { collapse(it.value) }
    }
    val before = files.mapValues { LinkedHashMap(it.value) }

    val merger = Merger(kind)
    val result = sortedMapOf<String, Rec>()
    val need = sortedSetOf<String>()
    val held = sortedSetOf<String>()
    for (id in (base.keys + local.keys + files.values.flatMap { it.keys }).toSortedSet()) {
        val b = base[id]
        val l = local[id] ?: b
        val r = files.values.mapNotNull { it[id] }.ifEmpty { null }?.let(::collapse)
        val changed = l != null && (b == null || !same(l, b))
        val newer = r != null && b != null && r.updated > b.updated
        val wanted = listOfNotNull(l, b).mapTo(HashSet(), kind::fileOf)
        r?.str("movedTo")?.let { wanted += it }
        val missing = wanted - fetched.keys
        if (missing.isNotEmpty()) {
            if (l != null) {
                result[id] = l
                if (changed || newer) { held += id; need += missing - blocked }
            }
            continue
        }
        var w = merger.record(b, l, r) ?: continue
        if (!w.deleted) w = w.without("movedTo")
        result[id] = w
        val target = kind.fileOf(w)
        val targetFile = files.getValue(target)
        if (targetFile[id] != w) targetFile[id] = w
        for ((name, file) in files) {
            val old = file[id] ?: continue
            if (name == target || old.deleted) continue
            val gone = old.with("deleted" to JsonPrimitive(true), "updatedAt" to w.getValue("updatedAt"))
            file[id] = if (w.deleted) gone else gone.with("movedTo" to JsonPrimitive(target))
        }
    }

    val limit = Stamp.format(now.minus(Purge))
    val push = sortedMapOf<String, JsonObject>()
    for ((name, file) in files) {
        if (file == before.getValue(name)) continue
        for (id in file.keys.toList()) {
            val e = file.getValue(id)
            if (!e.deleted || e.updated > limit || before.getValue(name)[id] != e) continue
            file -= id
            if (result[id]?.let { it.deleted && kind.fileOf(it) == name } == true) result -= id
        }
        push[name] = fetched.getValue(name).with(kind.array to JsonArray(file.values.sortedWith(kind.order).map(kind::ordered)))
    }
    return MergeResult(result, push, merger.conflicts, held, need, blocked)
}

/** 기준 달마다 앞뒤 6개월을 합친 범위. */
fun syncMonths(centers: Collection<YearMonth>): Set<YearMonth> =
    centers.flatMapTo(sortedSetOf()) { c -> (-6L..6L).map(c::plusMonths) }
