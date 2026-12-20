package app.visionjar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterScreen() {
    val state = LocalState.current
    val vm = LocalVm.current
    val plan = state.plan
    val today = state.today
    val consumed = plan.consumed(today)
    val goal = plan.goal(today)
    var custom by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    val drinks = plan.records.drinks.filter { it.day == today }.sortedByDescending { it.minute }
    PageColumn("Water") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            HudRing(consumed / goal.toFloat(), Modifier.size(230.dp), Blue) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Glyph.Water, null, Modifier.size(26.dp), Blue)
                    Text(ml(consumed).removeSuffix(" ml"), color = Ice, fontFamily = Display, fontSize = 44.sp)
                    Label("of ${ml(goal)}", Blue)
                    Text("${(100 * consumed / goal)}%", color = Muted, fontSize = 13.sp)
                }
            }
        }
        Body(if (consumed >= goal) "Target reached. Nicely done." else "${ml(goal - consumed)} to reach today's target.",
            if (consumed >= goal) Aqua else Muted, Modifier.align(Alignment.CenterHorizontally))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (amount in listOf(150, 250, 500, 750)) FilledTonalButton({ vm.drink(amount) },
                Modifier.weight(1f).heightIn(min = 56.dp), shape = RoundedCornerShape(15.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("+$amount", fontWeight = FontWeight.Bold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ custom = true }, Modifier.weight(1f).heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) { Text("Custom amount") }
            OutlinedButton({ target = true }, Modifier.weight(1f).heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) { Text("Daily target") }
        }

        Section("Last 14 days")
        Glass {
            val days = (today - 13..today).toList()
            Bars(days.map { (plan.consumed(it) / plan.goal(it).toFloat()).coerceIn(0f, 1f) },
                days.map { if ((today - it) % 2 == 0L) it.date.dayOfMonth.toString() else "" }, color = Blue, highlight = 13)
            val met = days.count { plan.consumed(it) >= plan.goal(it) }
            val average = days.sumOf { plan.consumed(it) } / days.size
            Row {
                Stat("$met/14", "Days on target", Aqua, Modifier.weight(1f))
                Stat(ml(average), "Daily average", Blue, Modifier.weight(1f))
            }
        }

        Section("Today", if (drinks.isNotEmpty()) "Reset today" else null) { clear = true }
        if (drinks.isEmpty()) Empty("Nothing logged yet today", "Tracking resets automatically at midnight.")
        for (drink in drinks) Row(verticalAlignment = Alignment.CenterVertically) {
            Body(clock(drink.minute), modifier = Modifier.width(80.dp))
            Title("${drink.ml} ml", Modifier.weight(1f))
            ActionIcon(Glyph.Close, "Remove", Muted) { vm.edit("Removed ${drink.ml} ml") { remove(drink) } }
        }
    }
    if (custom) InputDialog("Log water", "Amount in ml", range = 1..3000, dismiss = { custom = false }) { vm.drink(it.toInt()) }
    if (target) InputDialog("Daily target", "Target in ml", goal.toString(), 500..10000, { target = false }) {
        vm.setGoal(today, it.toInt())
    }
    if (clear) Confirm("Reset today's water?", "Removes the ${drinks.size} drinks logged today.", "Reset", { clear = false }, true) {
        vm.edit("Today's water reset") { drinks.forEach { remove(it) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyTimeScreen(date: Long) {
    val state = LocalState.current
    val vm = LocalVm.current
    val nav = LocalNav.current
    val plan = state.plan
    val isToday = date == state.today
    val windows = plan.slots(date).filter { it.entry?.step?.kind == Kind.Personal && !it.skipped && it.start < 1440 }
    val free = plan.personalMinutes(date, if (isToday) state.minute else 0)
    val ideas = plan.records.ideas
    val log = plan.records.leisure.filter { it.day == date }
    var idea by remember { mutableStateOf(false) }
    var logging by saved<String?> { null }
    var minutes by rememberSaveable { mutableStateOf("60") }
    val week = plan.records.leisure.filter { it.day in date.monday..date.monday + 6 }
    PageColumn("MY TIME") {
        Label(if (isToday) "Today" else date.label("EEEE, MMM d"), Lilac)
        Glass(accent = Lilac, glow = true) {
            Text(if (free > 0) duration(free) else "Open", color = Ice, fontFamily = Display, fontSize = 40.sp)
            Body(if (free > 0) "of reserved personal time ${if (isToday) "left today" else "on this day"}."
                else "No reserved window. You can still take a spontaneous break whenever you like.")
            Body("This is your time. Doing nothing is a perfectly good choice; it never affects your routine score.", Lilac)
        }
        if (windows.isNotEmpty()) {
            Section("Reserved windows")
            for (slot in windows) Row(verticalAlignment = Alignment.CenterVertically) {
                BadgeIcon(Glyph.Time, Lilac, 36)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Title(slot.name)
                    Body("${clock(slot.start)} – ${clock(slot.end)} · ${duration(slot.end - slot.start)}")
                }
            }
        }

        Section("What do you feel like doing?", "Add idea") { idea = true }
        if (ideas.isEmpty()) Body("Save a few things you enjoy: gaming, a book, a series, a side project…")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (item in ideas) AssistChip({ logging = item.title }, { Text(item.title) })
        }
        if (ideas.isNotEmpty()) Body("Tap an idea to log time spent on it. Long lists are fine; none are required.")
        OutlinedButton({ logging = "" }, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) {
            Text("Log something spontaneous", color = Lilac)
        }

        Section("Logged ${if (isToday) "today" else "this day"}")
        if (log.isEmpty()) Body("Nothing logged. That's completely fine.")
        for (item in log) Row(verticalAlignment = Alignment.CenterVertically) {
            Title(item.title, Modifier.weight(1f))
            Body(duration(item.minutes))
            ActionIcon(Glyph.Close, "Remove", Muted) { vm.edit { remove(item) } }
        }
        if (week.isNotEmpty()) Glass(padding = 14) {
            Label("This week, when recorded", Lilac)
            for ((title, total) in week.groupBy { it.title }.mapValues { e -> e.value.sumOf { it.minutes } }.toList().sortedByDescending { it.second }.take(4))
                Row { Body(title, Ice, Modifier.weight(1f)); Body(duration(total)) }
        }
        if (ideas.isNotEmpty()) {
            Section("Manage ideas")
            for (item in ideas) Row(verticalAlignment = Alignment.CenterVertically) {
                Body(item.title, Ice, Modifier.weight(1f))
                ActionIcon(Glyph.Trash, "Delete idea", Muted) { vm.edit { remove(item) } }
            }
        }
        Link("Reserve a MY TIME window on the schedule", Lilac) {
            nav.push(Page.EntryForm(Entry(day = date, step = Step(name = "MY TIME", start = 1260, end = 1380, kind = Kind.Personal))))
        }
    }
    if (idea) InputDialog("New idea", "e.g. Gaming, Reading", dismiss = { idea = false }) { text ->
        vm.edit("Idea saved") { put(Idea(title = text)) }
    }
    logging?.let { initial ->
        var title by rememberSaveable(initial) { mutableStateOf(initial) }
        val valid = title.isNotBlank() && minutes.toIntOrNull()?.let { it in 1..1440 } == true
        AlertDialog({ logging = null }, title = { Heading("Log MY TIME") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(title, "What did you do?") { title = it }
                    Field(minutes, "Minutes", numeric = true) { minutes = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in listOf(30, 60, 90, 120)) AssistChip({ minutes = m.toString() }, { Text(duration(m)) })
                    }
                }
            },
            confirmButton = {
                TextButton({
                    vm.edit("Enjoy!") { put(Leisure(day = date, title = title.trim(), minutes = minutes.toInt())) }
                    logging = null
                }, enabled = valid) { Text("Save") }
            },
            dismissButton = { Link("Cancel", Muted) { logging = null } })
    }
}
