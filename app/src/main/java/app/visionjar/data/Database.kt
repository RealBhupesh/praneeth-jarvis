package app.visionjar.data

import androidx.room.*
import app.visionjar.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class Converters {
    @TypeConverter fun step(value: Step) = Json.encodeToString(value)
    @TypeConverter fun readStep(value: String) = Json.decodeFromString<Step>(value)
    @TypeConverter fun steps(value: List<Step>) = Json.encodeToString(value)
    @TypeConverter fun readSteps(value: String) = Json.decodeFromString<List<Step>>(value)
    @TypeConverter fun checks(value: List<Check>) = Json.encodeToString(value)
    @TypeConverter fun readChecks(value: String) = Json.decodeFromString<List<Check>>(value)
}

@Database(
    entities = [Routine::class, ExceptionDay::class, Entry::class, Todo::class, Drink::class,
        Goal::class, Idea::class, Leisure::class, Delivery::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class VisionDatabase : RoomDatabase() {
    abstract fun dao(): VisionDao
}

@Dao
abstract class VisionDao {
    @Query("SELECT * FROM Routine") abstract suspend fun routines(): List<Routine>
    @Query("SELECT * FROM ExceptionDay") abstract suspend fun exceptions(): List<ExceptionDay>
    @Query("SELECT * FROM Entry") abstract suspend fun entries(): List<Entry>
    @Query("SELECT * FROM Todo") abstract suspend fun todos(): List<Todo>
    @Query("SELECT * FROM Drink ORDER BY rowid") abstract suspend fun drinks(): List<Drink>
    @Query("SELECT * FROM Goal") abstract suspend fun goals(): List<Goal>
    @Query("SELECT * FROM Idea ORDER BY title") abstract suspend fun ideas(): List<Idea>
    @Query("SELECT * FROM Leisure ORDER BY day DESC, rowid DESC") abstract suspend fun leisure(): List<Leisure>
    @Query("SELECT * FROM Delivery") abstract suspend fun deliveries(): List<Delivery>
    @Query("DELETE FROM Delivery WHERE sentAt < :before") abstract suspend fun prune(before: Long)

    @Upsert abstract suspend fun put(row: Routine)
    @Upsert abstract suspend fun put(row: ExceptionDay)
    @Upsert abstract suspend fun put(row: Entry)
    @Upsert abstract suspend fun put(row: Todo)
    @Upsert abstract suspend fun put(row: Drink)
    @Upsert abstract suspend fun put(row: Goal)
    @Upsert abstract suspend fun put(row: Idea)
    @Upsert abstract suspend fun put(row: Leisure)
    @Upsert abstract suspend fun put(row: Delivery)

    @Delete abstract suspend fun remove(row: ExceptionDay)
    @Delete abstract suspend fun remove(row: Entry)
    @Delete abstract suspend fun remove(row: Todo)
    @Delete abstract suspend fun remove(row: Drink)
    @Delete abstract suspend fun remove(row: Idea)
    @Delete abstract suspend fun remove(row: Leisure)

    @Transaction
    open suspend fun snapshot() = Records(routines(), exceptions(), entries(), todos(), drinks(), goals(), ideas(), leisure())

    @Insert
    abstract suspend fun insert(
        routines: List<Routine>, exceptions: List<ExceptionDay>, entries: List<Entry>,
        todos: List<Todo>, drinks: List<Drink>, goals: List<Goal>, ideas: List<Idea>, leisure: List<Leisure>,
    )

    @Query("DELETE FROM Routine WHERE id = :id AND effective > :day")
    abstract suspend fun removeChangesAfter(id: String, day: Long)

    @Query("DELETE FROM Todo WHERE series = :id AND (completed IS NULL OR hidden = 1)")
    abstract suspend fun removeUnfinishedOccurrences(id: String)

    @Query("UPDATE Todo SET series = NULL WHERE series = :id AND completed IS NOT NULL")
    abstract suspend fun detachCompletedOccurrences(id: String)

    @Query("DELETE FROM Routine") abstract suspend fun clearRoutine()
    @Query("DELETE FROM ExceptionDay") abstract suspend fun clearExceptionDay()
    @Query("DELETE FROM Entry") abstract suspend fun clearEntry()
    @Query("DELETE FROM Todo") abstract suspend fun clearTodo()
    @Query("DELETE FROM Drink") abstract suspend fun clearDrink()
    @Query("DELETE FROM Goal") abstract suspend fun clearGoal()
    @Query("DELETE FROM Idea") abstract suspend fun clearIdea()
    @Query("DELETE FROM Leisure") abstract suspend fun clearLeisure()
    @Query("DELETE FROM Delivery") abstract suspend fun clearDelivery()

    // Demonstration rows carry a "sample-" ID prefix so they can be removed without touching real data.
    @Query("DELETE FROM Routine WHERE id LIKE 'sample-%'") abstract suspend fun dropSampleRoutines()
    @Query("DELETE FROM ExceptionDay WHERE routineId LIKE 'sample-%'") abstract suspend fun dropSampleExceptions()
    @Query("DELETE FROM Entry WHERE id LIKE 'sample-%' OR routineId LIKE 'sample-%'") abstract suspend fun dropSampleEntries()
    @Query("DELETE FROM Todo WHERE id LIKE 'sample-%'") abstract suspend fun dropSampleTodos()
    @Query("DELETE FROM Drink WHERE id LIKE 'sample-%'") abstract suspend fun dropSampleDrinks()
    @Query("DELETE FROM Idea WHERE id LIKE 'sample-%'") abstract suspend fun dropSampleIdeas()
    @Query("DELETE FROM Leisure WHERE id LIKE 'sample-%'") abstract suspend fun dropSampleLeisure()

    open suspend fun removeSamples() {
        dropSampleRoutines(); dropSampleExceptions(); dropSampleEntries(); dropSampleTodos()
        dropSampleDrinks(); dropSampleIdeas(); dropSampleLeisure()
    }

    open suspend fun insertRecords(records: Records) = with(records) {
        insert(routines, exceptions, entries, todos, drinks, goals, ideas, leisure)
    }
}
