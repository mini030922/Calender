package app.calender.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.calender.domain.Todo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val date: String?,
    val dueDate: String?,
    val done: Boolean,
    val doneAt: String?,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean,
    @ColumnInfo(name = "extra_json") val extraJson: String? = null,
    val dirty: Boolean = true,
)

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos WHERE deleted = 0")
    fun live(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun find(id: String): TodoEntity?

    @Upsert
    suspend fun put(todo: TodoEntity)
}

private fun TodoEntity.toTodo() = Todo(
    id, title, date?.let(LocalDate::parse), dueDate?.let(LocalDate::parse), done,
    doneAt?.let(Instant::parse), Instant.parse(createdAt), deleted,
)

class TodoRepository(
    private val dao: TodoDao,
    private val now: () -> Instant = Instant::now,
    private val onChanged: suspend () -> Unit = {},
) {
    fun all(): Flow<List<Todo>> = dao.live().map { rows -> rows.map(TodoEntity::toTodo) }

    suspend fun save(todo: Todo) {
        val old = dao.find(todo.id)
        val stamp = nextStamp(old?.updatedAt, now())
        dao.put(
            TodoEntity(
                id = todo.id,
                title = todo.title.trim(),
                date = todo.date?.toString(),
                dueDate = todo.dueDate?.takeIf { todo.date == null }?.toString(),
                done = todo.done,
                doneAt = if (!todo.done) null else old?.doneAt ?: stamp,
                createdAt = old?.createdAt ?: stamp,
                updatedAt = stamp,
                deleted = todo.deleted,
                extraJson = old?.extraJson,
            ),
        )
        onChanged()
    }

    suspend fun toggle(id: String) {
        dao.find(id)?.toTodo()?.let { save(it.copy(done = !it.done)) }
    }
}
