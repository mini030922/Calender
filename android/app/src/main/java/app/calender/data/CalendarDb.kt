package app.calender.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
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
}

@Database(entities = [EventEntity::class], version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
abstract class CalendarDb : RoomDatabase() {
    abstract fun events(): EventDao
}
