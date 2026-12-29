package app.calender.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.calender.data.EventRepository
import app.calender.domain.Event
import app.calender.domain.EventIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

data class Editing(val event: Event, val isNew: Boolean)

class CalendarViewModel(private val repository: EventRepository) : ViewModel() {
    val index: StateFlow<EventIndex> = repository.all().map(::EventIndex).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, EventIndex(emptyList()))
    val today = MutableStateFlow(LocalDate.now())
    val selected = MutableStateFlow(today.value)
    val editing = MutableStateFlow<Editing?>(null)
    /** 방금 지운 일정. 되돌리기 안내에 쓴다. */
    val deleted = MutableStateFlow<Event?>(null)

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

    fun save(event: Event) {
        close()
        selected.value = event.date
        viewModelScope.launch { repository.save(event) }
    }

    fun delete(event: Event) {
        close()
        viewModelScope.launch { repository.save(event.copy(deleted = true)); deleted.value = event }
    }

    fun restore(event: Event) { viewModelScope.launch { repository.save(event) } }
}
