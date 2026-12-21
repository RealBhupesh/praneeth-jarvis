package app.visionjar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.visionjar.model.*

@Composable
fun PlanTasksScreen(initialDay: Long?) {
    val ui = LocalState.current
    val vm = LocalVm.current
    val save = rememberPageSave()
    val today = ui.today
    var day by rememberSaveable(today) { mutableLongStateOf(maxOf(today, initialDay ?: today)) }
    val eligible = remember(ui, day) { ui.plan.planningCandidates(today, ui.minute, day, ui.tasks) }
    var chosen by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var period by rememberSaveable { mutableStateOf(PartOfDay.Any) }
    var gap by rememberSaveable { mutableStateOf(true) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val calendar = datePicker(day, today) { day = it }
    val dayLabel = when (day) { today -> "today"; today + 1 -> "tomorrow"; else -> day.label() }
    val buffer = if (gap) 10 else 0
    val from = if (day == today) ui.minute + 1 else 0
    val selected = remember(ui, day, period, buffer, chosen, eligible) {
        chosen?.let { ids -> eligible.filter { it.id in ids } }
            ?: ui.plan.suggestTasks(day, from, eligible, period, buffer, ui.now.zone)
    }
    val moves = remember(ui, day, period, selected, buffer) {
        // Start on a quarter hour and fall back to the exact minute for a tight window.
        val rounded = (from + 14) / 15 * 15
        val slots = ui.plan.planDay(day, rounded, selected, period, buffer, ui.now.zone)
        if (slots.size == selected.size || rounded == from) slots
        else ui.plan.planDay(day, from, selected, period, buffer, ui.now.zone)
    }
    val unplaced = selected.filter { task -> moves.none { it.task.id == task.id } }
    val alternative = remember(ui, day, period, selected, buffer, moves.size) {
        // A preview on another day must keep the very same tasks eligible.
        if (unplaced.isEmpty() || selected.any { (it.due ?: today) > today }) null
        else (day + 1..minOf(day + 7, 47846L)).firstOrNull { date ->
            ui.plan.planDay(date, 0, selected, period, buffer, ui.now.zone).size > moves.size
        }
    }
    val count = if (moves.size == 1) "1 task" else "${moves.size} tasks"
    PageLayout("Plan my day", footer = {
        Primary(when {
            save.saving -> "Scheduling…"
            moves.isEmpty() -> "No tasks to schedule"
            else -> "Schedule $count for $dayLabel"
        }, icon = Glyph.Check, enabled = moves.isNotEmpty() && !save.saving) {
            save.submit { vm.scheduleTasks(moves, buffer, it) }
        }
    }) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val other = day.takeIf { it > today + 1 }
                Segments(listOf(today, today + 1, other), day, {
                    when (it) { today -> "Today"; today + 1 -> "Tomorrow"; else -> it?.label("MMM d") ?: "Pick date" }
                }) { if (it == other) calendar() else day = requireNotNull(it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val whenLabel = if (period == PartOfDay.Any) "Any time" else period.name
                    Body("$whenLabel · ${if (gap) "10 min gaps" else "No gap"}", modifier = Modifier.weight(1f))
                    Link(if (filters) "Close" else "Adjust") { filters = !filters }
                }
                if (filters) {
                    Select("Time of day", PartOfDay.entries, period,
                        show = { if (it == PartOfDay.Any) "Any time" else it.name }) { period = it }
                    SwitchRow("Leave 10 min between plans", gap) { gap = it }
                }
            }
            item {
                Glass(glow = true, padding = 14) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Glyph.Bolt, null, Modifier.size(17.dp), Cyan)
                        Label("Preview · ${day.label()}", Cyan)
                    }
                    if (eligible.isEmpty()) {
                        Body("Your tasks are already scheduled or complete. Your day is yours.", Ice)
                    } else if (selected.isEmpty()) {
                        Body("Choose up to $PLAN_LIMIT tasks below to see when they fit.", Ice)
                    }
                    for ((index, move) in moves.withIndex()) {
                        if (index > 0) HorizontalDivider(color = Cyan.copy(.15f))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column {
                                Title(clock(move.slot.start), color = Cyan)
                                Body(clock(move.slot.end))
                            }
                            Column(Modifier.weight(1f)) {
                                Title(move.task.title, lines = 2)
                                Body("${duration(move.task.minutes)} · ${move.task.category}", lines = 1)
                            }
                        }
                    }
                    if (unplaced.isNotEmpty()) {
                        Body("No free slot for ${unplaced.joinToString { it.title }}. Left unchanged.", Amber)
                        if (alternative != null) Link("Preview ${alternative.label()}") {
                            chosen = selected.map { it.id }
                            day = alternative
                        }
                    }
                }
            }
            if (eligible.isNotEmpty()) {
                item {
                    Body("Only previewed tasks will move. MY TIME stays free.")
                    Section("Pending · ${selected.size}/$PLAN_LIMIT", if (selected.isEmpty()) "Suggest" else "Clear") {
                        chosen = if (selected.isEmpty()) null else emptyList()
                    }
                }
                items(eligible, key = { it.id }) { task ->
                    val checked = task in selected
                    val enabled = checked || selected.size < PLAN_LIMIT
                    Row(Modifier.fillMaxWidth().clip(Corners).background(if (checked) Cyan.copy(.08f) else Panel)
                        .toggleable(checked, enabled, Role.Checkbox) {
                            val ids = selected.map { t -> t.id }
                            chosen = if (it) ids + task.id else ids - task.id
                        }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Checkbox(checked, onCheckedChange = null, enabled = enabled)
                        Column(Modifier.weight(1f)) {
                            Title(task.title, color = if (enabled) Ice else Muted, lines = 2)
                            val date = task.due?.let { if (it == today) "Today" else it.label() } ?: "No deadline"
                            Body("$date · ${duration(task.minutes)} · ${task.priority.name}", lines = 2)
                        }
                    }
                }
            }
        }
    }
}
