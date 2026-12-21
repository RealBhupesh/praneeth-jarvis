package app.visionjar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.visionjar.currentRoutines
import app.visionjar.data.currentTask
import app.visionjar.data.deleteTask
import app.visionjar.model.*

@Composable
fun TasksScreen() {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val today = state.today
    val now = state.minute
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var priority by rememberSaveable { mutableStateOf<Priority?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val view = nav.route.tasks
    val filtered = category != null || priority != null || query.isNotBlank()
    val tasks = remember(state, category, priority, query) {
        val term = query.trim()
        state.tasks.filter {
            (category == null || it.category == category) && (priority == null || it.priority == priority) &&
                (term.isEmpty() || it.title.contains(term, true) || it.description.contains(term, true) ||
                    it.checks.any { step -> step.label.contains(term, true) })
        }
    }
    val open = tasks.filter { it.completed == null }
    val due = tasks.filter { it.due == today }
    val overdue = open.filter { it.overdue(today, now) }
    val list = when (view) {
        TaskView.Today -> due.sortedBy { it.completed != null }
        TaskView.Upcoming -> open.filter { (it.due ?: 0) > today }
        TaskView.Pending -> open.filter { it.due == null || it.due <= today }
        TaskView.Overdue -> overdue
        TaskView.Completed -> tasks.filter { it.completed != null }.sortedByDescending { it.completed }
    }
    val scroll = rememberLazyListState()
    val planningDay = if (view == TaskView.Upcoming) list.firstOrNull { it.time == null }?.due else today
    val canPlan = !filtered && view != TaskView.Completed && planningDay != null &&
        state.tasks.readyToPlan(today, now, planningDay).isNotEmpty()
    LaunchedEffect(view, category, priority, query, showFilters) { scroll.scrollToItem(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading("TASKS", 30, modifier = Modifier.weight(1f))
            ActionIcon(Glyph.Settings, "Filter tasks", if (filtered || showFilters) Cyan else Muted, filtered) {
                showFilters = !showFilters
            }
            ActionIcon(Glyph.Plus, "New task", Cyan, true) { nav.push(Page.TaskForm(Todo(due = today))) }
        }
        LazyColumn(Modifier.fillMaxSize(), state = scroll,
            contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (showFilters) item {
                Glass(padding = 12) {
                    Field(query, "Search tasks and checklists") { query = it }
                    Select("Category", listOf<String?>(null) + state.categories, category,
                        show = { it ?: "All categories" }) { category = it }
                    Select("Priority", listOf<Priority?>(null) + Priority.entries, priority,
                        show = { it?.name ?: "All priorities" }) { priority = it }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Link("Clear filters", Muted) { query = ""; category = null; priority = null }
                        Link("Show results") { showFilters = false }
                    }
                }
            } else if (filtered) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(listOfNotNull(query.takeIf { it.isNotBlank() }, category, priority?.name)
                        .joinToString(" · "), Cyan, Modifier.weight(1f), lines = 2)
                    Link("Clear filters") { query = ""; category = null; priority = null }
                }
            }
            item {
                TaskCounts(view, due, overdue.size, nav::tasks)
                Spacer(Modifier.height(10.dp))
                Segments(listOf(TaskView.Pending, TaskView.Upcoming, TaskView.Completed), view, select = nav::tasks)
            }
            if (canPlan) item {
                Row(Modifier.fillMaxWidth().clip(Corners).background(Blue.copy(.10f))
                    .clickable { nav.push(Page.PlanTasks(planningDay)) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Glyph.Bolt, null, Modifier.size(21.dp), Cyan)
                    Column(Modifier.weight(1f)) {
                        Title(when (planningDay) {
                            today -> "Plan my day"
                            today + 1 -> "Plan tomorrow"
                            else -> "Plan ${planningDay.label()}"
                        }, color = Cyan)
                        if (LocalDensity.current.fontScale < 1.25f) Body("Find space for pending tasks")
                    }
                    Icon(Glyph.Right, null, Modifier.size(17.dp), Blue)
                }
            }
            item { Label("${view.name} · ${list.size}", modifier = Modifier.padding(top = 6.dp)) }
            if (list.isEmpty()) item {
                Glass {
                    Empty(if (filtered) "No matching tasks" else when (view) {
                        TaskView.Today -> "Nothing due today"
                        TaskView.Upcoming -> "Nothing upcoming"
                        TaskView.Pending -> "All clear"
                        TaskView.Overdue -> "Nothing overdue. Well done."
                        TaskView.Completed -> "No completed tasks yet"
                    }, when {
                        filtered -> "Try a different search or clear your filters."
                        view == TaskView.Completed -> ""
                        else -> "Tap + to add anything you need to remember."
                    })
                }
            }
            if (view == TaskView.Overdue && list.isNotEmpty() && !filtered) item {
                OutlinedButton({ nav.push(Page.AssistantPage); vm.ask("Move overdue tasks to tomorrow") },
                    Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) {
                    Text("Move overdue tasks to tomorrow…")
                }
            }
            itemsIndexed(list, key = { _, task -> task.id }) { index, task ->
                if (view == TaskView.Upcoming && task.due != list.getOrNull(index - 1)?.due) {
                    Label(task.due?.let { if (it == today + 1) "Tomorrow" else it.label("EEEE, MMM d") }.orEmpty(),
                        Cyan, Modifier.padding(bottom = 8.dp))
                }
                TaskRow(task, today, now, { vm.complete(task, today) }) { nav.edit(task) }
            }
        }
    }
}

@Composable
private fun TaskCounts(view: TaskView, today: List<Todo>, overdue: Int, select: (TaskView) -> Unit) {
    val done = today.count { it.completed != null }
    val compact = LocalDensity.current.fontScale >= 1.25f
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glass(Modifier.weight(1f).fillMaxHeight(), glow = view == TaskView.Today, padding = 13,
            onClick = { select(TaskView.Today) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudRing(done.toFloat() / today.size.coerceAtLeast(1), Modifier.size(24.dp), detailed = false) {
                    if (done > 0 && done == today.size) Icon(Glyph.Check, null, Modifier.size(14.dp), Aqua)
                }
                Title("Today", color = Cyan)
            }
            Heading("${today.size - done} left", 24)
            if (!compact) Body("$done of ${today.size} done")
        }
        val accent = if (overdue > 0) Coral else Aqua
        Glass(Modifier.weight(1f).fillMaxHeight(), accent, glow = view == TaskView.Overdue, padding = 13,
            onClick = { select(TaskView.Overdue) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Glyph.Clock, null, Modifier.size(21.dp), accent)
                Title("Overdue", color = accent)
            }
            Heading("$overdue ${if (overdue == 1) "task" else "tasks"}", 24)
            if (!compact) Body(if (overdue > 0) "Review" else "All clear")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditor(item: Todo, existing: Boolean) {
    val state = LocalState.current
    val vm = LocalVm.current
    // Keep the exact rule that the user started editing for the transaction's stale check.
    val template = saved {
        item.series?.let { id -> state.plan.records.todos.find { it.id == id && it.repeat != Repeat.None } }
    }.value
    var task by saved { item }
    var series by rememberSaveable { mutableStateOf(false) }
    var newCheck by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val routines = state.plan.records.currentRoutines()
    val valid = task.title.isNotBlank()
    val pageSave = rememberPageSave()
    val sourceId = if (series) "${task.id}:${task.due}" else task.id
    val collisions = task.due?.let { due ->
        task.time?.let { time -> state.plan.conflicts(due, time, task.minutes, sourceId) }
    }.orEmpty()
    val baseline = if (series) template else item
    val changedTime = !existing || baseline?.due != task.due || baseline?.time != task.time ||
        baseline?.minutes != task.minutes
    fun save() {
        val editingSeries = series
        val clean = task.copy(title = task.title.trim(), description = task.description.trim(),
            checks = if (newCheck.isBlank()) task.checks else task.checks + Check(newCheck.trim()),
            reminder = if (task.due == null) null else task.reminder,
            time = if (task.due == null) null else task.time,
            repeat = if (task.due == null) Repeat.None else task.repeat)
        pageSave.submit { finished ->
            vm.edit(if (existing) "Task updated" else "Task added", finished) {
                if (existing) {
                    if (editingSeries) check(template in todos()) else check(currentTask(item) == item)
                }
                put(clean)
            }
        }
    }
    PageColumn(if (existing) "Edit task" else "New task", action = {
        if (existing) ActionIcon(Glyph.Trash, "Delete", Coral) { confirmDelete = true }
    }, footer = {
        ScheduleSaveButton(if (existing) "Save changes" else "Add task", valid, pageSave.saving,
            collisions.takeIf { changedTime && task.completed == null }.orEmpty(), ::save)
    }) {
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
        Segments(Priority.entries, task.priority) { task = task.copy(priority = it) }
        Category(task.category) { task = task.copy(category = it) }
        DurationControl(task.minutes) { task = task.copy(minutes = it) }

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
                }
            }
            if (task.completed == null && !series) {
                EditorTimes(task.due ?: state.today, sourceId, task.time.takeIf { task.due != null },
                    task.minutes, collisions) { pick -> task = task.movedTo(pick) }
            } else if (collisions.isNotEmpty()) {
                Body("Overlaps " + collisions.joinToString { it.name }, Amber)
            }
            if (task.due != null) {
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
                Tick(check.done, Aqua, label = check.label) {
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
    if (confirmDelete) Confirm(if (series) "Delete whole series?" else "Delete task?", when {
        series -> "All unfinished occurrences will be removed, including moved ones. Completed tasks stay in your history."
        template != null -> "Only this occurrence is removed."
        else -> "This cannot be undone."
    }, "Delete", { confirmDelete = false }, destructive = true) {
        val wholeSeries = series
        pageSave.submit { finished ->
            vm.edit(if (wholeSeries) "Series deleted" else "Task deleted", finished) {
                deleteTask(item, if (wholeSeries) checkNotNull(template) else null)
            }
        }
    }
}
