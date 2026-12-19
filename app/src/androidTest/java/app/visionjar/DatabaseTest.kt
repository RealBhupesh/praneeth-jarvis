package app.visionjar

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.visionjar.data.*
import app.visionjar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    @Test fun saveReopenAndRestoreOffline() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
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
                val store = Store(context, database)
                store.edit {
                    put(routine)
                    put(Drink(day = day, ml = 250, minute = 100))
                    put(Todo(title = "Call", checks = listOf(Check("Prepare", true))))
                }
                val instance = Planner(store.dao.snapshot()).entries(day).single()
                store.edit { put(instance.copy(status = Status.Completed)) }
            }
            withDb { database ->
                val store = Store(context, database)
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
}
