package app.calender

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.calender.data.CalendarDb
import app.calender.data.EventRepository
import app.calender.data.TodoRepository
import app.calender.domain.Todo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 첫 버전에서 만든 데이터베이스를 열어도 일정이 남아 있어야 한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MigrationTest {
    @Test fun keepsEventsFromVersion1() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schema = JSONObject(File("schemas/app.calender.data.CalendarDb/1.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath("old.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val table = schema.getJSONArray("entities").getJSONObject(0)
            db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", "events"))
            val indices = table.getJSONArray("indices")
            for (i in 0 until indices.length()) db.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", "events"))
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO events (id,title,date,endDate,allDay,note,createdAt,updatedAt,deleted,dirty) VALUES ('x','옛 일정','2026-12-30','2026-12-30',1,'','2026-12-29T00:00:00.000Z','2026-12-29T00:00:00.000Z',0,1)")
            db.version = 1
        }
        val db = Room.databaseBuilder(context, CalendarDb::class.java, "old.db").addMigrations(*CalendarDb.MIGRATIONS).build()
        val repo = EventRepository(db.events())
        val old = repo.all().first().single()
        assertEquals("옛 일정", old.title)
        assertEquals(emptyList<Int>(), old.reminders)
        repo.save(old.copy(color = "blue", reminders = listOf(60, 10)))
        assertEquals("blue", repo.all().first().single().color)
        assertEquals(listOf(10, 60), repo.withReminders().single().reminders)
        repo.save(old.copy(id = "r", repeat = app.calender.domain.Repeat("weekly")))
        assertEquals("weekly", repo.series().first().single().repeat!!.freq)
        TodoRepository(db.todos()).save(Todo("t", "할 일"))
        assertEquals("할 일", TodoRepository(db.todos()).all().first().single().title)
        db.close()
    }
}
