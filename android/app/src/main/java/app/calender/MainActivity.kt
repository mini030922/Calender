package app.calender

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.calender.domain.Event
import app.calender.domain.Scope
import app.calender.reminder.Reminders
import app.calender.ui.BottomTabs
import app.calender.ui.CalendarScreen
import app.calender.ui.CalendarViewModel
import app.calender.ui.CalenderTheme
import app.calender.ui.EditorScreen
import app.calender.ui.SettingsButton
import app.calender.ui.SettingsScreen
import app.calender.ui.Tab
import app.calender.ui.TodoEditor
import app.calender.ui.TodoScreen
import app.calender.ui.palette
import app.calender.widget.Widgets
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    private val model: CalendarViewModel by viewModels {
        viewModelFactory { initializer { CalendarViewModel(repository, todos) } }
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) model.notificationsOff.value = true
    }

    /** 알림을 맞춘 일정을 저장할 때만 권한을 묻는다. */
    private fun save(event: Event, scope: Scope) {
        model.save(event, scope)
        if (event.reminders.isEmpty() || Reminders.allowed(this)) return
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else model.notificationsOff.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            val monthNow by model.today.collectAsStateWithLifecycle()
            CalenderTheme(month = monthNow.monthValue) {
                val index by model.index.collectAsStateWithLifecycle()
                val today by model.today.collectAsStateWithLifecycle()
                val selected by model.selected.collectAsStateWithLifecycle()
                val editing by model.editing.collectAsStateWithLifecycle()
                val undo by model.undo.collectAsStateWithLifecycle()
                val snackbar = remember { SnackbarHostState() }
                val is24 = DateFormat.is24HourFormat(this)

                val tab by model.tab.collectAsStateWithLifecycle()
                val todoList by model.todos.collectAsStateWithLifecycle()
                val editingTodo by model.editingTodo.collectAsStateWithLifecycle()

                val sync by syncCenter.state.collectAsStateWithLifecycle()
                val update by updater.state.collectAsStateWithLifecycle()
                var showSettings by remember { mutableStateOf(false) }
                LaunchedEffect(selected) { syncCenter.view(YearMonth.from(selected)) }
                val settings = @Composable { SettingsButton(sync.error != null, update.available != null) { showSettings = true } }

                // 색 머리 위에서는 흰 글자, 덮는 화면에서는 바탕에 맞춘다.
                val covered = editing != null || editingTodo != null || showSettings
                val lightBars = covered && !palette.dark
                SideEffect { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = lightBars }

                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars)) {
                        when (tab) {
                            Tab.Todos -> TodoScreen(todoList, today, snackbar, { model.addTodo() }, model::toggleTodo, model::openTodo, model::clearDone, settings)
                            Tab.Calendar -> CalendarScreen(
                                index, today, selected, is24, snackbar, { model.selected.value = it }, { model.add() }, model::open,
                                todoList, model::toggleTodo, model::openTodo, settings,
                            )
                        }
                    }
                    BottomTabs(tab, { model.tab.value = it }, Modifier.background(palette.bg).navigationBarsPadding())
                }
                Overlay(editing) { e -> EditorScreen(e.event, e.isNew, is24, ::save, { model.delete(e.event, it) }, model::close) }
                Overlay(editingTodo) { e -> TodoEditor(e.todo, e.isNew, today, model::saveTodo, { model.deleteTodo(e.todo) }, model::closeTodo) }
                Overlay(if (showSettings) Unit else null) {
                    val pending by syncCenter.pending.collectAsStateWithLifecycle(0)
                    val conflicts by syncCenter.conflicts.collectAsStateWithLifecycle(emptyList())
                    SettingsScreen(
                        sync, pending, conflicts, is24,
                        onConnect = { repo, token -> lifecycleScope.launch { syncCenter.connect(repo, token) } },
                        onSync = { lifecycleScope.launch { syncCenter.run() } },
                        onDisconnect = syncCenter::disconnect,
                        onOpenTokenPage = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new"))) },
                        onClose = { showSettings = false },
                        update = update,
                        onCheckUpdate = { lifecycleScope.launch { updater.check() } },
                        onInstallUpdate = { lifecycleScope.launch { updater.install() } },
                    )
                }
                val notificationsOff by model.notificationsOff.collectAsStateWithLifecycle()
                LaunchedEffect(notificationsOff) {
                    if (!notificationsOff) return@LaunchedEffect
                    val result = snackbar.showSnackbar("알림이 꺼져 있어 알려 드릴 수 없어요", "설정 열기", duration = SnackbarDuration.Long)
                    model.notificationsOff.value = false
                    if (result == SnackbarResult.ActionPerformed) {
                        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                }
                LaunchedEffect(undo) {
                    val current = undo ?: return@LaunchedEffect
                    val result = snackbar.showSnackbar(current.message, "되돌리기", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) current.restore()
                    model.undo.value = null
                }
            }
        }
        Widgets.scheduleDayChange(this)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { syncCenter.watch() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refreshToday()
        syncCenter.schedulePeriodic()
        lifecycleScope.launch { updater.checkDaily() }
    }

    private fun handle(intent: Intent) {
        val uri = intent.data?.takeIf { it.scheme == SCHEME } ?: return
        model.close()
        model.closeTodo()
        if (uri.host == "todo") {
            model.tab.value = Tab.Todos
            if (uri.lastPathSegment == "add") model.addTodo()
            return
        }
        val day = runCatching { LocalDate.parse(uri.lastPathSegment) }.getOrNull() ?: return
        model.tab.value = Tab.Calendar
        if (uri.host == "add") model.add(day) else model.selected.value = day
    }

    companion object {
        private const val SCHEME = "calender"

        /** 위젯에서 쓰는 앱 열기. 주소가 달라야 날짜마다 다른 동작으로 구분된다. */
        fun intent(context: Context, day: LocalDate, add: Boolean = false): Intent = open(context, "${if (add) "add" else "day"}/$day")

        fun todoIntent(context: Context, add: Boolean = false): Intent = open(context, "todo/${if (add) "add" else "list"}")

        private fun open(context: Context, path: String): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("$SCHEME://$path"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

/** 닫히는 동안에도 내용을 보여 주기 위해 마지막 대상을 기억한다. */
@Composable
private fun <T : Any> Overlay(target: T?, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(target) }
    if (target != null) last = target
    AnimatedVisibility(target != null, enter = fadeIn() + slideInVertically { it / 12 }, exit = fadeOut() + slideOutVertically { it / 12 }) {
        last?.let { key(it) { content(it) } }
    }
}
