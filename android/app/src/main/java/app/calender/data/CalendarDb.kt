package app.calender.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.calender.sync.BaseEntity
import app.calender.sync.ConflictEntity
import app.calender.sync.FileEntity
import app.calender.sync.SyncDao
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM events WHERE deleted = 0")
    fun live(): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE deleted = 0 AND date <= :to AND endDate >= :from")
    fun between(from: String, to: String): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE deleted = 0 AND reminders IS NOT NULL")
    suspend fun withReminders(): List<EventEntity>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun find(id: String): EventEntity?

    @Upsert
    suspend fun put(event: EventEntity)

    @Query("SELECT * FROM repeats WHERE deleted = 0")
    fun liveRepeats(): Flow<List<RepeatEntity>>

    @Query("SELECT * FROM repeats WHERE id = :id")
    suspend fun findRepeat(id: String): RepeatEntity?

    @Upsert
    suspend fun putRepeat(repeat: RepeatEntity)
}

@Database(entities = [EventEntity::class, TodoEntity::class, RepeatEntity::class, BaseEntity::class, FileEntity::class, ConflictEntity::class], version = 5)
abstract class CalendarDb : RoomDatabase() {
    abstract fun events(): EventDao
    abstract fun todos(): TodoDao
    abstract fun sync(): SyncDao

    companion object {
        /** 버전이 올라도 기존 일정을 그대로 둔 채 구조만 바꾼다. */
        val MIGRATIONS = arrayOf(
            migration(1, "ALTER TABLE events ADD COLUMN color TEXT", "ALTER TABLE events ADD COLUMN reminders TEXT"),
            migration(
                2,
                "CREATE TABLE IF NOT EXISTS todos (id TEXT NOT NULL, title TEXT NOT NULL, date TEXT, dueDate TEXT, done INTEGER NOT NULL, " +
                    "doneAt TEXT, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL, deleted INTEGER NOT NULL, extra_json TEXT, dirty INTEGER NOT NULL, PRIMARY KEY(id))",
            ),
            migration(
                3,
                "CREATE TABLE IF NOT EXISTS record_base (kind TEXT NOT NULL, id TEXT NOT NULL, json TEXT NOT NULL, PRIMARY KEY(kind, id))",
                "CREATE TABLE IF NOT EXISTS sync_files (path TEXT NOT NULL, sha TEXT NOT NULL, content TEXT NOT NULL, PRIMARY KEY(path))",
                "CREATE TABLE IF NOT EXISTS conflict_log (number INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, at TEXT NOT NULL, title TEXT NOT NULL, " +
                    "field TEXT NOT NULL, kept TEXT NOT NULL, lost TEXT NOT NULL)",
            ),
            migration(4, "CREATE TABLE IF NOT EXISTS repeats (id TEXT NOT NULL, json TEXT NOT NULL, deleted INTEGER NOT NULL, dirty INTEGER NOT NULL, PRIMARY KEY(id))"),
        )

        private fun migration(from: Int, vararg statements: String) = object : Migration(from, from + 1) {
            override fun migrate(db: SupportSQLiteDatabase) = statements.forEach(db::execSQL)
        }
    }
}
