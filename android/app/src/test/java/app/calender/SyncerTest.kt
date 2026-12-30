package app.calender

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.calender.data.CalendarDb
import app.calender.data.EventRepository
import app.calender.data.TodoRepository
import app.calender.domain.Event
import app.calender.domain.Todo
import app.calender.sync.RemoteError
import app.calender.sync.RemoteStore
import app.calender.sync.Snapshot
import app.calender.sync.Syncer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** GitHub 대신 쓰는 저장소. 커밋마다 식별자가 바뀐다. */
private class FakeStore : RemoteStore {
    val files = LinkedHashMap<String, String>()
    var commits = 1
    var reads = 0
    var beforeCommit: suspend () -> Unit = {}

    private fun sha(text: String) = text.hashCode().toString()
    override suspend fun head() = "c$commits"
    override suspend fun snapshot(commit: String) = Snapshot(commit, "t$commit", files.mapValues { sha(it.value) })
    override suspend fun read(sha: String) = files.values.first { sha(it) == sha }.also { reads++ }
    override suspend fun commit(base: Snapshot, files: Map<String, String>, message: String): Snapshot {
        beforeCommit()
        if (base.commit != head()) throw RemoteError.Moved()
        this.files += files
        commits++
        return snapshot(head())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SyncerTest {
    private val remote = FakeStore()
    private var clock = Instant.parse("2026-12-30T00:00:00Z")
    private val day = LocalDate.of(2026, 12, 30)
    private val here = setOf(YearMonth.of(2026, 12))

    private inner class Device {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CalendarDb::class.java).build()
        private val tick = { clock = clock.plusSeconds(1); clock }
        val events = EventRepository(db.events(), tick)
        val todos = TodoRepository(db.todos(), tick)
        private val syncer = Syncer(db) { clock }
        fun sync(centers: Set<YearMonth> = here) = runBlocking { syncer.sync(remote, centers) }
        fun all() = runBlocking { events.all().first() }.sortedBy { it.id }
        fun event(id: String) = all().first { it.id == id }
        fun save(e: Event) = runBlocking { events.save(e) }
        fun pending() = runBlocking { db.sync().pending().first() }
    }

    private fun event(id: String, title: String = id, date: LocalDate = day) =
        Event(id, title, date, date, LocalTime.of(14, 0), LocalTime.of(15, 0), false, color = "blue", reminders = listOf(10, 60))

    /** 오래전에 시작한 반복도 새 기기에 오고, 한 번 지운 것은 되돌릴 수 있다. */
    @Test fun repeatsShare() {
        val phone = Device(); val pc = Device()
        val from = LocalDate.of(2026, 12, 27); val to = LocalDate.of(2027, 1, 30)
        fun Device.list() = runBlocking { events.between(from, to).first() }.sortedBy { it.date }
        fun Device.days() = list().map { "${it.date.monthValue}/${it.date.dayOfMonth}" }
        fun Device.at(d: Int) = list().first { it.date == LocalDate.of(2027, 1, d) }
        val old = event("old", "수업", LocalDate.of(2025, 3, 5))
        phone.save(old)
        runBlocking { phone.events.edit(old, old.copy(repeat = app.calender.domain.Repeat("weekly", 1, listOf(3)))) }
        assertEquals(0, phone.all().size)
        phone.sync(); pc.sync()
        assertEquals(listOf("12/30", "1/6", "1/13", "1/20", "1/27"), pc.days())
        runBlocking { phone.events.edit(phone.at(6), null) }
        runBlocking { pc.at(13).let { pc.events.edit(it, it.copy(date = it.date.plusDays(1), endDate = it.date.plusDays(1))) } }
        phone.sync(); pc.sync(); phone.sync()
        assertEquals(listOf("12/30", "1/14", "1/20", "1/27"), phone.days()); assertEquals(phone.days(), pc.days())
        val undo = runBlocking { phone.events.edit(phone.at(20), null, app.calender.domain.Scope.AFTER) }
        assertEquals(listOf("12/30", "1/14"), phone.days())
        runBlocking { undo() }
        assertEquals(listOf("12/30", "1/14", "1/20", "1/27"), phone.days())
        phone.sync(); pc.sync()
        assertEquals(0, phone.pending() + pc.pending())
        val commits = remote.commits; phone.sync(); pc.sync(); assertEquals(commits, remote.commits)
    }

    @Test fun twoDevicesShareEverything() {
        val phone = Device(); val pc = Device()
        phone.save(event("a", "치과"))
        runBlocking { phone.todos.save(Todo("t", "장보기")) }
        assertEquals(2, phone.pending())
        phone.sync()
        assertEquals(0, phone.pending())
        assertEquals(setOf("data/2026-12.json", "data/todos.json"), remote.files.keys)
        assertTrue(pc.sync().changed)
        assertEquals(listOf(10, 60), pc.event("a").reminders)
        assertEquals("blue", pc.event("a").color)
        assertEquals("장보기", runBlocking { pc.todos.all().first() }.single().title)
        // 아무것도 바뀌지 않았으면 올리지도 다시 받지도 않는다
        val commits = remote.commits; val reads = remote.reads
        assertFalse(pc.sync().changed); assertFalse(phone.sync().changed)
        assertEquals(commits, remote.commits); assertEquals(reads, remote.reads)
    }

    @Test fun editsToDifferentFieldsBothSurvive() {
        val phone = Device(); val pc = Device()
        phone.save(event("a", "치과")); phone.sync(); pc.sync()
        phone.save(phone.event("a").copy(title = "치과 검진")); pc.save(pc.event("a").copy(note = "2층"))
        phone.sync(); pc.sync(); phone.sync()
        for (d in listOf(phone, pc)) assertEquals("치과 검진" to "2층", d.event("a").let { it.title to it.note })
    }

    @Test fun moveFarAwayAndDelete() {
        val phone = Device(); val pc = Device()
        phone.save(event("a")); phone.save(event("b")); phone.sync(); pc.sync()
        val far = LocalDate.of(2028, 5, 1)
        phone.save(phone.event("a").copy(date = far, endDate = far)); phone.save(phone.event("b").copy(deleted = true)); phone.sync(); pc.sync()
        assertEquals(listOf(far), pc.all().map { it.date })
        assertTrue("data/2028-05.json" in remote.files)
    }

    @Test fun someoneElsePushedFirst() {
        val phone = Device(); val pc = Device()
        phone.save(event("a")); pc.save(event("b"))
        var once = true
        remote.beforeCommit = { if (once) { once = false; pc.sync() } }
        phone.sync(); pc.sync()
        assertEquals(listOf("a", "b"), phone.all().map { it.id }); assertEquals(listOf("a", "b"), pc.all().map { it.id })
    }

    @Test fun editDuringSyncIsKept() {
        val phone = Device(); val pc = Device()
        phone.save(event("a", "처음"))
        var once = true
        remote.beforeCommit = { if (once) { once = false; phone.events.save(event("a", "나중")) } }
        phone.sync()
        assertEquals("나중", phone.event("a").title); assertEquals(1, phone.pending())
        phone.sync(); pc.sync()
        assertEquals("나중", pc.event("a").title); assertEquals(0, phone.pending())
    }

    /** Claude나 사람이 저장소의 파일을 직접 고쳐도 받아들인다. */
    @Test fun acceptsHandWrittenFile() {
        remote.files["data/2026-12.json"] = """{"schemaVersion":1,"month":"2026-12","events":[{"id":"x","title":"손으로 쓴 일정","date":"2026-12-31",
            "startTime":"10:00","endTime":"11:00","allDay":false,"createdAt":"2026-12-30T00:00:00Z","updatedAt":"2026-12-30T00:00:00Z","deleted":false,"place":{"name":"서면"}}]}"""
        val phone = Device(); phone.sync()
        assertEquals("손으로 쓴 일정", phone.event("x").title)
        val commits = remote.commits
        phone.sync(); assertEquals("읽기만 했으면 올리지 않는다", commits, remote.commits)
        phone.save(phone.event("x").copy(note = "메모")); phone.sync()
        assertTrue("모르는 필드 보존", remote.files.getValue("data/2026-12.json").contains("서면"))
    }

    @Test fun brokenFileIsLeftAlone() {
        val phone = Device(); phone.save(event("a")); phone.sync()
        remote.files["data/2026-12.json"] = "{ 깨진 파일"; remote.commits++
        phone.save(phone.event("a").copy(title = "고침"))
        assertEquals(setOf("2026-12"), phone.sync().blocked)
        assertEquals("{ 깨진 파일", remote.files["data/2026-12.json"]); assertEquals("고침", phone.event("a").title); assertEquals(1, phone.pending())
    }
}
