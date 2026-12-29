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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.calender.domain.Event
import app.calender.reminder.Reminders
import app.calender.ui.CalendarScreen
import app.calender.ui.CalendarViewModel
import app.calender.ui.CalenderTheme
import app.calender.ui.EditorScreen
import app.calender.widget.Widgets
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val model: CalendarViewModel by viewModels {
        viewModelFactory { initializer { CalendarViewModel(repository) } }
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) model.notificationsOff.value = true
    }

    /** 알림을 맞춘 일정을 저장할 때만 권한을 묻는다. */
    private fun save(event: Event) {
        model.save(event)
        if (event.reminders.isEmpty() || Reminders.allowed(this)) return
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else model.notificationsOff.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            CalenderTheme {
                val index by model.index.collectAsStateWithLifecycle()
                val today by model.today.collectAsStateWithLifecycle()
                val selected by model.selected.collectAsStateWithLifecycle()
                val editing by model.editing.collectAsStateWithLifecycle()
                val deleted by model.deleted.collectAsStateWithLifecycle()
                val snackbar = remember { SnackbarHostState() }
                val is24 = DateFormat.is24HourFormat(this)

                CalendarScreen(index, today, selected, is24, snackbar, { model.selected.value = it }, { model.add() }, model::open)

                // 닫히는 동안에도 내용을 보여 주기 위해 마지막 편집 대상을 기억한다.
                var last by remember { mutableStateOf(editing) }
                if (editing != null) last = editing
                AnimatedVisibility(editing != null, enter = fadeIn() + slideInVertically { it / 12 }, exit = fadeOut() + slideOutVertically { it / 12 }) {
                    last?.let { e ->
                        key(e) { EditorScreen(e.event, e.isNew, is24, ::save, { model.delete(e.event) }, model::close) }
                    }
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
                LaunchedEffect(deleted) {
                    val event = deleted ?: return@LaunchedEffect
                    val result = snackbar.showSnackbar("일정을 삭제했어요", "되돌리기", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) model.restore(event)
                    model.deleted.value = null
                }
            }
        }
        Widgets.scheduleDayChange(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refreshToday()
    }

    private fun handle(intent: Intent) {
        val uri = intent.data?.takeIf { it.scheme == SCHEME } ?: return
        val day = runCatching { LocalDate.parse(uri.lastPathSegment) }.getOrNull() ?: return
        model.close()
        if (uri.host == "add") model.add(day) else model.selected.value = day
    }

    companion object {
        private const val SCHEME = "calender"

        /** 위젯에서 쓰는 앱 열기. 주소가 달라야 날짜마다 다른 동작으로 구분된다. */
        fun intent(context: Context, day: LocalDate, add: Boolean = false): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("$SCHEME://${if (add) "add" else "day"}/$day"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
