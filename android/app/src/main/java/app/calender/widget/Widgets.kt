package app.calender.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import app.calender.reminder.Reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

object Widgets {
    /** 떠 있는 위젯이 보는 오늘 날짜. */
    val today = MutableStateFlow(LocalDate.now())

    /** 설정이 바뀔 때마다 커져서 떠 있는 위젯이 값을 다시 읽게 한다. */
    val settings = MutableStateFlow(0)

    private const val DEFAULT_OPACITY = 85
    private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun opacity(context: Context, widgetId: Int): Int = prefs(context).getInt("opacity_$widgetId", DEFAULT_OPACITY)

    fun setOpacity(context: Context, widgetId: Int, percent: Int) {
        prefs(context).edit().putInt("opacity_$widgetId", percent).apply()
        settings.value++
    }

    fun forget(context: Context, widgetIds: IntArray) =
        prefs(context).edit().apply { widgetIds.forEach { remove("opacity_$it") } }.apply()

    suspend fun refresh(context: Context) {
        today.value = LocalDate.now()
        AgendaWidget().updateAll(context)
        MonthWidget().updateAll(context)
    }

    /** 다음 자정에 한 번 갱신한다. 정밀 알람 권한이 필요 없는 방식이라 몇 분 늦을 수 있다. */
    fun scheduleDayChange(context: Context) {
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, DayChangeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC, midnight + 1000, intent)
    }
}

/** 자정, 재부팅, 앱 업데이트, 시각·시간대 변경. */
class DayChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Widgets.scheduleDayChange(context)
        CoroutineScope(Dispatchers.Default).launch {
            try { Reminders.sync(context); Widgets.refresh(context) } finally { pending.finish() }
        }
    }
}
