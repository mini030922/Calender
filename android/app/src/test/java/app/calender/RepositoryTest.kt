package app.calender

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.calender.data.CalendarDb
import app.calender.data.EventRepository
import app.calender.domain.Event
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RepositoryTest {
    @Test
    fun saveEditDeleteRestore() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CalendarDb::class.java).build()
        var clock = Instant.parse("2026-12-29T10:00:00Z")
        var changes = 0
        val repo = EventRepository(db.events(), { clock }) { changes++ }
        val day = LocalDate.of(2026, 12, 31)
        val e = Event("a", " 여행 ", day, day.plusDays(2), null, null, true)
        repo.save(e)
        assertEquals("여행", repo.all().first().single().title)
        assertEquals("2026-12-29T10:00:00.000Z", db.events().find("a")!!.createdAt)
        // 시계가 뒤로 가도 updatedAt은 커진다
        clock = Instant.parse("2026-12-29T09:00:00Z")
        repo.save(e.copy(title = "출장"))
        assertEquals("2026-12-29T10:00:00.001Z", db.events().find("a")!!.updatedAt)
        assertEquals("2026-12-29T10:00:00.000Z", db.events().find("a")!!.createdAt)
        assertEquals(1, repo.between(day.plusDays(2), day.plusDays(5)).first().size)
        assertEquals(0, repo.between(day.plusDays(3), day.plusDays(5)).first().size)
        repo.save(e.copy(deleted = true))
        assertEquals(0, repo.all().first().size)
        repo.save(e)
        assertEquals(1, repo.all().first().size)
        assertEquals(4, changes)
        db.close()
    }
}
