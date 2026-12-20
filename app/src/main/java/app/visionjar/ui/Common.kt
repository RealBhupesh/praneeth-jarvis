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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*

val Kind.color: Color get() = when (this) { Kind.Mandatory -> Cyan; Kind.Personal -> Lilac; Kind.Event -> Blue }
val Kind.label: String get() = when (this) { Kind.Mandatory -> "Routine"; Kind.Personal -> "MY TIME"; Kind.Event -> "Appointment" }
val Priority.color: Color get() = when (this) { Priority.High -> Coral; Priority.Normal -> Amber; Priority.Low -> Muted }

fun Status.label() = when (this) {
    Status.Pending -> "Pending"; Status.Completed -> "Completed"; Status.Skipped -> "Skipped"; Status.Postponed -> "Postponed"
}

fun Status.color() = when (this) {
    Status.Pending -> Muted; Status.Completed -> Aqua; Status.Skipped -> Coral; Status.Postponed -> Amber
}

@Composable
fun Pill(text: String, color: Color) {
    Text(text.uppercase(), Modifier.background(color.copy(.12f), RoundedCornerShape(8.dp))
        .border(1.dp, color.copy(.25f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
        color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
}

@Composable
fun Empty(text: String, detail: String = "") {
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Title(text, color = Muted)
        if (detail.isNotEmpty()) Body(detail, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Round, thumb-sized checkbox used for both routine activities and tasks. */
@Composable
fun Tick(done: Boolean, color: Color = Cyan, crossed: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(28.dp).background(if (done) color else Color.Transparent, CircleShape)
            .border(1.6.dp, if (done) color else if (crossed) Coral else color.copy(.55f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (done) Icon(Glyph.Check, null, Modifier.size(17.dp), Night)
            else if (crossed) Icon(Glyph.Close, null, Modifier.size(14.dp), Coral)
        }
    }
}

@Composable
fun TimelineRow(slot: Slot, now: Int?, onTick: () -> Unit, onClick: () -> Unit) {
    val entry = slot.entry
    val task = slot.todo
    val color = entry?.step?.kind?.color ?: Amber
    val live = now != null && now in slot.start until slot.end && slot.open
    val past = now != null && slot.end <= now
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp))
        .background(if (live) color.copy(.09f) else Color.Transparent).clickable(onClick = onClick)
        .padding(end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(80.dp).padding(start = 6.dp), horizontalAlignment = Alignment.End) {
            val anytime = slot.start >= 1440
            Text(if (slot.start < 0) "Earlier" else if (anytime) "Anytime" else clock(slot.start),
                color = if (live) color else Ice, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            if (!anytime) Text(duration(slot.end - slot.start), color = Muted, fontSize = 11.sp)
        }
        Box(Modifier.padding(horizontal = 10.dp).width(3.dp).fillMaxHeight().padding(vertical = 6.dp)
            .background(if (past && slot.open) color.copy(.25f) else color, RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(slot.name, color = if (slot.open) Ice else Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, textDecoration = if (!slot.open && !slot.skipped) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f, false))
                if (live) Pill("Now", color)
            }
            val detail = when {
                task != null -> "Task · ${task.category}"
                entry!!.status == Status.Postponed -> "Postponed · ${entry.step.category}"
                entry.status == Status.Skipped -> "Skipped"
                else -> "${entry.step.kind.label}${entry.routineName?.let { " · $it" }.orEmpty()}"
            }
            Text(detail, color = if (entry?.status == Status.Postponed) Amber else Muted, fontSize = 12.sp, maxLines = 1)
        }
        // Optional time is never presented as a checklist item.
        if (entry?.step?.kind == Kind.Personal) Spacer(Modifier.width(48.dp))
        else Tick(!slot.open && !slot.skipped, color, slot.skipped, onTick)
    }
}

@Composable
fun TaskRow(task: Todo, today: Long, minute: Int, onTick: () -> Unit, onClick: () -> Unit) {
    val overdue = task.overdue(today, minute)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel.copy(.65f))
        .border(1.dp, if (overdue) Coral.copy(.35f) else Line.copy(.6f), RoundedCornerShape(16.dp))
        .clickable(onClick = onClick).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Tick(task.completed != null, Aqua, onClick = onTick)
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(task.title, color = if (task.completed == null) Ice else Muted, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2,
                textDecoration = if (task.completed != null) TextDecoration.LineThrough else null)
            val parts = buildList {
                task.due?.let { add(if (it == today) "Today" else if (it == today + 1) "Tomorrow" else if (it == today - 1) "Yesterday" else it.label()) }
                task.time?.let { add(clock(it)) }
                add(task.category)
                if (task.checks.isNotEmpty()) add("${task.checks.count { it.done }}/${task.checks.size}")
                if (task.series != null || task.repeat != Repeat.None) add("Repeats")
            }
            Text(parts.joinToString(" · "), color = if (overdue) Coral else Muted, fontSize = 12.sp, maxLines = 1)
        }
        if (task.priority != Priority.Normal) Pill(task.priority.name, task.priority.color)
    }
}

/** Status actions for a single occurrence. Postponing offers free slots; it never auto-inserts them. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntrySheet(entry: Entry, dismiss: () -> Unit) {
    val vm = LocalVm.current
    val state = LocalState.current
    val nav = LocalNav.current
    var moving by remember { mutableStateOf(false) }
    val step = entry.step
    ModalBottomSheet(dismiss, containerColor = Color(0xFF0D1823), contentColor = Ice) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(step.kind.label, step.kind.color)
                if (entry.status != Status.Pending) Pill(entry.status.label(), entry.status.color())
            }
            Heading(step.name, 26)
            Body(buildString {
                append(entry.day.label("EEEE, MMM d"))
                step.start?.let { append(" · ${clock(it)} – ${clock(step.end!!)}") } ?: append(" · Anytime")
                entry.routineName?.let { append("\n$it routine") }
                if (step.description.isNotBlank()) append("\n${step.description}")
            })
            if (moving) {
                val after = if (entry.day == state.today) state.minute else 0
                val length = step.duration.takeIf { it > 0 } ?: 30
                val options = state.plan.suggestions(entry.day, after, length, entry.id)
                Label("Free slots on ${if (entry.day == state.today) "today" else entry.day.label()}")
                if (options.isEmpty()) Body("No clear slot left without overloading the day.", Amber)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (start in options) AssistChip({
                        vm.edit("Moved to ${clock(start)}") {
                            put(entry.copy(status = Status.Postponed, step = step.copy(start = start, end = (start + length) % 1440)))
                        }
                        dismiss()
                    }, { Text(clock(start)) })
                    AssistChip({
                        vm.edit("Moved to ${(entry.day + 1).label()}") { put(entry.copy(day = entry.day + 1, status = Status.Postponed)) }
                        dismiss()
                    }, { Text("Tomorrow, same time") })
                    AssistChip({ vm.status(entry, Status.Postponed); dismiss() }, { Text("Just mark postponed") })
                }
            } else if (step.kind == Kind.Personal) {
                Body("This is your time. Nothing here needs to be completed.", Lilac)
                Primary("Open MY TIME", icon = Glyph.Time, color = Lilac) { dismiss(); nav.push(Page.MyTime(entry.day)) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Primary("Complete", Modifier.weight(1f), Glyph.Check, entry.status != Status.Completed, Aqua) {
                        vm.status(entry, Status.Completed); dismiss()
                    }
                    OutlinedButton({ vm.status(entry, Status.Skipped); dismiss() }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = entry.status != Status.Skipped, shape = RoundedCornerShape(15.dp)) {
                        Icon(Glyph.Skip, null, Modifier.size(18.dp), Coral); Spacer(Modifier.width(6.dp)); Text("Skip", color = Coral)
                    }
                }
                OutlinedButton({ moving = true }, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) {
                    Icon(Glyph.Clock, null, Modifier.size(18.dp), Amber); Spacer(Modifier.width(6.dp))
                    Text("Postpone · find a free slot", color = Amber)
                }
            }
            Row {
                if (entry.status != Status.Pending) Link("Reset to pending", Muted) { vm.status(entry, Status.Pending); dismiss() }
                Spacer(Modifier.weight(1f))
                Link(if (entry.routineId != null) "Change this day only" else "Edit") { dismiss(); nav.edit(entry) }
            }
        }
    }
}

/** Simple vertical bars, values in 0..1. Null values are drawn as rest days. */
@Composable
fun Bars(values: List<Float?>, labels: List<String>, modifier: Modifier = Modifier, color: Color = Cyan, highlight: Int = -1) {
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val gap = size.width / values.size
            val bar = (gap * .56f).coerceAtMost(26.dp.toPx())
            for (i in 0..3) drawLine(Line.copy(.5f), Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1f)
            values.forEachIndexed { i, value ->
                val x = gap * i + (gap - bar) / 2
                if (value == null) drawCircle(Muted.copy(.4f), 2.5.dp.toPx(), Offset(x + bar / 2, size.height - 4.dp.toPx()))
                else {
                    val h = (size.height * value).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(if (i == highlight) color else color.copy(.55f), Offset(x, size.height - h), Size(bar, h), CornerRadius(5.dp.toPx()))
                }
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            labels.forEachIndexed { i, text ->
                Text(text, Modifier.weight(1f), color = if (i == highlight) Ice else Muted, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
fun Stat(value: String, label: String, color: Color = Ice, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, color = color, fontFamily = Display, fontSize = 26.sp, lineHeight = 28.sp)
        Label(label)
    }
}

fun greeting(minute: Int) = when (minute) {
    in 240 until 720 -> "Good morning"
    in 720 until 1020 -> "Good afternoon"
    else -> "Good evening"
}
