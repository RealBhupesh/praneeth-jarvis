package app.visionjar

import android.app.Application
import app.visionjar.data.Store

class VisionApp : Application() {
    val store by lazy { Store(this) }
}
