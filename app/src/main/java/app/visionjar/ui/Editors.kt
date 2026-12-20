package app.visionjar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*

private val weekdayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private enum class Recurrence(val label: String, val days: Int?) {
    Daily("Daily", 127), Weekdays("Weekdays", 31), Weekends("Weekends", 96), Custom("Custom", null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineEditor(item: Routine, existing: Boolean) {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val pageSave = rememberPageSave()
    val today = state.today
    var routine by saved { item }
    var from by saved { maxOf(today, item.effective) }
    var recurrence by rememberSaveable {
        mutableStateOf(Recurrence.entries.firstOrNull { it.days == item.days } ?: Recurrence.Custom)
    }
    var replace by rememberSaveable { mutableStateOf(false) }
    val changes = state.plan.records.routines.filter { it.id == item.id && it.effective > from }
    fun save() {
        val anchor = if (!existing || item.interval != routine.interval) from else routine.anchor
        val saved = routine.copy(name = routine.name.trim(), anchor = anchor)
        pageSave.submit { vm.saveRoutine(saved, from, changes.isNotEmpty(), it) }
    }
    var editing by saved<Step?> { null }
    var confirmDelete by remember { mutableStateOf(false) }
    val steps = routine.steps.sortedBy { it.start ?: 1440 }
    val clashes = steps.flatMapIndexed { i, a ->
        steps.drop(i + 1).filter { b ->
            a.start != null && b.start != null &&
                a.start < b.start + b.duration && b.start < a.start + a.duration
        }.map { a.name to it.name }
    }
    val valid = routine.name.isNotBlank() && routine.days != 0 && routine.steps.isNotEmpty() && from >= today
    PageColumn(if (existing) "Edit routine" else "New routine", action = {
        if (existing) ActionIcon(Glyph.Trash, "Delete routine", Coral) { confirmDelete = true }
    }, footer = {
        Primary(if (existing) "Save routine" else "Create routine", enabled = valid && !pageSave.saving, icon = Glyph.Check) {
            if (changes.isNotEmpty()) replace = true else save()
        }
    }) {
        Field(routine.name, "Routine name") { routine = routine.copy(name = it) }
        Label("Repeats")
        Segments(Recurrence.entries, recurrence, { it.label }) {
            recurrence = it
            routine = routine.copy(days = it.days ?: routine.days)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            weekdayNames.forEachIndexed { index, name ->
                val on = routine.days and (1 shl index) != 0
                val shape = RoundedCornerShape(12.dp)
                Box(Modifier.weight(1f).heightIn(min = 46.dp).clip(shape)
                    .background(if (on) Cyan.copy(.15f) else Panel)
                    .border(1.dp, if (on) Cyan.copy(.52f) else Line, shape)
                    .toggleable(on, role = Role.Checkbox) {
                        recurrence = Recurrence.Custom
                        routine = routine.copy(days = routine.days xor (1 shl index))
                    }.semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
                    Text(name.take(2), color = if (on) Cyan else Muted, fontSize = 13.sp)
                }
            }
        }
        if (routine.days == 0) Body("Pick at least one day.", Amber)
        Select("Frequency", (1..4).toList(), routine.interval,
            show = { if (it == 1) "Every week" else "Every $it weeks" }) { routine = routine.copy(interval = it) }
        Pick(if (existing) "Apply changes from" else "Starts on", from.label("EEEE, MMM d, yyyy"),
            Modifier.fillMaxWidth(), datePicker(from, today) { from = it })
        if (changes.isNotEmpty()) Body("This will replace later changes scheduled for " +
            changes.sortedBy { it.effective }.joinToString { it.effective.label() } + ".", Amber)
        if (from < today) Body("Choose today or a later date. Past days keep their original routine.", Amber)
        else if (existing) Body("Earlier days, and anything you already completed, stay exactly as recorded.")
        if (existing) SwitchRow("Paused", routine.paused, "A paused routine creates no daily activities") {
            routine = routine.copy(paused = it)
        }

        Section("Activities", "Add") { editing = Step(start = 540, end = 600) }
        if (steps.isEmpty()) Glass { Empty("No activities yet", "Add the things you do on this kind of day.") }
        for (step in steps) Glass(padding = 10, onClick = { editing = step }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.width(70.dp)) {
                    Text(step.start?.let(::clock) ?: "Anytime", color = Ice, fontSize = 13.sp)
                    step.end?.let { Text(clock(it), color = Muted, fontSize = 11.sp) }
                }
                Column(Modifier.weight(1f)) {
                    Title(step.name, lines = 1)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(step.kind.label, step.kind.color)
                        if (step.reminder != null) Pill("Reminder", Amber)
                    }
                }
                ActionIcon(Glyph.Close, "Remove", Muted) { routine = routine.copy(steps = routine.steps - step) }
            }
        }
        if (clashes.isNotEmpty()) Body("Time conflicts · " + clashes.joinToString { "${it.first} & ${it.second}" }, Amber)
    }
    editing?.let { step ->
        StepDialog(step, dismiss = { editing = null }) { updated ->
            routine = routine.copy(steps = routine.steps.filterNot { it.id == updated.id } + updated)
            editing = null
        }
    }
    if (replace) Confirm("Replace scheduled changes?",
        "This version will apply from ${from.label()}. Later edits to this routine will be replaced. Earlier days are kept.",
        "Replace", { replace = false }, destructive = true) { save() }
    if (confirmDelete) Confirm("Delete ${item.name}?",
        "It stops generating activities from today. Your history and completion records are kept.", "Delete",
        { confirmDelete = false }, destructive = true) {
        vm.deleteRoutine(item, today)
        nav.pop()
    }
}

@Composable
private fun StepDialog(initial: Step, dismiss: () -> Unit, save: (Step) -> Unit) {
    var step by saved { initial }
    val valid = step.name.isNotBlank() && step.start != step.end
    AlertDialog(dismiss, title = { Heading(if (initial.name.isEmpty()) "Add activity" else "Edit activity") },
        confirmButton = { TextButton({ save(step.copy(name = step.name.trim())) }, enabled = valid) { Text("Save") } },
        dismissButton = { Link("Cancel", Muted, dismiss) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(step.name, "Name") { step = step.copy(name = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField("Start", step.start ?: 540, Modifier.weight(1f)) { step = step.copy(start = it) }
                    TimeField("End", step.end ?: 600, Modifier.weight(1f)) { step = step.copy(end = it) }
                }
                if (step.start == step.end) Body("End must differ from start.", Amber)
                Label("Type")
                Choices(listOf(Kind.Mandatory, Kind.Personal), step.kind, { if (it == Kind.Mandatory) "Mandatory" else "MY TIME" }) {
                    step = step.copy(kind = it)
                }
                Body(if (step.kind == Kind.Mandatory) "Counts towards daily completion." else "Free time. Never counted, never required.")
                Category(step.category) { step = step.copy(category = it) }
                Field(step.description, "Description (optional)", multiline = true) { step = step.copy(description = it) }
                Reminder(step.reminder) { step = step.copy(reminder = it) }
            }
        })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditor(item: Entry, existing: Boolean) {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val pageSave = rememberPageSave()
    var entry by saved { item }
    var confirmDelete by remember { mutableStateOf(false) }
    val step = entry.step
    val valid = step.name.isNotBlank() && (step.start == null || step.start != step.end)
    val conflicts = step.start?.let { start ->
        state.plan.conflicts(entry.day, start, step.duration, entry.id)
    }.orEmpty()
    fun update(change: (Step) -> Step) { entry = entry.copy(step = change(entry.step)) }
    PageColumn(when {
        entry.routineId != null -> "This day only"
        existing -> "Edit activity"
        else -> "New activity"
    }, action = {
        if (existing) ActionIcon(Glyph.Trash, "Delete", Coral) { confirmDelete = true }
    }, footer = {
        val changedTime = !existing || item.day != entry.day || item.step.start != step.start ||
            item.step.end != step.end || item.status == Status.Skipped
        ScheduleSaveButton("Save", valid, pageSave.saving,
            conflicts.takeIf { changedTime && entry.open }.orEmpty()) {
            val status = if (existing) "Updated" else "Added to ${if (entry.day == state.today) "today" else entry.day.label()}"
            val updated = entry.copy(step = step.copy(name = step.name.trim()))
            pageSave.submit { finished ->
                vm.edit(status, finished) {
                    if (existing) check(item in Planner(snapshot()).entries(item.day))
                    put(updated)
                }
            }
        }
    }) {
        if (entry.routineId != null) Glass(accent = Blue, glow = true, padding = 12) {
            Body("Part of ${entry.routineName}. Changes apply to ${entry.day.label()} only. The routine stays the same.", Ice)
        }
        Field(step.name, "Name") { n -> update { it.copy(name = n) } }
        Label("Type")
        Choices(Kind.entries, step.kind, { it.label }) { k -> update { it.copy(kind = k) } }
        Body(when (step.kind) {
            Kind.Mandatory -> "Counts towards today's completion."
            Kind.Personal -> "Free time. Never counted, never required."
            Kind.Event -> "An appointment or plan. Shown on your timeline, not scored."
        })
        DateField(entry.day) { entry = entry.copy(day = it) }
        SwitchRow("Fixed time", step.start != null, if (step.start == null) "Flexible: do it any time that day" else "") { on ->
            update { if (on) it.copy(start = 1080, end = 1140) else it.copy(start = null, end = null, reminder = null) }
        }
        if (step.start != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField("Start", step.start, Modifier.weight(1f)) { s ->
                    update { it.copy(start = s, end = (s + it.duration.coerceAtLeast(15)) % 1440) }
                }
                TimeField("End", step.end ?: step.start, Modifier.weight(1f)) { e -> update { it.copy(end = e) } }
            }
            if (step.start == step.end) Body("End must differ from start.", Amber)
            if (conflicts.isNotEmpty() && step.duration > 0) {
                ConflictOptions(entry.day, entry.id, step.start, step.duration, conflicts) { pick ->
                    entry = entry.copy(day = pick.day, step = step.copy(start = pick.start, end = pick.end % 1440))
                }
            }
            Reminder(step.reminder) { r -> update { it.copy(reminder = r) } }
        }
        Category(step.category) { c -> update { it.copy(category = c) } }
        Field(step.description, "Description (optional)", multiline = true) { d -> update { it.copy(description = d) } }
        if (existing && step.kind != Kind.Personal) {
            Label("Status")
            Choices(Status.entries, entry.status, { it.label() }) { entry = entry.copy(status = it) }
        }
    }
    if (confirmDelete) Confirm(if (entry.routineId != null) "Remove from this day?" else "Delete activity?",
        if (entry.routineId != null) "It is removed from ${entry.day.label()} only. The routine is unchanged." else "This cannot be undone.",
        "Remove", { confirmDelete = false }, destructive = true) {
        vm.edit("Removed") { if (item.routineId != null) put(item.copy(hidden = true)) else remove(item) }
        nav.pop()
    }
}

@Composable
fun AddScreen(date: Long) {
    val state = LocalState.current
    val nav = LocalNav.current
    val start = if (date == state.today) ((state.minute + 59) / 60 * 60).coerceAtMost(1380) else 540
    fun entry(kind: Kind, timed: Boolean = true, category: String = "Personal") = Page.EntryForm(Entry(day = date,
        step = Step(start = if (timed) start else null, end = if (timed) (start + 60) % 1440 else null, kind = kind, category = category)))
    PageColumn("Quick add") {
        Label("For ${if (date == state.today) "today" else date.label("EEEE, MMM d")}", Cyan)
        OptionRow(Glyph.Clock, "Find time", "See free slots for a task or appointment", Aqua) {
            nav.pop(); nav.push(Page.FindTime(date))
        }
        if (date >= state.today && state.plan.planningCandidates(state.today, state.minute, date, state.tasks).isNotEmpty()) {
            OptionRow(Glyph.Bolt, if (date == state.today) "Plan my day" else "Plan ${date.label()}",
                "Preview up to three tasks together", Cyan) {
                nav.pop(); nav.push(Page.PlanTasks(date))
            }
        }
        OptionRow(Glyph.Tasks, "Task", "Something to remember or accomplish", Amber) { nav.pop(); nav.push(Page.TaskForm(Todo(due = date))) }
        OptionRow(Glyph.Schedule, "Appointment or plan", "Unexpected plans, meetings, events", Blue) { nav.pop(); nav.push(entry(Kind.Event)) }
        OptionRow(Glyph.Bolt, "One-time activity", "Counts towards today's completion", Cyan) { nav.pop(); nav.push(entry(Kind.Mandatory)) }
        OptionRow(Glyph.Clock, "Flexible activity", "No fixed time, any time that day", Cyan) { nav.pop(); nav.push(entry(Kind.Mandatory, false)) }
        OptionRow(Glyph.Time, "MY TIME", "Plan or log something you enjoy", Lilac) { nav.pop(); nav.push(Page.MyTime(date)) }
        OptionRow(Glyph.Water, "Water", "Log a drink", Blue) { nav.pop(); nav.push(Page.Water) }
        OptionRow(Glyph.Routine, "Routine", "Create once, repeats automatically", Aqua) {
            nav.pop(); nav.push(Page.RoutineForm(Templates.routine(Templates.custom, state.today)))
        }
        OptionRow(Glyph.Voice, "Ask JARVIS", "“Add gym at 8 PM”", Cyan) { nav.pop(); nav.push(Page.AssistantPage) }
    }
}
