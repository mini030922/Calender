package app.calender

import android.app.Activity
import android.widget.FrameLayout
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import app.calender.domain.Event
import app.calender.domain.EventIndex
import app.calender.domain.Todo
import app.calender.ui.BottomTabs
import app.calender.ui.Tab
import app.calender.ui.TodoEditor
import app.calender.ui.TodoScreen
import app.calender.widget.PagesContent
import app.calender.ui.CalendarScreen
import app.calender.ui.CalenderTheme
import app.calender.ui.EditorScreen
import app.calender.ui.MonthPicker
import app.calender.ui.SettingsScreen
import app.calender.sync.ConflictEntity
import app.calender.sync.SyncState
import app.calender.widget.AgendaContent
import app.calender.widget.WidgetSettings
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** 눈으로 검수할 화면 이미지를 build/shots에 만든다. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ko-rKR-w411dp-h891dp-notnight-420dpi", application = android.app.Application::class)
class ScreenshotTest {
    private val today = LocalDate.of(2026, 12, 29)
    private var n = 0
    private fun d(m: Int, day: Int) = LocalDate.of(if (m == 1) 2027 else 2026, m, day)
    private fun t(title: String, day: LocalDate, h: Int, m: Int = 0, len: Long = 60, note: String = "") =
        LocalTime.of(h, m).let { Event("e${n++}", title, day, day, it, it.plusMinutes(len), false, note) }
    private fun a(title: String, from: LocalDate, to: LocalDate = from) = Event("e${n++}", title, from, to, null, null, true)

    private val events = listOf(
        t("팀 회의", d(12, 1), 10).copy(color = "blue"), t("치과", d(12, 3), 14, 30), t("스터디", d(12, 4), 19), a("기말고사", d(12, 7), d(12, 11)).copy(color = "red"),
        t("과제 제출", d(12, 9), 23, 0, 30), t("저녁 약속", d(12, 12), 18, 30), t("헬스장", d(12, 15), 7), a("엄마 생신", d(12, 18)).copy(color = "pink"),
        t("영화", d(12, 19), 15), t("스터디", d(12, 22), 19), a("크리스마스", d(12, 25)),
        t("병원 예약", today, 11, 0, 30, "신분증 챙기기"), t("포트폴리오 정리", today, 14, 0, 120).copy(color = "purple", reminders = listOf(10, 60)), t("저녁 약속", today, 18, 30, 90, "서면역 2번 출구"), t("통화", today, 21),
        a("부산 여행", d(12, 30), d(1, 2)).copy(color = "orange"), t("송년회", d(12, 31), 19, 0, 360).copy(endDate = d(1, 1)), t("면접 준비", d(1, 4), 10, 0, 120).copy(color = "yellow"), t("스터디", d(1, 5), 19),
    )

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("build/shots/$name.png") { CalenderTheme(month = 12) { content() } }

    @Composable
    private fun Main(selected: LocalDate = today, list: List<Event> = events, is24: Boolean = false) =
        CalendarScreen(EventIndex(list), today, selected, is24, SnackbarHostState(), {}, {}, {})

    @Test fun main() = shot("main") { Main() }
    @Test fun mainOctober() = shot("main_october") { Main(LocalDate.of(2026, 10, 15), events.map { it.copy(date = it.date.minusMonths(2), endDate = it.endDate.minusMonths(2)) }) }
    @Test fun mainEmptyDay() = shot("main_empty_day") { Main(d(12, 16)) }
    @Test fun mainSixWeeks() = shot("main_six_weeks") { Main(d(1, 2)) }
    @Test @Config(qualifiers = "+night") fun mainDark() = shot("main_dark") { Main() }
    @Test @Config(qualifiers = "+w360dp-h640dp") fun mainSmall() = shot("main_small") { Main() }
    @Test fun mainLargeFont() { RuntimeEnvironment.setFontScale(1.5f); shot("main_large_font") { Main() } }

    @Test fun editorNew() = shot("editor_new") { EditorScreen(t("", today, 23).copy(endTime = LocalTime.of(23, 59)), true, false, { _, _ -> }, {}, {}, autoFocus = false) }
    @Test fun editorEdit() = shot("editor_edit") { EditorScreen(events.first { it.note.startsWith("서면") }, false, false, { _, _ -> }, {}, {}) }
    @Test @Config(qualifiers = "+night") fun editorDark() = shot("editor_dark") { EditorScreen(events.first { it.title == "부산 여행" }, false, false, { _, _ -> }, {}, {}) }
    @Test fun editorInvalid() = shot("editor_invalid") { EditorScreen(t("송년회", today, 19).copy(endDate = today.minusDays(1)), false, false, { _, _ -> }, {}, {}) }

    private val lesson = t("알고리즘 수업", d(12, 1), 9, 0, 90).copy(color = "blue", repeat = app.calender.domain.Repeat("weekly", 1, listOf(2, 4), d(1, 21)))
    private val job = t("스크래치 알바", d(12, 5), 13, 0, 180).copy(color = "orange", repeat = app.calender.domain.Repeat("weekly", 1, listOf(6)))
    @Test fun editorRepeat() = shot("editor_repeat") { EditorScreen(lesson, false, false, { _, _ -> }, {}, {}) }
    @Test fun mainRepeat() = shot("main_repeat") { CalendarScreen(EventIndex(events.take(6), listOf(lesson, job)), today, today, false, SnackbarHostState(), {}, {}, {}) }
    @Test fun widgetSync() = widget("widget_sync", 360, 380) { PagesContent(1, today, todos, events, false, scrolls = false, note = "맞췄어요") }

    @Test fun editorColor() = shot("editor_color") { EditorScreen(events.first { it.title == "포트폴리오 정리" }, false, false, { _, _ -> }, {}, {}) }
    @Test fun monthPicker() = shot("month_picker") { Backdrop { MonthPicker(YearMonth.of(2026, 10), today) {} } }
    @Test @Config(qualifiers = "+night") fun monthPickerDark() = shot("month_picker_dark") { Backdrop { MonthPicker(YearMonth.of(2026, 10), today) {} } }
    private val todos = listOf(
        Todo("1", "과제 제출", today), Todo("2", "약 먹기", today, done = true), Todo("3", "장보기: 우유, 계란"), Todo("4", "포트폴리오 마감", dueDate = d(1, 5)),
        Todo("5", "도서관 책 반납", d(12, 28)), Todo("6", "자격증 접수", done = true), Todo("7", "병원 예약 확인", d(12, 31)), Todo("8", "여행 짐 싸기", d(12, 30)),
    )

    @Composable
    private fun Todos(list: List<Todo> = todos) = Column {
        Box(Modifier.weight(1f)) { TodoScreen(list, today, SnackbarHostState(), {}, {}, {}, {}) }
        BottomTabs(Tab.Todos, {})
    }

    @Test fun todos() = shot("todos") { Todos() }
    @Test @Config(qualifiers = "+night") fun todosDark() = shot("todos_dark") { Todos() }
    @Test fun todosEmpty() = shot("todos_empty") { Todos(emptyList()) }
    @Test fun todoEditorShared() = shot("todo_editor_shared") { TodoEditor(todos[3], false, today, {}, {}, {}) }
    @Test fun todoEditorDated() = shot("todo_editor_dated") { TodoEditor(todos[0], false, today, {}, {}, {}) }
    @Test fun mainWithTodos() = shot("main_with_todos") {
        Column {
            Box(Modifier.weight(1f)) { CalendarScreen(EventIndex(events), today, today, false, SnackbarHostState(), {}, {}, {}, todos) }
            BottomTabs(Tab.Calendar, {})
        }
    }
    @Test fun widgetPagesTodo() = widget("widget_pages_todo", 360, 380) { PagesContent(0, today, todos, events, false, scrolls = false) }
    @Test @Config(qualifiers = "+night") fun widgetPagesTodoDark() = widget("widget_pages_todo_dark", 360, 380) { PagesContent(0, today, todos, events, false, scrolls = false) }
    @Test fun widgetTodayTall() = widget("widget_today_tall", 360, 520) { PagesContent(0, today, todos, events.filter { it.title != "통화" }, false, scrolls = false) }
    @Test @Config(qualifiers = "+night") fun widgetTodayTranslucent() = widget("widget_today_translucent", 360, 520) { PagesContent(0, today, todos, events.filter { it.title != "통화" }, false, 60, scrolls = false) }
    @Test fun widgetTodayEmpty() = widget("widget_today_empty", 360, 380) { PagesContent(0, today, emptyList(), emptyList(), false, scrolls = false) }
    @Test fun widgetPagesMonth() = widget("widget_pages_month", 360, 380) { PagesContent(1, today, todos, events, false, scrolls = false) }

    @Test fun settingsUpdate() = shot("settings_update") {
        SettingsScreen(SyncState("mini030922/Calender_data", last = java.time.Instant.now()), 0, emptyList(), false, { _, _ -> }, {}, {}, {}, {},
            app.calender.update.UpdateState("0.6.0", app.calender.update.Release("0.7.0", "- 새 기능이 들어갔어요.", "", null)))
    }
    @Test fun settingsConnect() = shot("settings_connect") { SettingsScreen(SyncState(null), 0, emptyList(), false, { _, _ -> }, {}, {}, {}, {}) }
    @Test fun settingsConnected() = shot("settings_connected") {
        SettingsScreen(SyncState("mini030922/Calender_data", last = java.time.Instant.now()), 2, listOf(ConflictEntity(1, "", "저녁 약속", "title", "remote", "")), false, { _, _ -> }, {}, {}, {}, {})
    }
    @Test @Config(qualifiers = "+night") fun settingsError() = shot("settings_error") {
        SettingsScreen(SyncState("mini030922/Calender_data", error = "토큰이 만료됐거나 맞지 않아요. 새 토큰을 넣어 주세요."), 2, emptyList(), false, { _, _ -> }, {}, {}, {}, {})
    }

    @Test fun widgetSettings() = shot("widget_settings") { Backdrop(0.dp) { WidgetSettings(60, {}, {}) } }

    @Composable
    private fun Backdrop(pad: Dp = 40.dp, content: @Composable () -> Unit) =
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF6B7F5C), Color(0xFFD9B48A), Color(0xFF3E3A44)))).padding(pad), contentAlignment = Alignment.Center) { content() }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun widget(name: String, w: Int, h: Int, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val density = activity.resources.displayMetrics.density
        val views = runBlocking { GlanceRemoteViews().compose(activity, DpSize(w.dp, h.dp), content = content).remoteViews }
        val host = FrameLayout(activity).apply { setBackgroundColor(0xFF8FA3B0.toInt()); val p = (12 * density).toInt(); setPadding(p, p, p, p) }
        activity.setContentView(host, FrameLayout.LayoutParams(((w + 24) * density).toInt(), ((h + 24) * density).toInt()))
        host.addView(views.apply(activity, host), FrameLayout.LayoutParams(-1, -1))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        host.captureRoboImage("build/shots/$name.png")
    }

    @Test fun widgetAgenda() = widget("widget_agenda_4x2", 360, 180) { AgendaContent(today, events, false, 100, scrolls = false) }
    @Test fun widgetAgendaTall() = widget("widget_agenda_4x4", 360, 380) { AgendaContent(today, events, false, 100, scrolls = false) }
    @Test fun widgetAgendaSmall() = widget("widget_agenda_2x2", 170, 180) { AgendaContent(today, events, false, 100, scrolls = false) }
    @Test fun widgetAgendaEmpty() = widget("widget_agenda_empty", 360, 180) { AgendaContent(today, emptyList(), false) }
    @Test @Config(qualifiers = "+night") fun widgetAgendaDark() = widget("widget_agenda_dark", 360, 380) { AgendaContent(today, events, false, 100, scrolls = false) }
    @Test fun editorLargeFont() { RuntimeEnvironment.setFontScale(1.5f); shot("editor_large_font") { EditorScreen(events.first { it.note.startsWith("서면") }, false, false, { _, _ -> }, {}, {}) } }
    @Test fun widgetMonth() = widget("widget_month_4x4", 360, 380) { PagesContent(1, today, todos, events, false, scrolls = false) }
    @Test @Config(qualifiers = "+night") fun widgetMonthTranslucent() = widget("widget_month_translucent", 360, 380) { PagesContent(1, today, todos, events, false, 50, scrolls = false) }
    @Test fun widgetMonthTall() = widget("widget_month_4x5", 360, 480) { PagesContent(1, today, todos, events, false, scrolls = false) }
    @Test fun widgetMonthSmall() = widget("widget_month_3x3", 250, 260) { PagesContent(1, today, todos, events, false, scrolls = false) }
    @Test @Config(qualifiers = "+night") fun widgetMonthDark() = widget("widget_month_dark", 360, 380) { PagesContent(1, today, todos, events, false, scrolls = false) }
}
