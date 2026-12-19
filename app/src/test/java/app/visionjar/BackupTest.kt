package app.visionjar

import app.visionjar.data.Backup
import app.visionjar.model.*
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val data = Records(
        routines = listOf(Routine(effective = 18000, name = "Day", steps = listOf(Step(name = "Go", start = 480, end = 540)))),
        entries = listOf(Entry(day = 18000, step = Step(name = "Visit", kind = Kind.Event))),
        goals = listOf(Goal(18000, 2100)),
        todos = listOf(Todo(title = "Package", checks = listOf(Check("Label", true)))),
        leisure = listOf(Leisure(day = 18000, title = "🎨", minutes = 30)),
    )
    private val backup = Backup(Backup.VERSION, data, Settings(onboarded = true))

    @Test fun roundTripPreservesIdsAndUnicode() {
        assertEquals(backup, Backup.decode(backup.encode()))
    }

    @Test fun rejectIncompatibleOrInvalidBeforeRestore() {
        val invalid = listOf(
            backup.copy(version = 99),
            backup.copy(records = data.copy(goals = listOf(Goal(18000, -1)))),
            backup.copy(records = data.copy(routines = listOf(data.routines.first().copy(interval = 0)))),
            backup.copy(records = data.copy(todos = listOf(Todo(title = "Run", repeat = Repeat.Weekly)))),
            backup.copy(records = data.copy(todos = listOf(Todo(title = "Run", due = Long.MIN_VALUE)))),
        )
        for (file in invalid) assertThrows(IllegalArgumentException::class.java) { Backup.decode(file.encode()) }
        assertThrows(IllegalArgumentException::class.java) { Backup.decode("{}") }
    }
}
