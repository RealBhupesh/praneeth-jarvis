package app.visionjar.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.*
import app.visionjar.R
import app.visionjar.VisionApp
import app.visionjar.model.Delivery
import app.visionjar.model.Planner
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Reminders {
    private const val WATCH = "visionjar.periodic"
    private const val NEXT = "visionjar.next"
    private const val REFRESH = "visionjar.refresh"
    const val TAG = 10
    const val SNOOZE = "app.visionjar.SNOOZE"

    fun refresh(context: Context): Operation =
        WorkManager.getInstance(context).enqueueUniqueWork(
            REFRESH, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RefreshWorker>().build(),
        )

    internal fun setReceiverEnabled(context: Context, enabled: Boolean) {
        val component = ComponentName(context, ReminderReceiver::class.java)
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val pm = context.packageManager
        if (pm.getComponentEnabledSetting(component) != state) {
            pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }

    fun schedule(context: Context, enabled: Boolean, next: Long?) {
        val work = WorkManager.getInstance(context)
        if (enabled) {
            work.enqueueUniquePeriodicWork(
                WATCH, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).build(),
            )
        } else work.cancelUniqueWork(WATCH)
        if (next == null) work.cancelUniqueWork(NEXT)
        else work.enqueueUniqueWork(
            NEXT, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WakeWorker>()
                .setInitialDelay((next - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS).build(),
        )
    }

    fun channels(manager: NotificationManager) {
        for (channel in Channel.entries) manager.createNotificationChannel(
            NotificationChannel(channel.name, channel.label, NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun post(context: Context, manager: NotificationManager, alert: Alert) {
        val uri = Uri.Builder().scheme("visionjar").authority("alert").appendPath(alert.key).build()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        fun destination(reschedule: Boolean) = PendingIntent.getActivity(
            context, 0,
            context.packageManager.getLaunchIntentForPackage(context.packageName)!!.apply {
                // Distinct URIs stop an action from changing the content intent's extras.
                data = if (reschedule) uri.buildUpon().appendPath("reschedule").build() else uri
                putExtra("channel", alert.channel.name)
                putExtra("day", alert.day)
                putExtra("target", alert.target)
                putExtra("reschedule", reschedule)
            }, flags,
        )
        val open = destination(false)
        val snooze = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java).setAction(SNOOZE).setData(uri), flags,
        )
        val notification = NotificationCompat.Builder(context, alert.channel.name)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(alert.title).setContentText(alert.detail)
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, "Snooze 10 min", snooze)
            .addAction(0, if (alert.channel == Channel.Water) "Log water" else "Reschedule",
                if (alert.channel == Channel.Water) open else destination(true))
            .build()
        manager.notify(alert.key, TAG, notification)
    }
}

// A separate wake request lets an edit replace the next alarm without cancelling
// the worker that is currently reconciling delivered notifications.
class WakeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Reminders.refresh(applicationContext)
        return Result.success()
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = lock.withLock {
        val context = applicationContext
        val store = (context as VisionApp).store
        val manager = context.getSystemService(NotificationManager::class.java)
        try {
            val settings = store.settings.first()
            Reminders.setReceiverEnabled(context, settings.notifications)
            val now = ZonedDateTime.now()
            val millis = now.toInstant().toEpochMilli()
            val enabled = settings.notifications && manager.areNotificationsEnabled()
            val queue = if (enabled) {
                Reminders.channels(manager)
                Planner(store.dao.snapshot()).alerts(settings, now, store.dao.deliveries())
            } else Queue(emptyList(), emptyList(), null)
            for (old in manager.activeNotifications) {
                if (old.id == Reminders.TAG && queue.live.none { it.key == old.tag }) manager.cancel(old.tag, old.id)
            }
            for (alert in queue.due) {
                Reminders.post(context, manager, alert)
                store.dao.put(Delivery(alert.key, millis))
            }
            store.dao.prune(millis - TimeUnit.DAYS.toMillis(5))
            Reminders.schedule(context, enabled, queue.next)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object { private val lock = Mutex() }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = if (intent.action == Reminders.SNOOZE) intent.data?.lastPathSegment ?: return else null
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Keep the receiver alive until WorkManager has persisted the refresh request.
                withTimeout(8_000) {
                    if (key != null) {
                        val now = System.currentTimeMillis()
                        (app as VisionApp).store.dao.put(Delivery(key, now, now + 600_000L))
                        app.getSystemService(NotificationManager::class.java).cancel(key, Reminders.TAG)
                    }
                    Reminders.refresh(app).await()
                }
            } catch (e: Exception) {
                Log.w("ReminderReceiver", "Could not refresh reminders. The periodic worker will retry.", e)
            } finally {
                pending.finish()
            }
        }
    }
}
