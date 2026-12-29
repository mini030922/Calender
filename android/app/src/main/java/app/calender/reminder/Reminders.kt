package app.calender.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import app.calender.MainActivity
import app.calender.R
import app.calender.domain.Event
import app.calender.domain.dueReminders
import app.calender.domain.label
import app.calender.domain.nextReminder
import app.calender.domain.relativeDay
import app.calender.domain.short
import app.calender.domain.titleOrDefault
import app.calender.repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 때가 된 알림을 띄우고, 다음 알림 하나만 예약한다. 일정이 바뀌거나 재부팅할 때마다 다시 계산한다. */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val LAST = "last_checked"
    private val lock = Mutex()

    fun allowed(context: Context): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    suspend fun sync(context: Context) = lock.withLock {
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val now = Instant.now()
        val since = Instant.ofEpochMilli(prefs.getLong(LAST, now.toEpochMilli()))
        val zone = ZoneId.systemDefault()
        val events = context.repository.withReminders()
        dueReminders(events, since, now, zone).forEach { notify(context, it.event) }
        prefs.edit().putLong(LAST, now.toEpochMilli()).apply()
        schedule(context, nextReminder(events, now, zone))
    }

    private fun schedule(context: Context, at: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 1, Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) return alarms.cancel(intent)
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
    }

    private fun notify(context: Context, event: Event) {
        if (!allowed(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "일정 알림", NotificationManager.IMPORTANCE_HIGH))
        val day = relativeDay(event.date, LocalDate.now()) ?: event.date.short()
        val time = if (event.allDay) "종일" else event.startTime?.label(DateFormat.is24HourFormat(context)).orEmpty()
        val open = PendingIntent.getActivity(
            context, event.id.hashCode(), MainActivity.intent(context, event.date),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = event.note.lineSequence().firstOrNull().orEmpty()
        manager.notify(
            event.id.hashCode(),
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.accent))
                .setContentTitle(event.titleOrDefault())
                .setContentText(listOf("$day $time", note).filter { it.isNotBlank() }.joinToString(", "))
                .setCategory(Notification.CATEGORY_EVENT)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { Reminders.sync(context) } finally { pending.finish() }
        }
    }
}
