package app.visionjar

import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.visionjar.ui.VisionRoot

class MainActivity : ComponentActivity() {
    private val vm: VisionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.rgb(6, 15, 28)),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) vm.open(intent)
        setContent { VisionRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.open(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.resume()
    }
}
