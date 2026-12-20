package app.visionjar

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.visionjar.data.*
import app.visionjar.model.*
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

data class UiState(val plan: Planner, val settings: Settings, val now: ZonedDateTime) {
    val today = now.toLocalDate().day
    val minute = now.toLocalTime().minuteOfDay
    val tasks by lazy { plan.taskList(today) }
    val categories get() = (app.visionjar.model.categories + settings.customCategories +
        plan.records.todos.map { it.category } + plan.records.entries.map { it.step.category } +
        plan.records.routines.flatMap { r -> r.steps.map { it.category } }).distinct()
}

data class Notice(val text: String, val undo: (() -> Unit)? = null)

data class Destination(val channel: String, val day: Long, val id: String, val reschedule: Boolean = false)

data class Chat(
    val fromUser: Boolean,
    val text: String,
    val proposal: Proposal? = null,
    val resolved: Boolean = false,
    val id: String = newId(),
)

/** The latest version of every routine that still exists, including those that start in the future. */
fun Records.currentRoutines(): List<Routine> = routines.groupBy { it.id }.values
    .map { versions -> versions.maxBy { it.effective } }.filterNot { it.deleted }.sortedBy { it.name.lowercase() }

class VisionViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VisionApp
    private val store = app.store
    private val ticks = MutableStateFlow(ZonedDateTime.now())
    private val feedback = Channel<Notice>(Channel.BUFFERED)
    val messages = feedback.receiveAsFlow()
    val destination = MutableStateFlow<Destination?>(null)
    val restorePreview = MutableStateFlow<Backup?>(null)
    val chat = MutableStateFlow(listOf(Chat(false,
        "At your service. Ask about your day or try “Move gym to tomorrow at 7 PM”. " +
            "I’ll ask before changing anything.")))

    val state = combine(store.planner, store.settings, ticks, ::UiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun resume() {
        ticks.value = ZonedDateTime.now()
        app.refreshReminders()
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
        destination.value = Destination(channel, day, intent.getStringExtra("target") ?: return,
            intent.getBooleanExtra("reschedule", false))
    }

    fun message(text: String) { feedback.trySend(Notice(text)) }

    private fun perform(
        success: String? = null,
        failure: String = "Couldn’t save changes. Please try again.",
        notify: Boolean = true,
        onError: (() -> Unit)? = null,
        finished: ((Boolean) -> Unit)? = null,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message(failure)
                onError?.invoke()
                finished?.invoke(false)
                return@launch
            }
            finished?.invoke(true)
            success?.let(::message)
            if (notify) try {
                app.refreshReminders()
            } catch (_: IllegalStateException) {
                message("Changes saved. Open the app again to refresh reminders.")
            }
        }
    }

    fun edit(success: String? = null, finished: ((Boolean) -> Unit)? = null, change: suspend VisionDao.() -> Unit) =
        perform(success, finished = finished) { store.edit(change) }

    fun configure(change: (Settings) -> Settings) = perform { store.updateSettings(change) }

    fun status(entry: Entry, status: Status) = edit {
        check(entry in Planner(snapshot()).entries(entry.day))
        put(entry.copy(status = status))
    }

    fun complete(task: Todo, today: Long) = edit {
        val current = currentTask(task)
        check(current.completed == task.completed)
        put(current.copy(completed = if (task.completed == null) today else null))
    }

    fun toggleCheck(task: Todo, index: Int) = edit {
        val current = currentTask(task)
        val item = task.checks[index]
        check(current.checks.getOrNull(index) == item)
        val updated = current.checks.toMutableList().apply { set(index, item.copy(done = !item.done)) }
        put(current.copy(checks = updated))
    }

    fun drink(ml: Int) {
        val time = ZonedDateTime.now()
        edit("+$ml ml logged") { put(Drink(day = time.toLocalDate().day, minute = time.toLocalTime().minuteOfDay, ml = ml)) }
    }

    fun reschedule(slot: Opening, entry: Entry?, task: Todo?, buffer: Int, finished: (Boolean) -> Unit) =
        perform(failure = "That time or item changed. Please choose a free slot again.", finished = finished) {
            lateinit var undo: UndoMove
            store.edit {
                val now = ZonedDateTime.now()
                undo = if (entry != null) moveEntry(entry, slot, now, buffer)
                    else moveTask(requireNotNull(task), slot, now, buffer)
            }
            feedback.send(Notice("Moved to ${slot.day.label("MMM d")} at ${clock(slot.start)}") {
                perform("Move undone", "The item changed after moving. No changes made.") { store.edit(undo) }
            })
        }

    fun scheduleTasks(moves: List<TaskMove>, buffer: Int, finished: (Boolean) -> Unit) =
        perform(failure = "Your plan changed. Review the suggested times again.", finished = finished) {
            lateinit var undo: UndoMove
            store.edit { undo = moveTogether(moves, ZonedDateTime.now(), buffer) }
            val label = if (moves.size == 1) "1 task" else "${moves.size} tasks"
            feedback.send(Notice("Scheduled $label for ${moves.first().slot.day.label()}") {
                perform("Plan undone", "Tasks changed since scheduling. No changes made.") { store.edit(undo) }
            })
        }

    fun ask(text: String) {
        val current = state.value ?: return
        val answer = Assistant(current.plan, current.today, current.minute, current.now.zone).ask(text)
        chat.update { it + Chat(true, text.trim()) + Chat(false, answer.message, answer.proposal) }
    }

    fun dismissProposal(item: Chat) {
        chat.update { list -> list.map { if (it.id == item.id) it.copy(resolved = true) else it } }
    }

    /** Proposals only take effect here, after the user explicitly confirms them. */
    fun resolve(item: Chat, accept: Boolean) {
        if (chat.value.none { it.id == item.id && !it.resolved }) return
        val proposal = item.proposal ?: return
        dismissProposal(item)
        if (proposal is Proposal.Review || proposal is Proposal.Find) return
        fun reply(message: String) = chat.update { if (it.any { row -> row.id == item.id }) it + Chat(false, message) else it }
        if (!accept) {
            reply("Understood. Nothing was changed.")
            return
        }
        perform(failure = "Please check your plan and try again.",
            onError = {
                chat.update { list -> list.map { if (it.id == item.id) it.copy(resolved = false) else it } }
                reply("I couldn’t save that. Please check the current schedule and try again.")
            }) {
            val now = ZonedDateTime.now()
            var restore: UndoMove? = null
            store.edit {
                if (proposal is Proposal.Appointment || proposal is Proposal.NewTask) {
                    check(Planner(snapshot()).draftIssue(
                        proposal, now.toLocalDate().day, now.toLocalTime().minuteOfDay, now.zone,
                    ) == null)
                }
                when (proposal) {
                    is Proposal.Appointment -> put(proposal.entry)
                    is Proposal.NewTask -> put(proposal.todo)
                    is Proposal.Move -> {
                        restore = deferToTomorrow(proposal.tasks, proposal.to, now.toLocalDate().day)
                    }
                    is Proposal.Water -> put(Drink(day = now.toLocalDate().day, minute = now.toLocalTime().minuteOfDay, ml = proposal.ml))
                    is Proposal.Review, is Proposal.Find -> Unit
                }
            }
            reply("Done.")
            restore?.let { undo ->
                feedback.send(Notice("Moved to tomorrow") {
                    perform("Move undone", "Tasks changed since moving. No changes made.") {
                        store.edit(undo)
                        reply("I restored the previous deadlines, times and reminders.")
                    }
                })
            }
        }
    }

    fun clearChat() { chat.value = chat.value.take(1) }

    /** Saving creates a new version from [from], so earlier days keep the routine they actually had. */
    fun saveRoutine(routine: Routine, from: Long, replaceLater: Boolean, finished: (Boolean) -> Unit) = edit("Routine saved", finished) {
        check(from >= java.time.LocalDate.now().day)
        saveFrom(routine, from, replaceLater)
    }

    fun pauseRoutine(routine: Routine, today: Long) = edit(if (routine.paused) "Routine resumed" else "Routine paused") {
        setPaused(routine, today, !routine.paused)
    }

    fun deleteRoutine(routine: Routine, today: Long) = edit("Routine deleted. History is kept.") {
        stopRoutine(routine, today)
    }

    fun setGoal(day: Long, ml: Int) = edit("Daily target set to $ml ml") { put(Goal(day, ml)) }

    fun loadSamples() = perform("Sample data loaded") {
        val today = java.time.LocalDate.now().day
        store.edit { removeSamples(); insertSamples(Samples.create(today)) }
    }

    fun removeSamples() = perform("Sample data removed") { store.edit { removeSamples() } }

    fun finishOnboarding(title: String, templates: List<Templates.Template>, goal: Int, samples: Boolean, notify: Boolean) =
        perform {
            val today = java.time.LocalDate.now().day
            store.edit {
                templates.forEach { put(Templates.routine(it, today)) }
                put(Goal(today, goal))
                if (samples) insertSamples(Samples.create(today))
            }
            store.updateSettings { it.copy(onboarded = true, title = title.ifBlank { "Sir" }, notifications = notify) }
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
        perform("Backup restored", "Restore failed. Existing records were kept.") {
            store.restore(backup)
            clearChat()
        }
    }
}
