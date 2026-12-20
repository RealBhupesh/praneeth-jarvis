package app.visionjar

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.visionjar.data.VisionDatabase
import app.visionjar.model.Priority
import app.visionjar.model.newId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @get:Rule val helper = MigrationTestHelper(instrumentation, VisionDatabase::class.java)

    @Test fun existingTasksGainADurationWithoutLosingFields() = runBlocking<Unit> {
        val context = instrumentation.targetContext
        val file = "migration-${newId()}.db"
        try {
            helper.createDatabase(file, 1).use { db ->
                db.execSQL("""INSERT INTO Todo (id, title, description, category, priority, due, time,
                    checks, reminder, repeat, hidden) VALUES ('original', 'Train', 'Tickets', 'Personal',
                    'High', 21000, 510, '[]', 10, 'None', 0)""")
            }
            val db = Room.databaseBuilder(context, VisionDatabase::class.java, file).build()
            try {
                val task = db.dao().todos().single()
                assertEquals("original", task.id)
                assertEquals("Train", task.title)
                assertEquals(Priority.High, task.priority)
                assertEquals(510, task.time)
                assertEquals(10, task.reminder)
                assertEquals(30, task.minutes)
            } finally { db.close() }
        } finally {
            context.deleteDatabase(file)
        }
    }
}
