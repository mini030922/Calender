package app.calender

import app.calender.domain.DAY
import app.calender.domain.Event
import app.calender.domain.dueReminders
import app.calender.domain.nextReminder
import app.calender.domain.reminderLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class RemindersTest {
    private val seoul = ZoneId.of("Asia/Seoul")
    private val day = LocalDate.of(2026, 12, 30)
    private fun at(h: Int, m: Int = 0, d: LocalDate = day): Instant = d.atTime(h, m).atZone(seoul).toInstant()
    private val meeting = Event("a", "회의", day, day, LocalTime.of(14, 0), LocalTime.of(15, 0), false, reminders = listOf(0, 10, DAY), updatedAt = at(8, 0, day.minusDays(3)))
    private val trip = Event("b", "여행", day.plusDays(1), day.plusDays(3), null, null, true, reminders = listOf(0, DAY), updatedAt = at(8, 0, day.minusDays(3)))

    @Test fun next() {
        assertEquals(at(9), nextReminder(listOf(meeting, trip), at(8), seoul))
        assertEquals(at(13, 50), nextReminder(listOf(meeting, trip), at(9), seoul))
        assertEquals(null, nextReminder(listOf(meeting), at(14), seoul))
        assertEquals(null, nextReminder(listOf(meeting.copy(deleted = true)), at(1), seoul))
    }

    @Test fun firesOnce() {
        assertEquals(listOf(at(13, 50)), dueReminders(listOf(meeting), at(13), at(13, 50), seoul).map { it.at })
        assertEquals(0, dueReminders(listOf(meeting), at(13, 50), at(13, 55), seoul).size)
    }

    @Test fun skipsPastWhenEditedLater() =
        assertEquals(0, dueReminders(listOf(meeting.copy(updatedAt = at(13, 55))), at(13), at(13, 56), seoul).size)

    @Test fun skipsLongMissed() = assertEquals(0, dueReminders(listOf(meeting), at(0), at(15, 0, day.plusDays(2)), seoul).size)

    @Test fun labels() {
        assertEquals("하루 전 오전 9시", reminderLabel(DAY, true))
        assertEquals(listOf("시작할 때", "10분 전", "1시간 전", "일주일 전"), listOf(0, 10, 60, 7 * DAY).map { reminderLabel(it, false) })
    }
}
