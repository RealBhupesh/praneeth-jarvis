package app.visionjar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*
import java.util.Locale

fun ml(value: Int) = String.format(Locale.ENGLISH, "%,d ml", value)

@Composable
fun HomeScreen() {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val plan = state.plan
    val today = state.today
    val now = state.minute
    val entries = plan.entries(today)
    val score = entries.score()
    val slots = plan.slots(today)
    val current = slots.firstOrNull { now in it.start until it.end && it.open && it.start < 1440 }
    val next = plan.next(today, now)
    val week = plan.summary(today.monday, today).score
    val tasks = state.tasks.filter { it.completed == null && (it.due == null || it.due <= today) }
    val remaining = entries.count { it.step.kind == Kind.Mandatory && it.open }
    var sheet by remember { mutableStateOf<Entry?>(null) }

    TabColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("${today.label("EEEE, d MMMM")} · ${clock(now)}", Cyan)
                Heading("${greeting(now)}, ${state.settings.title}.".uppercase(), 27)
            }
            ActionIcon(Glyph.Voice, "Ask JARVIS", Cyan, true) { nav.push(Page.AssistantPage) }
            ActionIcon(Glyph.Settings, "Settings") { nav.push(Page.SettingsPage) }
        }

        Glass(glow = true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HudRing((score.percent ?: 0) / 100f, Modifier.size(150.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(score.label(), color = Ice, fontFamily = Display, fontSize = 38.sp)
                        Label("Routine", Cyan)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat(if (score.total == 0) "—" else "${score.done}/${score.total}", "Completed")
                    Stat("$remaining", "Remaining", if (remaining == 0) Aqua else Ice)
                    Stat(week.label(), "This week", Blue)
                }
            }
            if (score.total > 0 && remaining == 0) Body("All mandatory activities handled. Enjoy the rest of your day.", Aqua)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), onClick = { current?.entry?.let { sheet = it } ?: nav.schedule(today) }) {
                Label("Now", Cyan)
                if (current != null) {
                    Title(current.name, lines = 2)
                    Body("until ${clock(current.end)}")
                } else {
                    Title("Free", color = Lilac)
                    Body("Nothing scheduled right now")
                }
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), onClick = {
                next?.second?.entry?.let { sheet = it } ?: next?.second?.todo?.let(nav::edit) ?: nav.schedule(today)
            }) {
                Label("Next", Blue)
                if (next != null) {
                    Title(next.second.name, lines = 2)
                    val (day, slot) = next
                    Body(if (day == today) "${clock(slot.start)} · in ${duration(slot.start - now)}" else "${day.label()} · ${clock(slot.start)}")
                } else {
                    Title("Clear", color = Muted)
                    Body("Nothing upcoming")
                }
            }
        }

        val consumed = plan.consumed(today)
        val goal = plan.goal(today)
        Glass(onClick = { nav.push(Page.Water) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                HudRing(consumed / goal.toFloat(), Modifier.size(64.dp), Blue, detailed = false) {
                    Icon(Glyph.Water, null, Modifier.size(22.dp), Blue)
                }
                Column(Modifier.weight(1f)) {
                    Label("Hydration", Blue)
                    Text("${ml(consumed).removeSuffix(" ml")} / ${ml(goal)}", color = Ice, fontFamily = Display, fontSize = 22.sp)
                    Body(if (consumed >= goal) "Target reached" else "${ml(goal - consumed)} to go")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (amount in listOf(150, 250, 500)) {
                    FilledTonalButton({ vm.drink(amount) }, Modifier.weight(1f).heightIn(min = 46.dp)) {
                        Text("+$amount", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val free = plan.personalMinutes(today, now)
        Glass(accent = Lilac, onClick = { nav.push(Page.MyTime(today)) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BadgeIcon(Glyph.Time, Lilac)
                Column(Modifier.weight(1f)) {
                    Label("MY TIME", Lilac)
                    Title(if (free > 0) "${duration(free)} of free time left today" else "Your time, your way")
                    Body("No checklist. Just ideas if you want them.")
                }
                androidx.compose.material3.Icon(Glyph.Right, null, Modifier.size(16.dp), Muted)
            }
        }

        Section("Today's timeline", "Schedule") { nav.schedule(today) }
        if (slots.isEmpty() && entries.isEmpty()) {
            Glass {
                Empty("No routine scheduled today", "Create a routine once and JARVIS prepares every day for you.")
                Primary("Create a routine", icon = Glyph.Routine) { nav.newRoutine() }
            }
        } else Glass(padding = 6) {
            for (slot in slots.filter { it.start < 1440 }) TimelineRow(slot, now,
                onTick = { slot.entry?.let { vm.status(it, if (it.status == Status.Completed) Status.Pending else Status.Completed) }
                    ?: slot.todo?.let { vm.complete(it, today) } },
                onClick = { slot.entry?.let { sheet = it } ?: slot.todo?.let(nav::edit) })
            for (entry in entries.filter { it.step.start == null }) TimelineRow(
                Slot(1440, 1440, entry), null,
                onTick = { vm.status(entry, if (entry.status == Status.Completed) Status.Pending else Status.Completed) },
                onClick = { sheet = entry })
        }

        Section("Pending tasks", "All tasks") { nav.tasks(TaskView.Pending) }
        if (tasks.isEmpty()) Glass { Empty("Nothing pending", "Add anything you need to remember.") }
        else for (task in tasks.take(5)) TaskRow(task, today, now, { vm.complete(task, today) }) { nav.edit(task) }
        if (tasks.size > 5) Link("${tasks.size - 5} more") { nav.tasks(TaskView.Pending) }
        Spacer(Modifier.height(72.dp))
    }
    sheet?.let { EntrySheet(it) { sheet = null } }
}
