package app.visionjar

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.visionjar.model.newId
import app.visionjar.reminders.Alert
import app.visionjar.reminders.Channel
import app.visionjar.reminders.ReminderReceiver
import app.visionjar.reminders.Reminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderReceiverTest {
    @Test fun systemNotificationsKeepSnoozeAndRescheduleSeparate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(NotificationManager::class.java)
        assumeTrue("Enable notifications on the test device", manager.areNotificationsEnabled())
        Reminders.channels(manager)
        for (channel in Channel.entries) {
            val key = "ui-test-${newId()}"
            val alert = Alert(channel, "example", 21000L, System.currentTimeMillis(),
                "VISIONJAR test", "Checking reminder controls", key)
            try {
                Reminders.post(context, manager, alert)
                val deadline = SystemClock.elapsedRealtime() + 10_000
                fun delivered() = manager.activeNotifications.firstOrNull { it.tag == key && it.id == Reminders.TAG }
                while (delivered() == null && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
                val displayed = checkNotNull(delivered()) { "Missing ${channel.name} notification" }.notification
                assertEquals(channel.name, displayed.channelId)
                assertEquals(Notification.VISIBILITY_PRIVATE, displayed.visibility)
                assertEquals(alert.title, displayed.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
                assertEquals(2, displayed.actions.size)
                val (snooze, action) = displayed.actions
                assertEquals("Snooze 10 min", snooze.title.toString())
                assertNotEquals(snooze.actionIntent, action.actionIntent)
                if (Build.VERSION.SDK_INT >= 31) {
                    assertTrue(snooze.actionIntent.isBroadcast)
                    assertTrue(action.actionIntent.isActivity)
                }
                if (channel == Channel.Water) {
                    assertEquals("Log water", action.title.toString())
                    assertEquals(displayed.contentIntent, action.actionIntent)
                } else {
                    assertEquals("Reschedule", action.title.toString())
                    assertNotEquals(displayed.contentIntent, action.actionIntent)
                }
            } finally {
                manager.cancel(key, Reminders.TAG)
            }
        }
    }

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
