package app.visionjar.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.serialization.Serializable

fun newId(): String = UUID.randomUUID().toString()
val Long.date: LocalDate get() = LocalDate.ofEpochDay(this)
val LocalDate.day: Long get() = toEpochDay()
val LocalTime.minuteOfDay: Int get() = hour * 60 + minute
fun Long.instantAt(minute: Int, zone: ZoneId): Long =
    date.atStartOfDay().plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli()

enum class Kind { Mandatory, Personal, Event }
enum class Status { Pending, Completed, Skipped, Postponed }
enum class Priority { Low, Normal, High }
enum class Repeat { None, Daily, Weekly, Monthly }

val categories = listOf("Work", "Personal", "Cooking & Household", "Fitness", "Projects", "Other")

@Serializable
data class Step(
    val id: String = newId(),
    val name: String = "",
    val start: Int? = null,
    val end: Int? = null,
    val kind: Kind = Kind.Mandatory,
    val category: String = "Personal",
    val description: String = "",
    val reminder: Int? = null, // Minutes before start. Null is off and zero is on time.
) {
    val duration: Int get() = if (start == null || end == null) 0 else (end - start + 1440) % 1440
}

// A version is effective until the next version of this routine, including a deletion.
// Days are local civil dates, times are wall-clock minutes. No 24-hour timestamp arithmetic.
@Serializable
@Entity(primaryKeys = ["id", "effective"])
data class Routine(
    val id: String = newId(),
    val effective: Long,
    val name: String = "",
    val days: Int = 0b1111111, // Monday is bit zero.
    val interval: Int = 1,
    val anchor: Long = effective,
    val steps: List<Step> = emptyList(),
    val paused: Boolean = false,
    val deleted: Boolean = false,
) {
    fun runs(day: Long): Boolean {
        if (day < effective || day < anchor || paused || deleted) return false
        val index = day.date.dayOfWeek.value - 1
        val monday = anchor - (anchor.date.dayOfWeek.value - 1)
        return days and (1 shl index) != 0 && ((day - monday) / 7) % interval == 0L
    }
}

@Serializable
@Entity(primaryKeys = ["day", "routineId"])
data class ExceptionDay(val day: Long, val routineId: String = "", val include: Boolean = false)

// Only one-offs and changed occurrences are stored. An override keeps its stable ID when
// moved, so the generated occurrence cannot reappear on its original day.
@Serializable
@Entity
data class Entry(
    @PrimaryKey val id: String = newId(),
    val day: Long,
    val step: Step,
    val routineId: String? = null,
    val routineName: String? = null,
    val status: Status = Status.Pending,
    val hidden: Boolean = false,
) {
    val open: Boolean get() = status == Status.Pending || status == Status.Postponed
}

@Serializable
data class Check(val label: String, val done: Boolean = false)

@Serializable
@Entity
data class Todo(
    @PrimaryKey val id: String = newId(),
    val title: String = "",
    val description: String = "",
    val category: String = "Personal",
    val priority: Priority = Priority.Normal,
    val due: Long? = null,
    val time: Int? = null,
    val checks: List<Check> = emptyList(),
    val reminder: Int? = null,
    val routineId: String? = null,
    val completed: Long? = null,
    val repeat: Repeat = Repeat.None,
    val series: String? = null,
    val hidden: Boolean = false,
    @ColumnInfo(defaultValue = "30") val minutes: Int = 30,
) {
    fun repeatsOn(day: Long): Boolean {
        val first = due ?: return false
        if (day < first) return false
        return when (repeat) {
            Repeat.None -> false
            Repeat.Daily -> true
            Repeat.Weekly -> (day - first) % 7 == 0L
            Repeat.Monthly -> day.date.dayOfMonth == minOf(first.date.dayOfMonth, day.date.lengthOfMonth())
        }
    }

    fun overdue(day: Long, minute: Int) = completed == null && due != null &&
        if (time == null) due < day else (day - due) * 1440 + minute >= time + minutes

    /** The occurrence ID keeps the original date even after more than one move. */
    fun movedFromDay(): Long? {
        if (series == null || due == null || !id.startsWith("$series:")) return null
        return id.removePrefix("$series:").toLongOrNull()?.takeIf { it in 0..47846 && it != due }
    }
}

@Serializable @Entity
data class Drink(@PrimaryKey val id: String = newId(), val day: Long, val ml: Int, val minute: Int)

@Serializable @Entity
data class Goal(@PrimaryKey val day: Long, val ml: Int)

@Serializable @Entity
data class Idea(@PrimaryKey val id: String = newId(), val title: String)

@Serializable @Entity
data class Leisure(@PrimaryKey val id: String = newId(), val day: Long, val title: String, val minutes: Int)

// Delivery state is device-local and deliberately not part of exported personal data.
@Entity
data class Delivery(@PrimaryKey val id: String, val sentAt: Long, val snoozedUntil: Long? = null)

@Serializable
data class Settings(
    val onboarded: Boolean = false,
    val title: String = "Sir",
    val notifications: Boolean = false,
    val activities: Boolean = true,
    val tasks: Boolean = true,
    val highPriority: Boolean = false,
    val waterHours: Int = 0,
    val customCategories: List<String> = emptyList(),
)

@Serializable
data class Records(
    val routines: List<Routine> = emptyList(),
    val exceptions: List<ExceptionDay> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val drinks: List<Drink> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val ideas: List<Idea> = emptyList(),
    val leisure: List<Leisure> = emptyList(),
)
