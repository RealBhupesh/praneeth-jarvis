package app.visionjar

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.runner.AndroidJUnitRunner
import app.visionjar.data.Store
import app.visionjar.data.VisionDatabase
import app.visionjar.model.newId
import java.io.File

/** Real activity, Room, DataStore and view models, isolated from the user's database and reminders. */
class VisionTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, TestApplication::class.java.name, context)
}

class TestApplication : VisionApp() {
    fun testStore(database: VisionDatabase): Store {
        val file = File(cacheDir, "test-${newId()}.preferences_pb")
        return Store(this, database, PreferenceDataStoreFactory.create { file })
    }
    override val store by lazy {
        testStore(Room.inMemoryDatabaseBuilder(this, VisionDatabase::class.java).build())
    }
    override fun refreshReminders() = Unit
}
