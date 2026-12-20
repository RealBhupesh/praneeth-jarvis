package app.visionjar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.visionjar.currentRoutines
import app.visionjar.model.*

@Composable
fun TasksScreen() {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val today = state.today
    val now = state.minute
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val view = nav.route.tasks
    val all = state.tasks.filter { category == null || it.category == category }
    val open = all.filter { it.completed == null }
    val list = when (view) {
        TaskView.Today -> open.filter { it.due == today } + all.filter { it.completed != null && it.due == today }
        // A repeating series shows only its next occurrence here, not 90 copies.
        TaskView.Upcoming -> open.filter { (it.due ?: 0) > today }.distinctBy { it.series ?: it.id }
        TaskView.Pending -> open.filter { it.due == null || it.due <= today }
        TaskView.Overdue -> open.filter { it.overdue(today, now) }
        TaskView.Completed -> all.filter { it.completed != null }.sortedByDescending { it.completed }
    }
    TabColumn {
        TabTitle("Tasks") { nav.push(Page.TaskForm(Todo(due = today))) }
        Choices(TaskView.entries, view, { v ->
            val count = when (v) {
                TaskView.Today -> open.count { it.due == today }
                TaskView.Overdue -> open.count { it.overdue(today, now) }
                TaskView.Pending -> open.count { it.due == null || it.due <= today }
                else -> 0
            }
            if (count > 0) "${v.name} · $count" else v.name
        }) { nav.tasks(it) }
        Choices(listOf<String?>(null) + state.categories, category, { it ?: "All categories" }) { category = it }
        if (list.isEmpty()) Glass {
            Empty(when (view) {
                TaskView.Today -> "Nothing due today"
                TaskView.Upcoming -> "Nothing upcoming"
                TaskView.Pending -> "All clear"
                TaskView.Overdue -> "Nothing overdue. Well done."
                TaskView.Completed -> "No completed tasks yet"
            }, if (view == TaskView.Completed) "" else "Tap + to add anything you need to remember.")
        }
        var last: Long? = -1
        for (task in list) {
            if (view == TaskView.Upcoming && task.due != last) {
                last = task.due
                Label(task.due?.let { if (it == today + 1) "Tomorrow" else it.label("EEEE, MMM d") } ?: "", Cyan)
            }
            TaskRow(task, today, now, { vm.complete(task, today) }) { nav.edit(task) }
        }
        if (view == TaskView.Overdue && list.isNotEmpty()) {
            OutlinedButton({ nav.push(Page.AssistantPage); vm.ask("Move my unfinished tasks to tomorrow") },
                Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) { Text("Move unfinished to tomorrow…") }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditor(item: Todo, existing: Boolean) {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    // Editing a repeating occurrence can target that day or the whole series.
    val template = item.series?.let { id -> state.plan.records.todos.find { it.id == id } }
    var task by saved { item }
    var series by rememberSaveable { mutableStateOf(false) }
    var newCheck by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val routines = state.plan.records.currentRoutines()
    val valid = task.title.isNotBlank()
    fun save() {
        val clean = task.copy(title = task.title.trim(), description = task.description.trim(),
            reminder = if (task.due == null) null else task.reminder,
            time = if (task.due == null) null else task.time,
            repeat = if (task.due == null) Repeat.None else task.repeat)
        vm.edit(if (existing) "Task updated" else "Task added") { put(clean) }
        nav.pop()
    }
    PageColumn(if (existing) "Edit task" else "New task", action = {
        if (existing) ActionIcon(Glyph.Trash, "Delete", Coral) { confirmDelete = true }
    }, footer = { Primary(if (existing) "Save changes" else "Add task", enabled = valid, icon = Glyph.Check) { save() } }) {
        if (template != null && existing) {
            Glass(accent = Blue, glow = true, padding = 12) {
                SwitchRow("Edit the whole series", series, "Off: change only ${item.due?.label() ?: "this one"}") { on ->
                    series = on
                    task = if (on) template else item
                }
            }
        }
        Field(task.title, "What do you need to do?") { task = task.copy(title = it) }
        Field(task.description, "Notes (optional)", multiline = true) { task = task.copy(description = it) }
        Label("Priority")
        Choices(Priority.entries, task.priority) { task = task.copy(priority = it) }
        Category(task.category) { task = task.copy(category = it) }

        Glass(padding = 12) {
            SwitchRow("Deadline", task.due != null, task.due?.label("EEEE, MMM d") ?: "No date") { on ->
                task = task.copy(due = if (on) state.today else null)
            }
            task.due?.let { due ->
                DateField(due, "Due") { task = task.copy(due = it) }
                SwitchRow("Scheduled time", task.time != null, task.time?.let { "Appears on your timeline at ${clock(it)}" } ?: "Any time that day") { on ->
                    task = task.copy(time = if (on) 540 else null)
                }
                task.time?.let { time ->
                    TimeField("At", time, Modifier.fillMaxWidth()) { t -> task = task.copy(time = t) }
                    DurationControl(task.minutes) { task = task.copy(minutes = it) }
                    val collisions = state.plan.conflicts(due, time, task.minutes, task.id)
                    if (collisions.isNotEmpty()) {
                        ConflictOptions(due, task.id, task.minutes, collisions) { pick -> task = task.movedTo(pick) }
                    }
                }
                Reminder(task.reminder) { task = task.copy(reminder = it) }
                if (!existing || series || task.series == null) {
                    Label("Repeat")
                    Choices(Repeat.entries, task.repeat, { if (it == Repeat.None) "Once" else it.name }) { task = task.copy(repeat = it) }
                }
            }
        }

        Section("Subtasks & checklist")
        task.checks.forEachIndexed { index, check ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tick(check.done, Aqua) {
                    task = task.copy(checks = task.checks.toMutableList().also { it[index] = check.copy(done = !check.done) })
                }
                Body(check.label, if (check.done) Muted else Ice, Modifier.weight(1f))
                ActionIcon(Glyph.Close, "Remove", Muted) {
                    task = task.copy(checks = task.checks.toMutableList().also { it.removeAt(index) })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(newCheck, "Add a step", Modifier.weight(1f)) { newCheck = it }
            ActionIcon(Glyph.Plus, "Add step", Cyan, true) {
                if (newCheck.isNotBlank()) {
                    task = task.copy(checks = task.checks + Check(newCheck.trim()))
                    newCheck = ""
                }
            }
        }

        if (routines.isNotEmpty()) {
            Select("Linked routine", listOf<String?>(null) + routines.map { it.id }, task.routineId,
                show = { id -> routines.find { it.id == id }?.name ?: "None" }) { task = task.copy(routineId = it) }
        }
        if (existing && task.completed != null) Body("Completed ${task.completed!!.label()}", Aqua)
    }
    if (confirmDelete) Confirm("Delete task?", when {
        series -> "The whole series is removed. Completed occurrences stay in your history."
        item.series != null -> "Only this occurrence is removed."
        else -> "This cannot be undone."
    }, "Delete", { confirmDelete = false }, destructive = true) {
        vm.edit("Task deleted") {
            when {
                series && template != null -> remove(template)
                item.series != null -> put(item.copy(hidden = true))
                else -> remove(item)
            }
        }
        nav.pop()
    }
}
