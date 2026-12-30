package app.calender.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 반복 일정. 파일에 쓰는 기록을 JSON 그대로 담아 모르는 필드가 사라지지 않는다. */
@Entity(tableName = "repeats")
data class RepeatEntity(@PrimaryKey val id: String, val json: String, val deleted: Boolean, val dirty: Boolean)
