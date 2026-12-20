package app.visionjar

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.visionjar.reminders.ReminderReceiver
import app.visionjar.reminders.Reminders
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderReceiverTest {
    @Test fun clockAndBootReceiverOnlyRunsAfterOptIn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val component = ComponentName(context, ReminderReceiver::class.java)
        val previous = pm.getComponentEnabledSetting(component)
        @Suppress("DEPRECATION")
        fun resolves(action: String) = pm.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            .any { it.activityInfo.name == component.className }

        try {
            val triggers = listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
            Reminders.setReceiverEnabled(context, false)
            triggers.forEach { assertFalse(it, resolves(it)) }
            Reminders.setReceiverEnabled(context, true)
            triggers.forEach { assertTrue(it, resolves(it)) }
            Reminders.setReceiverEnabled(context, false)
            triggers.forEach { assertFalse(it, resolves(it)) }
        } finally {
            pm.setComponentEnabledSetting(component, previous, PackageManager.DONT_KILL_APP)
        }
    }
}
