package app.visionjar.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.room.withTransaction
import app.visionjar.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.preferences by preferencesDataStore("visionjar")
private val settingsKey = stringPreferencesKey("settings")

class Store(
    context: Context,
    private val db: VisionDatabase = Room.databaseBuilder(
        context.applicationContext, VisionDatabase::class.java, "visionjar.db",
    ).build(),
    private val prefs: DataStore<Preferences> = context.applicationContext.preferences,
) {
    private val mutex = Mutex()
    val dao = db.dao()
    val settings = prefs.data.map { it[settingsKey]?.let { raw -> Json.decodeFromString<Settings>(raw) } ?: Settings() }
    val planner = db.invalidationTracker.createFlow(
        "Routine", "ExceptionDay", "Entry", "Todo", "Drink", "Goal", "Idea", "Leisure",
    ).map { Planner(dao.snapshot()) }.flowOn(Dispatchers.IO)

    suspend fun updateSettings(change: (Settings) -> Settings) = mutex.withLock {
        saveSettings(change(settings.first()))
    }

    private suspend fun saveSettings(settings: Settings) {
        prefs.edit { it[settingsKey] = Json.encodeToString(settings) }
    }

    suspend fun edit(change: suspend VisionDao.() -> Unit) = mutex.withLock {
        db.withTransaction { dao.change() }
    }

    suspend fun export() = mutex.withLock { Backup(Backup.VERSION, dao.snapshot(), settings.first()) }

    /** A second tap or a restored activity must never create a second set of starter routines. */
    suspend fun finishSetup(
        today: Long, title: String, templates: List<Templates.Template>, goal: Int, samples: Boolean, notify: Boolean,
    ) = editWithSettings { previous ->
        if (previous.onboarded) return@editWithSettings previous
        if (samples) {
            removeSamples()
            insertRecords(Samples.create(today))
        } else {
            templates.forEach { put(Templates.routine(it, today)) }
        }
        put(Goal(today, goal))
        previous.copy(onboarded = true, title = title.ifBlank { "Sir" }, notifications = notify)
    }

    suspend fun restore(backup: Backup) = editWithSettings {
        clearRoutine()
        clearExceptionDay()
        clearEntry()
        clearTodo()
        clearDrink()
        clearGoal()
        clearIdea()
        clearLeisure()
        clearDelivery()
        insertRecords(backup.records)
        backup.settings
    }

    // Keep the Room transaction open until DataStore accepts the matching preferences.
    private suspend fun editWithSettings(change: suspend VisionDao.(Settings) -> Settings) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = settings.first()
            var written = false
            try {
                db.withTransaction {
                    val updated = dao.change(previous)
                    if (updated != previous) {
                        saveSettings(updated)
                        written = true
                    }
                }
            } catch (e: Exception) {
                if (written) withContext(NonCancellable) { saveSettings(previous) }
                throw e
            }
        }
    }
}
