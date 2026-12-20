package app.visionjar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*
import app.visionjar.currentRoutines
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
    val current = slots.firstOrNull { now in it.start until it.end && it.open }
    val next = plan.next(today, now)
    val week = plan.summary(today.monday, today).score
    val tasks = state.tasks.filter { it.completed == null && (it.due == null || it.due <= today) }
    val remaining = entries.count { it.step.kind == Kind.Mandatory && it.open }
    var sheet by remember { mutableStateOf<Entry?>(null) }

    fun open(slot: Slot?, day: Long) {
        when {
            slot?.entry != null -> sheet = slot.entry
            slot?.todo != null -> nav.edit(slot.todo)
            else -> nav.schedule(day)
        }
    }

    val compact = LocalWindowInfo.current.containerSize.height < with(LocalDensity.current) { 760.dp.toPx() }
    val largeText = LocalDensity.current.fontScale >= 1.2f
    TabColumn(compact) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                VisionMark(Modifier.size(29.dp))
                Spacer(Modifier.width(8.dp))
                Wordmark()
                Spacer(Modifier.weight(1f))
                ActionIcon(Glyph.Voice, "Ask JARVIS", Cyan, true) { nav.push(Page.AssistantPage) }
                ActionIcon(Glyph.Settings, "Settings", Muted) { nav.push(Page.SettingsPage) }
            }
            Spacer(Modifier.height(if (compact) 2.dp else 9.dp))
            Text(buildAnnotatedString {
                append(greeting(now).uppercase() + ", ")
                withStyle(SpanStyle(color = Cyan)) { append(state.settings.title.uppercase() + ".") }
            }, color = Ice, fontFamily = Display, fontSize = if (compact) 26.sp else 29.sp, lineHeight = 30.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Body(today.label(if (largeText || compact) "EEE, MMM d" else "EEEE, MMMM d"), modifier = Modifier.weight(1f))
                Text(clock(now), color = Blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        RoutineInstrument(score, remaining, week, tasks.size, compact)
        if (score.total > 0 && remaining == 0) Body(
            if (score.done == score.total) "Routine complete. Enjoy the rest of your day."
            else "You completed ${score.done} and skipped ${score.total - score.done}. Nothing left today.", Aqua,
        )
        if (plan.records.currentRoutines().isEmpty() && score.total == 0) {
            Glass(padding = 12) {
                OptionRow(Glyph.Routine, "Create a routine", "Choose your days and repeat automatically.") { nav.newRoutine() }
            }
        }

        Glass(padding = if (compact) 8 else 14, glow = true, spacing = if (compact) 4 else 10) {
            Peek("Now", current, if (current != null) "Until ${clock(current.end)}" else "View day", Cyan) {
                open(current, today)
            }
            HorizontalDivider(color = Cyan.copy(.16f))
            val start = next?.second?.start
            val upcoming = when {
                next == null || start == null -> "Plan day"
                next.first == today -> clock(start)
                else -> "${next.first.label("EEE")} · ${clock(start)}"
            }
            Peek("Next", next?.second, upcoming, Blue) { open(next?.second, next?.first ?: today) }
        }

        val consumed = plan.consumed(today)
        val goal = plan.goal(today)
        val free = plan.personalMinutes(today, now)
        val roomy = LocalDensity.current.fontScale < 1.25f
        val hydration: @Composable (Modifier) -> Unit = { modifier ->
            Glass(modifier, accent = Blue, padding = if (compact) 10 else 13, spacing = if (compact) 5 else 10, onClick = { nav.push(Page.Water) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Glyph.Water, if (compact) "Hydration" else null, Modifier.size(17.dp), Blue)
                    if (compact) Heading(ml(consumed), 20, Blue) else Label("Hydration", Blue)
                }
                Column {
                    if (!compact) Heading(ml(consumed), 24)
                    Body("of ${ml(goal)}")
                }
                LinearProgressIndicator({ (consumed.toFloat() / goal).coerceAtMost(1f) },
                    Modifier.fillMaxWidth().height(4.dp), color = Blue, trackColor = Line, drawStopIndicator = {})
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (amount in listOf(250, 500)) {
                        Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(11.dp))
                            .background(Blue.copy(.13f)).clickable { vm.drink(amount) }, contentAlignment = Alignment.Center) {
                            Text("+$amount", color = Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        val personal: @Composable (Modifier) -> Unit = { modifier ->
            Glass(modifier, accent = Lilac, padding = if (compact) 10 else 13, spacing = if (compact) 5 else 10, onClick = { nav.push(Page.MyTime(today)) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Glyph.Time, null, Modifier.size(17.dp), Lilac)
                    Label("MY TIME", Lilac)
                }
                Column {
                    Heading(if (free > 0) duration(free) else "Open", if (compact) 20 else 24)
                    Body(if (free > 0) "Reserved today" else "Take a break")
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).background(Lilac.copy(.11f), RoundedCornerShape(11.dp))
                    .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Explore", color = Lilac, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Icon(Glyph.Right, null, Modifier.size(14.dp), Lilac)
                }
            }
        }
        if (roomy) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            hydration(Modifier.weight(1f).fillMaxHeight())
            personal(Modifier.weight(1f).fillMaxHeight())
        } else {
            hydration(Modifier)
            personal(Modifier)
        }

        Section("Today's timeline", "Schedule") { nav.schedule(today) }
        if (slots.isEmpty() && entries.isEmpty()) {
            Glass { Empty("No routine scheduled today", "Add a plan with + or keep your day open.") }
        } else Glass(padding = 6) {
            for (slot in slots) TimelineRow(slot, now,
                onTick = { slot.entry?.let { vm.status(it, if (it.status == Status.Completed) Status.Pending else Status.Completed) }
                    ?: slot.todo?.let { vm.complete(it, today) } },
                onClick = { open(slot, today) })
            for (entry in entries.filter { it.step.start == null }) TimelineRow(
                Slot(1440, 1440, entry), null,
                onTick = { vm.status(entry, if (entry.status == Status.Completed) Status.Pending else Status.Completed) },
                onClick = { sheet = entry })
        }
        Section("Pending tasks", "All tasks") { nav.tasks(TaskView.Pending) }
        if (tasks.readyToPlan(today, now).isNotEmpty()) {
            OptionRow(Glyph.Bolt, "Plan my day", "Find time for up to three pending tasks.") { nav.push(Page.PlanTasks()) }
        }
        if (tasks.isEmpty()) Glass { Empty("Nothing pending", "Use + to add a task.") }
        else for (task in tasks.take(5)) TaskRow(task, today, now, { vm.complete(task, today) }) { nav.edit(task) }
        if (tasks.size > 5) Link("${tasks.size - 5} more") { nav.tasks(TaskView.Pending) }
    }
    sheet?.let { EntrySheet(it) { sheet = null } }
}

@Composable
private fun RoutineInstrument(score: Score, remaining: Int, week: Score, pending: Int, compact: Boolean) {
    val nav = LocalNav.current
    val today = LocalState.current.today
    val compactText = LocalDensity.current.fontScale <= 1.25f
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().gridGlow(), contentAlignment = Alignment.Center) {
            val scale = if (compact) minOf(maxWidth * .50f, 150.dp) else minOf(maxWidth * .55f, 218.dp)
            HudRing((score.percent ?: 0) / 100f, Modifier.size(scale).clip(CircleShape).clickable { nav.select(Tab.Insights) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(score.label(), color = Ice, fontFamily = Display,
                        fontSize = ((scale.value * if (score.percent == 100) .205f else .25f) /
                            LocalDensity.current.fontScale.coerceAtLeast(1f)).sp, lineHeight = (scale.value * .24f).sp)
                    if (compactText) Label("Routine", Cyan)
                }
            }
            if (compactText) {
                val edge = (maxWidth - scale) / 2
                Counter("${score.done}/${score.total}", "Done", Cyan, Modifier.align(Alignment.CenterStart).width(edge)) { nav.select(Tab.Insights) }
                Counter(remaining.toString(), "Left", Ice, Modifier.align(Alignment.CenterEnd).width(edge)) { nav.schedule(today) }
            }
        }
        if (!compactText) Body("Routine · ${score.done} of ${score.total} done · $remaining left")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 45.dp).clickable { nav.select(Tab.Insights) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Glyph.Insights, null, Modifier.size(16.dp), Aqua)
                Spacer(Modifier.width(7.dp))
                Body(if (compactText) "${week.label()} this week" else "Week · ${week.label()}", Ice)
            }
            Box(Modifier.size(1.dp, 16.dp).background(Line))
            Row(Modifier.weight(1f).heightIn(min = 45.dp).clickable { nav.tasks(TaskView.Pending) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Glyph.Tasks, null, Modifier.size(16.dp), Amber)
                Spacer(Modifier.width(7.dp))
                Body("$pending ${if (pending == 1) "task" else "tasks"}", Ice)
            }
        }
    }
}

@Composable
private fun Counter(value: String, label: String, tint: Color, modifier: Modifier, action: () -> Unit) {
    Column(modifier.clickable(onClick = action), horizontalAlignment = Alignment.CenterHorizontally) {
        Heading(value, 24, tint)
        Spacer(Modifier.height(15.dp))
        Label(label)
    }
}

@Composable
private fun Peek(label: String, slot: Slot?, time: String, color: Color, action: () -> Unit) {
    val name = slot?.name ?: if (label == "Now") "Open time" else "All clear"
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = action), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(label, color, Modifier.widthIn(min = 40.dp))
        if (LocalDensity.current.fontScale >= 1.2f || name.length > 16) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Title(name, lines = 2)
                Body(time, color)
            }
        } else {
            Title(name, Modifier.weight(1f), lines = 2)
            Body(time, color)
        }
        Icon(Glyph.Right, null, Modifier.size(14.dp), Muted)
    }
}
