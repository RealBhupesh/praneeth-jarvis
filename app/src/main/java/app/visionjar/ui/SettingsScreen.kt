package app.visionjar.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.visionjar.model.*
import java.time.LocalDate

/** Turns notifications on, asking Android for permission first where required. */
@Composable
fun rememberNotificationSwitch(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> onResult(granted) }
    return {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else onResult(true)
    }
}

@Composable
fun SettingsScreen() {
    val state = LocalState.current
    val vm = LocalVm.current
    val context = LocalContext.current
    val settings = state.settings
    var title by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(false) }
    var removeSamples by remember { mutableStateOf(false) }
    val preview by vm.restorePreview.collectAsStateWithLifecycle()
    val enable = rememberNotificationSwitch { granted ->
        vm.configure { it.copy(notifications = granted) }
        if (!granted) vm.message("Notifications are blocked. You can allow them in Android settings.")
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::backup)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::preview) }
    val systemBlocked = settings.notifications &&
        !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    PageColumn("Settings") {
        Section("Profile")
        Glass(padding = 6) {
            OptionRow(Glyph.Voice, "How JARVIS addresses you", settings.title) { title = true }
        }

        Section("Notifications")
        Glass {
            SwitchRow("Notifications", settings.notifications, "Only the reminders you set. Never spammy.") { on ->
                if (on) enable() else vm.configure { it.copy(notifications = false) }
            }
            if (systemBlocked) {
                Body("Android is blocking notifications for VISIONJAR.", Amber)
                Link("Open Android notification settings", Amber) {
                    context.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }
            if (settings.notifications) {
                SwitchRow("Routine activities", settings.activities, "Uses each activity's reminder setting") { v -> vm.configure { it.copy(activities = v) } }
                SwitchRow("Tasks and deadlines", settings.tasks, "Uses each task's reminder setting") { v -> vm.configure { it.copy(tasks = v) } }
                SwitchRow("High-priority deadlines", settings.highPriority, "Remind on the due date even without a reminder") { v ->
                    vm.configure { it.copy(highPriority = v) }
                }
                Select("Water reminders", listOf(0, 2, 3, 4), settings.waterHours,
                    show = { if (it == 0) "Off" else "Every $it hours, 9 AM – 8 PM (stops at target)" }) { v ->
                    vm.configure { it.copy(waterHours = v) }
                }
                Body("Snooze for 10 minutes, reschedule from the notification, or swipe to dismiss. Android may delay reminders to save battery.")
            }
        }

        Section("Water")
        Glass(padding = 6) {
            OptionRow(Glyph.Water, "Daily target", ml(state.plan.goal(state.today)), Blue) { target = true }
        }

        if (settings.customCategories.isNotEmpty()) {
            Section("Custom categories")
            Glass {
                for (name in settings.customCategories) Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(name, Ice, Modifier.weight(1f))
                    ActionIcon(Glyph.Close, "Remove $name", Muted) {
                        vm.configure { it.copy(customCategories = it.customCategories - name) }
                    }
                }
                Body("Removing a category keeps it on items that already use it.")
            }
        }

        Section("Backup & restore")
        Glass(padding = 6) {
            OptionRow(Glyph.Save, "Back up to a file", "Routines, history, tasks, water and settings") {
                save.launch("visionjar-${LocalDate.now()}.json")
            }
            OptionRow(Glyph.Restore, "Restore from a file", "You'll see what's inside before anything changes", Amber) {
                open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }

        Section("Sample data")
        Glass {
            val present = Samples.present(state.plan.records)
            Body(if (present) "Demo routines, tasks and history are loaded. Your own data is kept separately."
                else "Load a demo Office Day, Weekend routine, tasks and two weeks of history to explore.")
            if (present) OutlinedButton({ removeSamples = true }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("Remove sample data", color = Coral)
            } else OutlinedButton(vm::loadSamples, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Load sample data") }
        }

        Section("About")
        Glass {
            Title("VISIONJAR 1.0")
            Body("Your Routine. Your Responsibilities. Your Time.\nInspired by JARVIS. Designed for real life.\n\n" +
                "Everything is stored on this device and works offline. The assistant runs locally; no account or AI service is required.")
        }
    }
    if (title) InputDialog("How should JARVIS address you?", "e.g. Sir, Boss, your name", settings.title, dismiss = { title = false }) { text ->
        vm.configure { it.copy(title = text.take(40)) }
    }
    if (target) InputDialog("Daily water target", "Target in ml", state.plan.goal(state.today).toString(), 500..10000, { target = false }) {
        vm.setGoal(state.today, it.toInt())
    }
    if (removeSamples) Confirm("Remove sample data?", "Only demo items are removed. Anything you created stays.", "Remove",
        { removeSamples = false }, true) { vm.removeSamples() }
    preview?.let { backup ->
        val r = backup.records
        Confirm("Restore this backup?",
            "It contains ${r.routines.distinctBy { it.id }.size} routines, ${r.todos.size} tasks, ${r.entries.size} activity records and " +
                "${r.drinks.size} water logs.\n\nAll current data on this device will be replaced.",
            "Replace & restore", { vm.restorePreview.value = null }, destructive = true) { vm.restore() }
    }
}
