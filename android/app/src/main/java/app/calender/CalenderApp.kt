package app.calender

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.calender.data.CalendarDb
import app.calender.data.EventRepository
import app.calender.reminder.Reminders
import app.calender.widget.Widgets

class CalenderApp : Application() {
    val repository: EventRepository by lazy {
        val db = Room.databaseBuilder(this, CalendarDb::class.java, "calendar.db").build()
        EventRepository(db.events(), onChanged = {
            Reminders.sync(this)
            Widgets.refresh(this)
        })
    }
}

val Context.repository: EventRepository get() = (applicationContext as CalenderApp).repository
