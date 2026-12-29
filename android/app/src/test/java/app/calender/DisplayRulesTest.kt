package app.calender

import app.calender.domain.Event
import app.calender.domain.layoutWeek
import app.calender.domain.on
import app.calender.domain.weeksOf
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** 두 앱이 함께 통과해야 하는 shared/test-vectors/display.json */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DisplayRulesTest {
    @Test
    fun sharedVectors() {
        val cases = JSONArray(File("../../shared/test-vectors/display.json").readText())
        assert(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val events = case.getJSONArray("events").objects().map(::event)
            val expected = case.getJSONObject("expected")
            for (day in expected.keys()) {
                val ids = expected.getJSONArray(day).let { a -> List(a.length(), a::getString) }
                assertEquals("${case.getString("name")} $day", ids, events.on(LocalDate.parse(day)).map { it.id })
            }
        }
    }

    @Test
    fun weekLayoutNeverOverlaps() {
        val d = LocalDate.of(2026, 12, 27)
        fun e(id: String, from: Long, to: Long) = Event(id, id, d.plusDays(from), d.plusDays(to), null, null, true)
        val out = layoutWeek(d, listOf(e("a", -3, 1), e("b", 1, 3), e("c", 2, 2), e("d", 5, 9)))
        for (x in out) for (y in out) if (x !== y && x.lane == y.lane) assert(x.endCol < y.startCol || y.endCol < x.startCol)
        assertEquals(0, out.first { it.event.id == "a" }.startCol)
        assertEquals(6, out.first { it.event.id == "d" }.endCol)
    }

    @Test
    fun weeksCoverMonth() {
        assertEquals(4, weeksOf(YearMonth.of(2026, 2)).size)
        assertEquals(LocalDate.of(2026, 11, 29), weeksOf(YearMonth.of(2026, 12)).first())
        assertEquals(6, weeksOf(YearMonth.of(2027, 1)).size)
    }

    private fun JSONArray.objects() = List(length(), ::getJSONObject)
    private fun JSONObject.time(key: String) = if (isNull(key)) null else LocalTime.parse(getString(key))
    private fun event(o: JSONObject) = Event(
        id = o.getString("id"), title = o.getString("title"), date = LocalDate.parse(o.getString("date")),
        endDate = LocalDate.parse(o.optString("endDate", o.getString("date"))),
        startTime = o.time("startTime"), endTime = o.time("endTime"), allDay = o.getBoolean("allDay"), deleted = o.getBoolean("deleted"),
    )
}
