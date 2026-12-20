package app.visionjar

import android.app.Application
import app.visionjar.data.Store
import app.visionjar.reminders.Reminders

open class VisionApp : Application() {
    open val store by lazy { Store(this) }
    open fun refreshReminders() { Reminders.refresh(this) }
}
