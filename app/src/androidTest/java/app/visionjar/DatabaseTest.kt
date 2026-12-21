package app.visionjar

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.visionjar.data.*
import app.visionjar.model.*
import java.time.ZonedDateTime
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    @Test fun simultaneousSetupRequestsInstallTheChosenRoutinesOnce() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val today = 21_000L
        val templates = listOf(Templates.officeDay, Templates.weekend)
        try {
            coroutineScope {
                repeat(2) {
                    launch { store.finishSetup(today, "Alex", templates, 2000, samples = false, notify = true) }
                }
            }
            val installed = store.export()
            assertEquals(templates.map { it.name }.sorted(), installed.records.routines.map { it.name }.sorted())
            assertEquals(listOf(Goal(today, 2000)), installed.records.goals)
            assertEquals(Settings(onboarded = true, title = "Alex", notifications = true), installed.settings)
            store.finishSetup(today, "Other", emptyList(), 1500, samples = true, notify = false)
            assertEquals(installed, store.export())
        } finally { db.close() }
    }

    @Test fun saveReopenAndRestoreOffline() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val filename = "test-${newId()}.db"
        fun open() = Room.databaseBuilder(context, VisionDatabase::class.java, filename).build()
        val day = 20100L
        val routine = Routine(effective = day, name = "Work", steps = listOf(Step(name = "Read", start = 600, end = 640)))
        suspend fun withDb(block: suspend (VisionDatabase) -> Unit) {
            val db = open()
            try { block(db) } finally { db.close() }
        }
        try {
            withDb { database ->
                val store = context.testStore(database)
                store.edit {
                    put(routine)
                    put(Drink(day = day, ml = 250, minute = 100))
                    put(Todo(title = "Call", checks = listOf(Check("Prepare", true))))
                }
                val instance = Planner(store.dao.snapshot()).entries(day).single()
                store.edit { put(instance.copy(status = Status.Completed)) }
            }
            withDb { database ->
                val store = context.testStore(database)
                val saved = store.export()
                val restored = Backup.decode(saved.encode())
                assertEquals(saved, restored)
                assertEquals(Score(1, 1), Planner(saved.records).entries(day).score())
                assertEquals(Score(0, 1), Planner(saved.records).entries(day + 1).score())
                store.edit { clearTodo(); clearEntry() }
                store.restore(restored)
                assertEquals(saved, store.export())
                val duplicate = saved.records.todos + saved.records.todos
                assertTrue(runCatching { store.restore(saved.copy(records = saved.records.copy(todos = duplicate))) }.isFailure)
                assertEquals(saved, store.export())
            }
        } finally {
            context.deleteDatabase(filename)
        }
    }

    @Test fun deletingARecurringTaskRespectsTheChosenScopeAndPreservesHistory() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val today = 21_000L
        val rule = Todo(title = "Read", due = today - 2, time = 540, reminder = 15, repeat = Repeat.Daily)
        val schedule = Planner(Records(todos = listOf(rule)))
        val done = schedule.tasks(today - 2).single().copy(completed = today - 2)
        val removed = schedule.tasks(today - 1).single().copy(completed = today - 1)
        val moved = schedule.tasks(today).single().movedTo(Opening(today + 1, 840, 30))
        val other = Todo(title = "Call", due = today + 1)
        try {
            store.edit { put(rule); put(moved); put(done); put(removed); put(other) }
            store.edit { deleteTask(removed) }
            val afterSingle = Planner(store.dao.snapshot())
            assertTrue(afterSingle.tasks(today - 1).isEmpty())
            assertEquals(1, afterSingle.summary(today - 2, today).tasksDone)
            assertEquals(3, afterSingle.tasks(today + 1).size)
            assertTrue(afterSingle.tasks(today + 1).contains(moved))

            val renamed = rule.copy(title = "Read a book")
            store.edit { put(renamed) }
            val beforeStale = store.dao.todos().toSet()
            assertTrue(runCatching { store.edit { deleteTask(moved, rule) } }.isFailure)
            assertEquals(beforeStale, store.dao.todos().toSet())

            store.edit { deleteTask(moved, renamed) }
            val afterSeries = Planner(store.dao.snapshot())
            assertEquals(setOf(done.copy(series = null), other), afterSeries.records.todos.toSet())
            assertEquals(1, afterSeries.summary(today - 2, today).tasksDone)
            assertEquals(listOf(other), afterSeries.tasks(today + 1))
            assertTrue(afterSeries.tasks(today + 2).isEmpty())
            store.edit { deleteTask(other) }
            assertEquals(listOf(done.copy(series = null)), store.dao.todos())
        } finally { db.close() }
    }

    @Test fun moveUndoAndStaleSelection() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val now = ZonedDateTime.parse("2026-12-20T10:20:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        try {
            val rule = Todo(title = "Walk", due = today, time = 780, repeat = Repeat.Daily, minutes = 45)
            val routine = Routine(effective = today, name = "Every day",
                steps = listOf(Step(name = "Breakfast", start = 480, end = 500, reminder = 15)))
            store.edit { put(rule); put(routine) }
            val plan = Planner(store.dao.snapshot())
            val task = plan.tasks(today).single()
            val step = plan.entries(today).single()
            val destination = Opening(today + 1, 720, 45)
            lateinit var undo: UndoMove
            store.edit { undo = moveTask(task, destination, now) }
            val moved = Planner(store.dao.snapshot())
            assertTrue(moved.tasks(today).isEmpty())
            assertEquals(2, moved.tasks(today + 1).size)
            assertTrue(runCatching { store.edit { moveEntry(step, destination, now) } }.isFailure)
            assertTrue(runCatching { store.edit { moveTask(task, Opening(today, 850, 45), now) } }.isFailure)
            store.edit(undo)
            assertEquals(plan.records, store.dao.snapshot())
            store.edit { undo = moveEntry(step, Opening(today, 900, 20), now) }
            val shifted = Planner(store.dao.snapshot()).entries(today).single()
            assertEquals(Status.Postponed, shifted.status)
            assertEquals(15, shifted.step.reminder)
            assertEquals(900, shifted.step.start)
            store.edit { put(shifted.copy(status = Status.Completed)) }
            assertTrue(runCatching { store.edit(undo) }.isFailure)
            assertEquals(Status.Completed, Planner(store.dao.snapshot()).entries(today).single().status)
        } finally {
            db.close()
        }
    }

    @Test fun undoCannotDoubleBookNewPlansOrLoseAChangedRoutine() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val now = ZonedDateTime.parse("2026-12-20T10:20:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val routine = Routine(effective = today, name = "Weekend",
            steps = listOf(Step(name = "Gym", start = 1200, end = 1260)))
        val meeting = Todo(title = "Call", due = today, time = 1220)
        try {
            store.edit { put(routine) }
            val gym = Planner(store.dao.snapshot()).entries(today).single()
            lateinit var undo: UndoMove
            store.edit { undo = moveEntry(gym, Opening(today, 1140, 60), now) }
            store.edit { put(meeting) }
            val booked = store.dao.snapshot()
            assertTrue(runCatching { store.edit(undo) }.isFailure)
            assertEquals(booked, store.dao.snapshot())
            store.edit { remove(meeting); put(routine.copy(paused = true)) }
            assertTrue(runCatching { store.edit(undo) }.isFailure)
            assertEquals(1140, store.dao.entries().single().step.start)
            store.edit { put(routine) }
            store.edit(undo)
            assertEquals(gym, Planner(store.dao.snapshot()).entries(today).single())

            // An overlap that the user previously accepted can be restored.
            store.edit { put(meeting) }
            store.edit { undo = moveTask(meeting, Opening(today, 840, 30), now) }
            store.edit(undo)
            assertEquals(meeting, store.dao.todos().single())

            val extra = Todo(title = "Dinner", due = today, time = 1240)
            store.edit { undo = deferToTomorrow(listOf(meeting), today + 1, today) }
            store.edit { put(extra) }
            val deferred = store.dao.snapshot()
            assertTrue(runCatching { store.edit(undo) }.isFailure)
            assertEquals(deferred, store.dao.snapshot())
        } finally { db.close() }
    }

    @Test fun batchMoveAndUndoAreAtomic() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val now = ZonedDateTime.parse("2026-12-20T10:20:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        try {
            val call = Todo(title = "Call", due = today, time = 480, reminder = 15)
            val groceries = Todo(title = "Groceries", minutes = 45, checks = listOf(Check("Rice", true)))
            store.edit { put(call); put(groceries) }
            val original = store.dao.snapshot()
            val moves = Planner(original).planDay(today, 630, listOf(call, groceries))
            assertEquals(2, moves.size)
            val collision = Todo(title = "New plan", time = moves.last().slot.end + 5, due = today)
            store.edit { put(collision) }
            assertTrue(runCatching { store.edit { moveTogether(moves, now, 10) } }.isFailure)
            assertTrue(call in store.dao.todos())
            store.edit { remove(collision) }
            lateinit var undo: UndoMove
            store.edit { undo = moveTogether(moves, now, 10) }
            assertEquals(moves.map { it.task.movedTo(it.slot) }.toSet(), store.dao.todos().toSet())
            store.edit(undo)
            assertEquals(original.todos.toSet(), store.dao.todos().toSet())
            store.edit { undo = moveTogether(moves, now, 10) }
            store.edit { put(moves.first().task.movedTo(moves.first().slot).copy(completed = today)) }
            val before = store.dao.todos()
            assertTrue(runCatching { store.edit(undo) }.isFailure)
            assertEquals(before, store.dao.todos())
        } finally { db.close() }
    }

    @Test fun laterEditsNeverRevivePausedOrDeletedRoutines() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val today = 21_000L
        try {
            val active = Routine(effective = today - 10, name = "Work",
                steps = listOf(Step(name = "Train", start = 510, end = 540)))
            val future = active.copy(effective = today + 5, name = "Remote")
            store.edit { put(active); put(future) }
            store.edit { setPaused(future, today, true) }
            val paused = Planner(store.dao.snapshot())
            assertEquals("Work", paused.entries(today - 1).single().routineName)
            assertTrue(paused.entries(today).isEmpty())
            assertTrue(paused.entries(today + 6).isEmpty())
            store.edit { setPaused(future.copy(paused = true), today + 1, false) }
            val resumed = Planner(store.dao.snapshot())
            assertTrue(resumed.entries(today).isEmpty())
            assertEquals("Work", resumed.entries(today + 1).single().routineName)
            assertEquals("Remote", resumed.entries(today + 5).single().routineName)
            val edit = future.copy(name = "Home")
            assertTrue(runCatching { store.edit { saveFrom(edit, today + 2) } }.isFailure)
            assertEquals(resumed.records, store.dao.snapshot())
            store.edit { saveFrom(edit, today + 2, replaceLater = true) }
            val replaced = Planner(store.dao.snapshot())
            assertEquals("Home", replaced.entries(today + 6).single().routineName)
            store.edit { stopRoutine(edit.copy(effective = today + 2), today + 1) }
            val stopped = Planner(store.dao.snapshot())
            assertTrue(stopped.entries(today + 1).isEmpty())
            assertTrue(stopped.entries(today + 6).isEmpty())
            assertEquals("Work", stopped.entries(today - 1).single().routineName)
        } finally { db.close() }
    }

    @Test fun futurePlanningOnlyMovesUntimedWorkOnItsOwnDate() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val now = ZonedDateTime.parse("2026-12-20T10:20:00+05:30[Asia/Kolkata]")
        val date = now.toLocalDate().day + 2
        val flexible = Todo(title = "Review report", due = date)
        val fixed = Todo(title = "Call", time = 690, due = date)
        try {
            store.edit { put(flexible); put(fixed) }
            val previous = store.dao.todos().toSet()
            fun batch(task: Todo, day: Long) = listOf(TaskMove(task, Opening(day, 570, task.minutes)))
            assertTrue(runCatching { store.edit { moveTogether(batch(fixed, date), now, 10) } }.isFailure)
            assertTrue(runCatching { store.edit { moveTogether(batch(flexible, date - 1), now, 10) } }.isFailure)
            lateinit var undo: UndoMove
            store.edit { undo = moveTogether(batch(flexible, date), now, 10) }
            assertEquals(setOf(flexible.copy(time = 570), fixed), store.dao.todos().toSet())
            store.edit(undo)
            assertEquals(previous, store.dao.todos().toSet())
        } finally { db.close() }
    }

    @Test fun assistantUndoRestoresTimedAndRecurringWorkWithoutOverwritingNewerEdits() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<TestApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, VisionDatabase::class.java).build()
        val store = context.testStore(db)
        val today = 21_000L
        val call = Todo(title = "Call", due = today, time = 540, reminder = 15)
        val rule = Todo(title = "Read", due = today, time = 1200, repeat = Repeat.Daily)
        try {
            store.edit { put(call); put(rule) }
            val tasks = Planner(store.dao.snapshot()).tasks(today)
            lateinit var undo: UndoMove
            store.edit { undo = deferToTomorrow(tasks, today + 1, today) }
            val next = Planner(store.dao.snapshot())
            assertTrue(next.tasks(today).isEmpty())
            assertEquals(3, next.tasks(today + 1).size)
            assertEquals(2, next.tasks(today + 1).count { it.time == null && it.reminder == null })
            store.edit(undo)
            assertEquals(setOf(call, rule), store.dao.todos().toSet())
            store.edit { undo = deferToTomorrow(tasks, today + 1, today) }
            store.edit { put(rule.copy(title = "Read chapter two")) }
            val edited = store.dao.todos()
            assertTrue(runCatching { store.edit(undo) }.isFailure)
            assertEquals(edited, store.dao.todos())
            assertTrue(runCatching { store.edit { deferToTomorrow(tasks, today + 1, today) } }.isFailure)
        } finally { db.close() }
    }
}
