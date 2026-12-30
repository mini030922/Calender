package app.calender.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.calender.data.EventRepository
import app.calender.data.TodoRepository
import app.calender.domain.Event
import app.calender.domain.EventIndex
import app.calender.domain.Scope
import app.calender.domain.Todo
import app.calender.domain.forToday
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

data class Editing(val event: Event, val isNew: Boolean)

data class EditingTodo(val todo: Todo, val isNew: Boolean)

class Undo(val message: String, val restore: () -> Unit)

class CalendarViewModel(private val repository: EventRepository, private val todoRepository: TodoRepository) : ViewModel() {
    val tab = MutableStateFlow(Tab.Calendar)
    val todos: StateFlow<List<Todo>> = todoRepository.all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val editingTodo = MutableStateFlow<EditingTodo?>(null)
    val index: StateFlow<EventIndex> = combine(repository.all(), repository.series(), ::EventIndex).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, EventIndex(emptyList()))
    val today = MutableStateFlow(LocalDate.now())
    val selected = MutableStateFlow(today.value)
    val editing = MutableStateFlow<Editing?>(null)
    /** 방금 지운 것. 되돌리기 안내에 쓴다. */
    val undo = MutableStateFlow<Undo?>(null)

    /** 알림을 맞췄는데 권한이 없을 때 안내한다. */
    val notificationsOff = MutableStateFlow(false)

    fun refreshToday() {
        val now = LocalDate.now()
        if (now == today.value) return
        if (selected.value == today.value) selected.value = now
        today.value = now
    }

    fun add(day: LocalDate = selected.value) {
        selected.value = day
        val hour = if (day == LocalDate.now()) (LocalTime.now().hour + 1).coerceAtMost(22) else 9
        editing.value = Editing(
            Event(
                id = UUID.randomUUID().toString(), title = "", date = day,
                startTime = LocalTime.of(hour, 0), endTime = LocalTime.of(hour + 1, 0), allDay = false,
            ),
            isNew = true,
        )
    }

    fun open(event: Event) { editing.value = Editing(event, isNew = false) }

    fun close() { editing.value = null }

    fun save(event: Event, scope: Scope) {
        val original = editing.value?.event ?: event
        close()
        selected.value = event.date
        viewModelScope.launch { repository.edit(original, event, scope) }
    }

    fun delete(event: Event, scope: Scope) {
        close()
        viewModelScope.launch {
            val restore = repository.edit(event, null, scope)
            undo.value = Undo("일정을 삭제했어요") { viewModelScope.launch { restore() } }
        }
    }

    /** 달력에서 고른 날짜가 있으면 그날 할 일로, 아니면 공용으로 시작한다. */
    fun addTodo(date: LocalDate? = null) {
        editingTodo.value = EditingTodo(Todo(UUID.randomUUID().toString(), "", date), isNew = true)
    }

    fun openTodo(todo: Todo) { editingTodo.value = EditingTodo(todo, isNew = false) }

    fun closeTodo() { editingTodo.value = null }

    fun saveTodo(todo: Todo) {
        closeTodo()
        viewModelScope.launch { todoRepository.save(todo) }
    }

    fun toggleTodo(todo: Todo) { viewModelScope.launch { todoRepository.toggle(todo.id) } }

    fun deleteTodo(todo: Todo) {
        closeTodo()
        removeTodos(listOf(todo), "리마인더를 삭제했어요")
    }

    fun clearDone() = todos.value.forToday(today.value).filter { it.done }.let { removeTodos(it, "완료한 ${it.size}개를 지웠어요") }

    private fun removeTodos(list: List<Todo>, message: String) {
        viewModelScope.launch {
            list.forEach { todoRepository.save(it.copy(deleted = true)) }
            undo.value = Undo(message) { viewModelScope.launch { list.forEach { todoRepository.save(it) } } }
        }
    }
}
