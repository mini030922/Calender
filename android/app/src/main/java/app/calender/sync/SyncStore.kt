package app.calender.sync

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.calender.data.EventEntity
import app.calender.data.RepeatEntity
import app.calender.data.TodoEntity
import kotlinx.coroutines.flow.Flow

/** 마지막 동기화 때의 사본. */
@Entity(tableName = "record_base", primaryKeys = ["kind", "id"])
data class BaseEntity(val kind: String, val id: String, val json: String)

/** 받아 둔 파일. sha가 같으면 다시 받지 않는다. */
@Entity(tableName = "sync_files")
data class FileEntity(@PrimaryKey val path: String, val sha: String, val content: String)

@Entity(tableName = "conflict_log")
data class ConflictEntity(@PrimaryKey(autoGenerate = true) val number: Long = 0, val at: String, val title: String, val field: String, val kept: String, val lost: String)

@Dao
interface SyncDao {
    @Query("SELECT * FROM events") suspend fun events(): List<EventEntity>
    @Query("SELECT * FROM todos") suspend fun todos(): List<TodoEntity>
    @Query("SELECT * FROM repeats") suspend fun repeats(): List<RepeatEntity>
    @Upsert suspend fun putRepeats(list: List<RepeatEntity>)
    @Query("DELETE FROM repeats WHERE id = :id") suspend fun dropRepeat(id: String)
    @Upsert suspend fun putEvents(list: List<EventEntity>)
    @Upsert suspend fun putTodos(list: List<TodoEntity>)
    @Query("DELETE FROM events WHERE id = :id") suspend fun dropEvent(id: String)
    @Query("DELETE FROM todos WHERE id = :id") suspend fun dropTodo(id: String)

    @Query("SELECT * FROM record_base WHERE kind = :kind") suspend fun base(kind: String): List<BaseEntity>
    @Upsert suspend fun putBase(list: List<BaseEntity>)
    @Query("DELETE FROM record_base WHERE kind = :kind AND id = :id") suspend fun dropBase(kind: String, id: String)

    @Query("SELECT * FROM sync_files WHERE path = :path") suspend fun file(path: String): FileEntity?
    @Upsert suspend fun putFiles(list: List<FileEntity>)

    @Insert suspend fun log(list: List<ConflictEntity>)
    @Query("DELETE FROM conflict_log WHERE number NOT IN (SELECT number FROM conflict_log ORDER BY number DESC LIMIT 100)") suspend fun trimLog()
    @Query("SELECT * FROM conflict_log ORDER BY number DESC") fun conflicts(): Flow<List<ConflictEntity>>
    @Query("SELECT (SELECT COUNT(*) FROM events WHERE dirty = 1) + (SELECT COUNT(*) FROM todos WHERE dirty = 1) + (SELECT COUNT(*) FROM repeats WHERE dirty = 1)") fun pending(): Flow<Int>

    /** 저장소를 바꾸면 기준 사본과 받아 둔 파일을 버리고 처음부터 맞춘다. 일정은 지우지 않는다. */
    @Query("DELETE FROM record_base") suspend fun clearBase()
    @Query("DELETE FROM sync_files") suspend fun clearFiles()
}
