package app.calender

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.calender.data.CalendarDb
import app.calender.data.TodoRepository
import app.calender.domain.Todo
import app.calender.domain.endsOn
import app.calender.domain.forToday
import app.calender.domain.label
import app.calender.domain.on
import app.calender.domain.upcoming
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class TodoTest {
    private val today = LocalDate.of(2026, 12, 30)

    @Test fun listForToday() {
        val all = listOf(
            Todo("done", "a", done = true), Todo("shared", "b"), Todo("due", "c", dueDate = today.plusDays(3)), Todo("today", "d", today),
            Todo("late", "e", today.minusDays(1)), Todo("lateDone", "f", today.minusDays(1), done = true), Todo("future", "g", today.plusDays(1)),
            Todo("expiredDone", "h", dueDate = today.minusDays(1), done = true), Todo("gone", "i", deleted = true),
        )
        assertEquals(listOf("late", "today", "due", "shared", "done"), all.forToday(today).map { it.id })
        assertEquals(listOf("future"), all.upcoming(today).map { it.id })
        assertEquals(listOf("due"), all.on(today.plusDays(3)).map { it.id })
        assertEquals("공용 ~1월 2일", all[2].label(today))
        assertEquals("이날 종료", all[2].label(today, today.plusDays(3)))
        assertEquals("오늘 종료", all[2].label(today.plusDays(3)))
        assertEquals(false, all[2].copy(done = true).endsOn(today.plusDays(3)))
        assertEquals("오늘", all[3].label(today))
    }

    @Test fun suggestsLabels() {
        val names = mapOf("자료구조 수업" to "blue", "기말고사" to "red", "알바" to "orange", "친구 생일" to "yellow", "저녁 약속" to "pink", "과제 제출" to "red", "산책" to null)
        names.forEach { (title, key) -> assertEquals(title, key, app.calender.ui.EventColor.suggest(title).key) }
    }

    @Test fun checkingMovesToBottomAndBack() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CalendarDb::class.java).build()
        val repo = TodoRepository(db.todos())
        repo.save(Todo("1", "우유 사기")); repo.save(Todo("2", "과제", today))
        repo.toggle("2")
        assertEquals(listOf("1", "2"), repo.all().first().forToday(today).map { it.id })
        assertEquals(true, db.todos().find("2")!!.doneAt != null)
        repo.toggle("2")
        assertEquals(listOf("2", "1"), repo.all().first().forToday(today).map { it.id })
        assertEquals(null, db.todos().find("2")!!.doneAt)
        db.close()
    }
}
