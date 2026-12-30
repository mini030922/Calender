package app.calender.sync

import androidx.room.withTransaction
import app.calender.data.CalendarDb
import app.calender.data.RepeatEntity
import app.calender.data.recordOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.YearMonth

/** 파일 하나에 모두 들어 있는 종류. */
private const val TODO_FILE = "todos"
private const val REPEAT_FILE = "repeats"
private fun path(name: String) = "data/$name.json"

/** 받기, 병합, 올리기를 한 번 수행한다. 순서는 SPEC.md 5절을 따른다. */
class Syncer(private val db: CalendarDb, private val now: () -> Instant = Instant::now) {
    class Outcome(val changed: Boolean, val blocked: Set<String>)

    private val lock = Mutex()
    private val dao get() = db.sync()
    private var latest: Snapshot? = null

    /** 저장소가 바뀌었을 때. */
    suspend fun reset() = lock.withLock {
        latest = null
        db.withTransaction { dao.clearBase(); dao.clearFiles() }
    }

    suspend fun sync(remote: RemoteStore, centers: Collection<YearMonth>): Outcome = lock.withLock {
        repeat(3) {
            try {
                return@withLock attempt(remote, centers)
            } catch (e: RemoteError.Moved) {
                latest = null
            }
        }
        throw RemoteError.Moved()
    }

    private suspend fun attempt(remote: RemoteStore, centers: Collection<YearMonth>): Outcome {
        val head = remote.head()
        val snapshot = latest?.takeIf { it.commit == head } ?: remote.snapshot(head).also { latest = it }

        val events = dao.events()
        val todos = dao.todos()
        val repeats = dao.repeats()
        val repeatBase = dao.base(Kind.REPEATS.array).map { Json.parseToJsonElement(it.json).jsonObject }
        val eventBase = dao.base(Kind.EVENTS.array).map { Json.parseToJsonElement(it.json).jsonObject }
        val todoBase = dao.base(Kind.TODOS.array).map { Json.parseToJsonElement(it.json).jsonObject }
        val baseMonths = eventBase.associate { it.str("id") to it.str("date")!!.take(7) }
        val changedMonths = events.filter { it.dirty }.flatMap { listOfNotNull(it.date.take(7), baseMonths[it.id]) }.map(YearMonth::parse)

        val months = syncMonths(centers + changedMonths).mapTo(sortedSetOf(), YearMonth::toString)
        val files = HashMap<String, JsonObject?>()
        for (m in months) files[m] = load(remote, snapshot, m)
        val eventRecords = events.map { it.toRecord() }
        var eventMerge = merge(Kind.EVENTS, now(), eventBase, eventRecords, files)
        // 범위 밖으로 옮겨 간 일정은 그 달을 받아 다시 병합한다.
        while (true) {
            val more = eventMerge.need - files.keys
            if (more.isEmpty()) break
            for (m in more) files[m] = load(remote, snapshot, m)
            eventMerge = merge(Kind.EVENTS, now(), eventBase, eventRecords, files)
        }
        val todoMerge = merge(Kind.TODOS, now(), todoBase, todos.map { it.toRecord() }, mapOf(TODO_FILE to load(remote, snapshot, TODO_FILE)))
        val repeatMerge = merge(Kind.REPEATS, now(), repeatBase, repeats.map(::recordOf), mapOf(REPEAT_FILE to load(remote, snapshot, REPEAT_FILE)))

        val upload = eventMerge.push.map { (m, f) -> path(m) to Kind.EVENTS.serialize(f) }.toMap() +
            todoMerge.push.map { (m, f) -> path(m) to Kind.TODOS.serialize(f) } +
            repeatMerge.push.map { (m, f) -> path(m) to Kind.REPEATS.serialize(f) }
        if (upload.isNotEmpty()) {
            val after = remote.commit(snapshot, upload, "일정 동기화")
            latest = after
            withContext(NonCancellable) { dao.putFiles(upload.mapNotNull { (p, c) -> after.files[p]?.let { FileEntity(p, it, c) } }) }
        }

        var changed = false
        withContext(NonCancellable) {
            db.withTransaction {
                val eventsNow = dao.events().associateBy { it.id }
                val eventsThen = events.associateBy { it.id }
                val putEvents = eventMerge.local.filter { (id, _) -> id !in eventMerge.held && eventsNow[id] == eventsThen[id] }
                    .map { (_, r) -> r.toEvent() }.filter { it != eventsNow[it.id] }
                dao.putEvents(putEvents)
                val dropEvents = eventsThen.keys.filter { it !in eventMerge.local && eventsNow[it] == eventsThen[it] }
                dropEvents.forEach { dao.dropEvent(it) }

                val todosNow = dao.todos().associateBy { it.id }
                val todosThen = todos.associateBy { it.id }
                val putTodos = todoMerge.local.filter { (id, _) -> id !in todoMerge.held && todosNow[id] == todosThen[id] }
                    .map { (_, r) -> r.toTodo() }.filter { it != todosNow[it.id] }
                dao.putTodos(putTodos)
                val dropTodos = todosThen.keys.filter { it !in todoMerge.local && todosNow[it] == todosThen[it] }
                dropTodos.forEach { dao.dropTodo(it) }

                val repeatsNow = dao.repeats().associateBy { it.id }
                val repeatsThen = repeats.associateBy { it.id }
                val putRepeats = repeatMerge.local.filter { (id, r) ->
                    val row = repeatsNow[id]
                    id !in repeatMerge.held && row == repeatsThen[id] && (row == null || row.dirty || recordOf(row) != r)
                }.map { (id, r) -> RepeatEntity(id, r.toString(), r["deleted"] == JsonPrimitive(true), dirty = false) }
                dao.putRepeats(putRepeats)
                val dropRepeats = repeatsThen.keys.filter { it !in repeatMerge.local && repeatsNow[it] == repeatsThen[it] }
                dropRepeats.forEach { dao.dropRepeat(it) }

                saveBase(Kind.REPEATS, repeatBase, repeatMerge) { it }
                saveBase(Kind.EVENTS, eventBase, eventMerge) { it.toEvent().toRecord() }
                saveBase(Kind.TODOS, todoBase, todoMerge) { it.toTodo().toRecord() }
                saveConflicts(eventMerge, todoMerge, repeatMerge)
                changed = putEvents.isNotEmpty() || dropEvents.isNotEmpty() || putTodos.isNotEmpty() || dropTodos.isNotEmpty() || putRepeats.isNotEmpty() || dropRepeats.isNotEmpty()
            }
        }
        return Outcome(changed, eventMerge.blocked + todoMerge.blocked + repeatMerge.blocked)
    }

    private suspend fun saveBase(kind: Kind, old: List<Rec>, merged: MergeResult, clean: (Rec) -> Rec) {
        val before = old.associateBy { it.str("id")!! }
        dao.putBase(merged.local.filterKeys { it !in merged.held }.mapValues { clean(it.value) }.filter { (id, r) -> before[id] != r }.map { (id, r) -> BaseEntity(kind.array, id, r.toString()) })
        before.keys.filter { it !in merged.local }.forEach { dao.dropBase(kind.array, it) }
    }

    private suspend fun saveConflicts(vararg merges: MergeResult) {
        val at = now().toString()
        val rows = merges.flatMap { m -> m.conflicts.map { c -> ConflictEntity(at = at, title = m.local[c.id]?.str("title").orEmpty(), field = c.field, kept = c.kept, lost = c.lost.toString()) } }
        if (rows.isEmpty()) return
        dao.log(rows)
        dao.trimLog()
    }

    /** 없는 파일은 null. 읽을 수 없는 파일은 건드리지 않도록 더 높은 버전으로 취급한다. */
    private suspend fun load(remote: RemoteStore, snapshot: Snapshot, name: String): JsonObject? {
        val sha = snapshot.files[path(name)] ?: return null
        val content = dao.file(path(name))?.takeIf { it.sha == sha }?.content
            ?: remote.read(sha).also { dao.putFiles(listOf(FileEntity(path(name), sha, it))) }
        return runCatching { Json.parseToJsonElement(content).jsonObject.also(::check) }.getOrElse { JsonObject(mapOf("schemaVersion" to JsonPrimitive(Int.MAX_VALUE))) }
    }

    /** 필수 값이 빠진 기록이 하나라도 있으면 파일 전체를 읽지 않는다. */
    private fun check(file: JsonObject) {
        val version = (file.getValue("schemaVersion") as JsonPrimitive).content.toInt()
        if (version > SCHEMA_VERSION) return
        for (kind in Kind.entries) (file[kind.array] as? kotlinx.serialization.json.JsonArray)?.forEach {
            val r = kind.normalize(it.jsonObject)
            requireNotNull(r.str("id"))
            if (kind == Kind.REPEATS) r.toSeries()
            if (kind == Kind.EVENTS) { YearMonth.parse(kind.fileOf(r)); java.time.LocalDate.parse(r.str("date")); java.time.LocalDate.parse(r.str("endDate")) }
        }
        require(Kind.entries.any { it.array in file })
    }
}
