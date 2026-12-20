package app.visionjar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherTest {
    @Test fun launcherAndStartupArtRenderAtDeviceDensity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val icon = context.packageManager.getApplicationIcon(context.packageName) as AdaptiveIconDrawable
        val size = (108 * context.resources.displayMetrics.density).toInt()
        fun render(name: String, drawable: Drawable, width: Int, height: Int) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, width, height)
            drawable.draw(Canvas(bitmap))
            assertEquals(255, Color.alpha(bitmap.getPixel(width / 2, height / 2)))
            if (InstrumentationRegistry.getArguments().getString("screenshots") == "true") {
                val directory = File(context.cacheDir, "launcher").apply { mkdirs() }
                File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
        }
        render("icon", icon, size, size)
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.monochrome)
        render("startup", requireNotNull(context.getDrawable(R.drawable.launch_screen)), 3 * size, 5 * size)
    }
}
