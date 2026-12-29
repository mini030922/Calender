package app.calender.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.calender.domain.Event
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** shared/schema.md의 레코드. 날짜와 시각은 파일과 같은 문자열로 두어 비교와 정렬이 같다. */
@Entity(tableName = "events", indices = [Index("date"), Index("endDate")])
data class EventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val date: String,
    val endDate: String,
    val startTime: String?,
    val endTime: String?,
    val allDay: Boolean,
    val note: String,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean,
    /** 이 버전이 모르는 필드. 동기화할 때 그대로 돌려준다. */
    @ColumnInfo(name = "extra_json") val extraJson: String? = null,
    /** 아직 올리지 않은 변경. */
    val dirty: Boolean = true,
    val color: String? = null,
    /** 쉼표로 이은 분 단위 값. */
    val reminders: String? = null,
)

fun EventEntity.toEvent() = Event(
    id = id,
    title = title,
    date = LocalDate.parse(date),
    endDate = LocalDate.parse(endDate),
    startTime = startTime?.let(LocalTime::parse),
    endTime = endTime?.let(LocalTime::parse),
    allDay = allDay,
    note = note,
    deleted = deleted,
    color = color,
    reminders = reminders?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty(),
    updatedAt = Instant.parse(updatedAt),
)
