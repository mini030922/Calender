package app.calender

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.calender.data.CalendarDb
import app.calender.data.EventRepository
import app.calender.data.TodoRepository
import app.calender.reminder.Reminders
import app.calender.sync.SyncCenter
import app.calender.update.Updater
import app.calender.widget.Widgets

class CalenderApp : Application() {
    private val db by lazy { Room.databaseBuilder(this, CalendarDb::class.java, "calendar.db").addMigrations(*CalendarDb.MIGRATIONS).build() }

    val syncCenter: SyncCenter by lazy { SyncCenter(this, db) }

    val updater: Updater by lazy { Updater(this) }

    val todos: TodoRepository by lazy { TodoRepository(db.todos(), onChanged = {
            syncCenter.soon()
            Widgets.refresh(this)
        }) }

    val repository: EventRepository by lazy {
        EventRepository(db.events(), onChanged = {
            syncCenter.soon()
            Reminders.sync(this)
            Widgets.refresh(this)
        })
    }
}

val Context.repository: EventRepository get() = (applicationContext as CalenderApp).repository

val Context.todos: TodoRepository get() = (applicationContext as CalenderApp).todos

val Context.syncCenter: SyncCenter get() = (applicationContext as CalenderApp).syncCenter

val Context.updater: Updater get() = (applicationContext as CalenderApp).updater
