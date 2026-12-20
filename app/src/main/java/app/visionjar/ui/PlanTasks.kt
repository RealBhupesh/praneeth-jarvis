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
fun PlanTasksScreen() {
    val ui = LocalState.current
    val vm = LocalVm.current
    val nav = LocalNav.current
    val today = ui.today
    val eligible = remember(ui) { ui.tasks.readyToPlan(today, ui.minute) }
    var ids by rememberSaveable {
        mutableStateOf(eligible.distinctBy { it.series ?: it.id }.take(PLAN_LIMIT).map { it.id })
    }
    val selected = eligible.filter { it.id in ids }
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var period by rememberSaveable { mutableStateOf(PartOfDay.Any) }
    var gap by rememberSaveable { mutableStateOf(true) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val day = if (tomorrow) today + 1 else today
    val buffer = if (gap) 10 else 0
    val moves = remember(ui, day, period, selected, buffer) {
        // Start on a quarter hour and fall back to the exact minute for a tight window.
        val from = if (tomorrow) 0 else ui.minute + 1
        val rounded = (from + 14) / 15 * 15
        val slots = ui.plan.planDay(day, rounded, selected, period, buffer, ui.now.zone)
        if (slots.size == selected.size || rounded == from) slots
        else ui.plan.planDay(day, from, selected, period, buffer, ui.now.zone)
    }
    val unplaced = selected.filter { task -> moves.none { it.task.id == task.id } }
    val count = if (moves.size == 1) "1 task" else "${moves.size} tasks"
    PageLayout("Plan my day", footer = {
        Primary("Schedule $count for ${if (tomorrow) "tomorrow" else "today"}", icon = Glyph.Check,
            enabled = moves.isNotEmpty()) {
            vm.scheduleTasks(moves, buffer)
            nav.pop()
        }
    }) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Segments(listOf(false, true), tomorrow, { if (it) "Tomorrow" else "Today" }) { tomorrow = it }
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
                        Body("No room for ${unplaced.joinToString { it.title }}. These tasks will stay unchanged.", Amber)
                    }
                }
            }
            if (eligible.isNotEmpty()) {
                item {
                    Body("Only the times shown above will be saved. MY TIME and existing plans stay free of new tasks.")
                    Section("Pending · ${selected.size}/$PLAN_LIMIT", if (selected.isEmpty()) "Suggest" else "Clear") {
                        ids = if (selected.isEmpty()) eligible.distinctBy { it.series ?: it.id }.take(PLAN_LIMIT).map { it.id }
                            else emptyList()
                    }
                }
                items(eligible, key = { it.id }) { task ->
                    val checked = task in selected
                    val enabled = checked || selected.size < PLAN_LIMIT
                    Row(Modifier.fillMaxWidth().clip(Corners).background(if (checked) Cyan.copy(.08f) else Panel)
                        .toggleable(checked, enabled, Role.Checkbox) {
                            ids = if (it) selected.map { t -> t.id } + task.id else ids - task.id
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
