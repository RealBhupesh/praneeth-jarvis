package app.visionjar

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.visionjar.data.*
import app.visionjar.model.*
import app.visionjar.reminders.Reminders
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

data class UiState(val plan: Planner, val settings: Settings, val now: ZonedDateTime) {
    val today = now.toLocalDate().day
    val minute = now.toLocalTime().minuteOfDay
    val tasks by lazy { plan.allTasks(today + 90) }
    val categories get() = (app.visionjar.model.categories + settings.customCategories +
        plan.records.todos.map { it.category } + plan.records.entries.map { it.step.category } +
        plan.records.routines.flatMap { r -> r.steps.map { it.category } }).distinct()
}

data class Destination(val channel: String, val day: Long, val id: String)

class VisionViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VisionApp
    private val store = app.store
    private val ticks = MutableStateFlow(ZonedDateTime.now())
    private val feedback = Channel<String>(Channel.BUFFERED)
    val messages = feedback.receiveAsFlow()
    val destination = MutableStateFlow<Destination?>(null)
    val restorePreview = MutableStateFlow<Backup?>(null)

    val state = combine(store.planner, store.settings, ticks, ::UiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun resume() {
        ticks.value = ZonedDateTime.now()
        Reminders.refresh(app)
    }

    suspend fun clockLoop() {
        while (currentCoroutineContext().isActive) {
            val now = ZonedDateTime.now()
            ticks.value = now
            delay(60_050L - now.second * 1000 - now.nano / 1_000_000)
        }
    }

    fun open(intent: Intent) {
        val channel = intent.getStringExtra("channel") ?: return
        val day = intent.getLongExtra("day", -1)
        if (day !in 0..47846) return
        destination.value = Destination(channel, day, intent.getStringExtra("target") ?: return)
    }

    fun message(text: String) { feedback.trySend(text) }

    private fun perform(
        success: String? = null,
        failure: String = "Couldn’t save changes. Please try again.",
        notify: Boolean = true,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            try {
                block()
                if (notify) Reminders.refresh(app)
                success?.let(::message)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message(failure)
            }
        }
    }

    fun edit(success: String? = null, change: suspend VisionDao.() -> Unit) =
        perform(success) { store.edit(change) }

    fun configure(change: (Settings) -> Settings) = perform { store.updateSettings(change) }

    fun status(entry: Entry, status: Status) = edit { put(entry.copy(status = status)) }

    fun complete(task: Todo, today: Long) = edit {
        put(task.copy(completed = if (task.completed == null) today else null))
    }

    fun drink(ml: Int) {
        val time = ZonedDateTime.now()
        edit("+$ml ml logged") { put(Drink(day = time.toLocalDate().day, minute = time.toLocalTime().minuteOfDay, ml = ml)) }
    }

    fun move(proposal: Proposal.Move) = perform("Moved to ${proposal.to.label()}", "Tasks changed. Please ask again.") {
        store.edit {
            val current = Planner(snapshot()).allTasks(proposal.to - 1).associateBy { it.id }
            for (task in proposal.tasks) {
                check(current[task.id] == task)
                put(task.copy(due = proposal.to, time = null, reminder = null))
            }
        }
    }

    fun backup(uri: Uri) = perform("Backup saved", "Couldn’t write this file.", false) {
        withContext(Dispatchers.IO) {
            val data = store.export().encode()
            requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(data) }
        }
    }

    fun preview(uri: Uri) = perform(failure = "Can’t read this VISIONJAR backup. Your data is unchanged.", notify = false) {
        restorePreview.value = withContext(Dispatchers.IO) {
            val text = requireNotNull(app.contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
                val chunk = CharArray(8192)
                buildString {
                    while (true) {
                        val n = reader.read(chunk)
                        if (n == -1) break
                        require(length + n <= 32 * 1024 * 1024)
                        append(chunk, 0, n)
                    }
                }
            }
            Backup.decode(text)
        }
    }

    fun restore() {
        val backup = restorePreview.value ?: return
        restorePreview.value = null
        perform("Backup restored", "Restore failed. Existing records were kept.") { store.restore(backup) }
    }
}
