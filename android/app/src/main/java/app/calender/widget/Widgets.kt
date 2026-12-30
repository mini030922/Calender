package app.calender.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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

    /** 위젯의 동기화 버튼을 누른 뒤 잠시 보여 주는 말. */
    val syncNote = MutableStateFlow<String?>(null)

    private const val DEFAULT_OPACITY = 85
    private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun opacity(context: Context, widgetId: Int): Int = prefs(context).getInt("opacity_$widgetId", DEFAULT_OPACITY)

    fun setOpacity(context: Context, widgetId: Int, percent: Int) {
        prefs(context).edit().putInt("opacity_$widgetId", percent).apply()
        settings.value++
    }

    fun forget(context: Context, widgetIds: IntArray) =
        prefs(context).edit().apply { widgetIds.forEach { remove("opacity_$it"); remove("page_$it") } }.apply()

    suspend fun refresh(context: Context) {
        today.value = LocalDate.now()
        update(context, AgendaWidget(), AgendaWidgetReceiver::class.java)
        update(context, PagesWidget(), MonthWidgetReceiver::class.java)
        update(context, PagesWidget(), PagesWidgetReceiver::class.java)
    }

    /**
     * 홈 화면에 붙은 위젯을 시스템에 등록된 종류로 찾는다. Glance의 updateAll은 저장해 둔 클래스 이름으로 찾는데,
     * 최적화된 앱은 업데이트마다 그 이름이 달라져 다른 위젯의 내용이 그려질 수 있다.
     */
    private suspend fun update(context: Context, widget: GlanceAppWidget, receiver: Class<out GlanceAppWidgetReceiver>) {
        val glance = GlanceAppWidgetManager(context)
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver)).forEach { widget.update(context, glance.getGlanceIdBy(it)) }
    }

    fun page(context: Context, widgetId: Int): Int = prefs(context).getInt("page_$widgetId", 0)

    fun setPage(context: Context, widgetId: Int, page: Int) {
        prefs(context).edit().putInt("page_$widgetId", page).apply()
        settings.value++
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
