package app.visionjar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.toggleable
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
fun Tick(done: Boolean, color: Color = Cyan, crossed: Boolean = false, label: String? = null, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape)
        .toggleable(value = done, role = Role.Checkbox, onValueChange = { onClick() })
        .semantics { contentDescription = label ?: if (done) "Mark incomplete" else "Mark complete" },
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(28.dp).background(if (done) color else Color.Transparent, CircleShape)
            .border(1.6.dp, if (done) color else if (crossed) Coral else color.copy(.55f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (done) Icon(Glyph.Check, null, Modifier.size(17.dp), Night)
            else if (crossed) Icon(Glyph.Close, null, Modifier.size(14.dp), Coral)
        }
    }
}

/** The time opens a move preview. Tapping the title still opens the item itself. */
@Composable
private fun TimelineTime(slot: Slot, largeText: Boolean, color: Color) {
    val nav = LocalNav.current
    val anytime = slot.start >= 1440
    val time = if (slot.start < 0) "Earlier" else if (anytime) "Anytime" else clock(slot.start)
    val length = if (anytime) null else duration(slot.end - slot.start)
    val action = if (slot.open) Modifier.clip(RoundedCornerShape(10.dp)).background(Blue.copy(.07f))
        .clickable(role = Role.Button) {
            val day = slot.entry?.day ?: requireNotNull(slot.todo?.due)
            nav.push(Page.FindTime(day, entry = slot.entry, task = slot.todo))
        }
        .semantics { contentDescription = "Reschedule ${slot.name} from timeline" }
        .heightIn(min = 48.dp) else Modifier
    if (largeText) {
        Row(action.padding(horizontal = if (slot.open) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (slot.open) Icon(Glyph.Clock, null, Modifier.size(16.dp), Blue)
            Text(listOfNotNull(time, length).joinToString(" · "), color = color,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    } else {
        Column(Modifier.width(80.dp).then(action).padding(horizontal = 3.dp),
            horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
            Text(time, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (slot.open || length != null) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (slot.open) Icon(Glyph.Clock, null, Modifier.size(13.dp), Blue)
                Text(length ?: "Set time", color = if (slot.open) Blue else Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun TimelineRow(slot: Slot, now: Int?, onTick: () -> Unit, onClick: () -> Unit) {
    val entry = slot.entry
    val task = slot.todo
    val color = if (slot.skipped) Coral else if (!slot.open) Aqua else entry?.step?.kind?.color ?: Amber
    val live = now != null && now in slot.start until slot.end && slot.open
    val past = now != null && slot.end <= now && entry?.step?.kind != Kind.Personal
    val largeText = LocalDensity.current.fontScale >= 1.25f
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp))
        .background(if (live) color.copy(.09f) else Color.Transparent).clickable(onClick = onClick)
        .padding(end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!largeText) TimelineTime(slot, largeText, if (live) color else Ice)
        Box(Modifier.width(26.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxHeight().width(1.dp).background(color.copy(.30f)))
            Box(Modifier.size(if (live) 19.dp else 13.dp).background(color.copy(.20f), CircleShape),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (live) 10.dp else 7.dp).background(
                    if (past && slot.open) Amber else color, CircleShape))
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            if (largeText) TimelineTime(slot, largeText, if (live) color else Muted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(slot.name, color = if (slot.open) Ice else Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (!slot.open && !slot.skipped) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f, false))
                if (live) Pill("Now", color)
            }
            val detail = when {
                task != null -> "Task · ${task.category}"
                past && entry?.status == Status.Pending -> "Earlier · ${entry.step.category}"
                entry!!.status == Status.Postponed -> "Postponed · ${entry.step.category}"
                entry.status == Status.Skipped -> "Skipped"
                else -> "${entry.step.kind.label}${entry.routineName?.let { " · $it" }.orEmpty()}"
            }
            Text(detail, color = if (entry?.status == Status.Postponed) Amber else Muted, fontSize = 12.sp,
                maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis)
        }
        // Optional time is never presented as a checklist item.
        if (entry?.step?.kind == Kind.Personal) Spacer(Modifier.width(48.dp))
        else Tick(!slot.open && !slot.skipped, color, slot.skipped, slot.name, onTick)
    }
}

@Composable
fun TaskRow(task: Todo, today: Long, minute: Int, onTick: () -> Unit, onClick: () -> Unit) {
    val overdue = task.overdue(today, minute)
    val nav = LocalNav.current
    val vm = LocalVm.current
    var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Panel.copy(.70f))
        .border(1.dp, if (overdue) Coral.copy(.42f) else Line.copy(.74f), shape)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Tick(task.completed != null, Aqua, label = task.title, onClick = onTick)
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Text(task.title, color = if (task.completed == null) Ice else Muted, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (task.completed != null) TextDecoration.LineThrough else null)
                val parts = buildList {
                    task.due?.let { add(when (it) { today -> "Today"; today + 1 -> "Tomorrow"
                        today - 1 -> "Yesterday"; else -> it.label() }) }
                    task.time?.let { add(clock(it)) }
                    add(duration(task.minutes))
                }
                Text(parts.joinToString(" · "), color = if (overdue) Coral else Muted, fontSize = 12.sp,
                    lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                task.movedFromDay()?.let {
                    Text("Moved from ${it.label()}", color = Blue, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (task.priority != Priority.Normal) Pill(task.priority.name, task.priority.color)
                    if (task.series != null || task.repeat != Repeat.None) {
                        Icon(Glyph.Routine, "Repeats", Modifier.size(14.dp), Blue)
                    }
                    Text(task.category, color = Muted, fontSize = 12.sp, lineHeight = 17.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (task.completed == null) {
                ActionIcon(Glyph.Clock, "Reschedule ${task.title}", Blue) {
                    nav.push(Page.FindTime(maxOf(today, task.due ?: today), task = task))
                }
            }
        }
        if (task.checks.isNotEmpty()) {
            val done = task.checks.count { it.done }
            Row(Modifier.fillMaxWidth().background(Aqua.copy(.035f))
                .clickable { expanded = !expanded }.heightIn(min = 46.dp).padding(start = 16.dp, end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Body("$done/${task.checks.size} steps", Aqua)
                LinearProgressIndicator({ done.toFloat() / task.checks.size }, Modifier.weight(1f).height(4.dp),
                    color = Aqua, trackColor = Line, drawStopIndicator = {})
                Icon(if (expanded) Glyph.Down else Glyph.Right,
                    if (expanded) "Hide checklist" else "Show checklist", Modifier.size(17.dp), Muted)
            }
            if (expanded) task.checks.forEachIndexed { index, check ->
                Row(Modifier.fillMaxWidth().toggleable(check.done, role = Role.Checkbox) {
                    vm.toggleCheck(task, index)
                }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(check.done, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Aqua))
                    Body(check.label, if (check.done) Muted else Ice)
                }
            }
        }
    }
}

/** Status actions for a single occurrence. Postponing offers free slots; it never auto-inserts them. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntrySheet(entry: Entry, dismiss: () -> Unit) {
    val vm = LocalVm.current
    val state = LocalState.current
    val nav = LocalNav.current

    val step = entry.step
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0D1823), contentColor = Ice,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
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
            if (step.kind == Kind.Personal) {
                Body("This is your time. Nothing here needs to be completed.", Lilac)
                Primary("Open MY TIME", icon = Glyph.Time, color = Lilac) { dismiss(); nav.push(Page.MyTime(entry.day)) }
                Link("Move this window", Lilac) { dismiss(); nav.push(Page.FindTime(entry.day, entry = entry)) }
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
                if (entry.open) OutlinedButton({ dismiss(); nav.push(Page.FindTime(entry.day, entry = entry)) }, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) {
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
                    val top = size.height - h
                    val active = i == highlight
                    val ink = if (active) color else color.copy(.72f)
                    val radius = minOf(bar * .25f, 5.dp.toPx(), h / 2)
                    if (active) drawRoundRect(ink.copy(.12f), Offset(x - 3.dp.toPx(), top - 3.dp.toPx()),
                        Size(bar + 6.dp.toPx(), h + 3.dp.toPx()), CornerRadius(radius))
                    drawRoundRect(Brush.verticalGradient(listOf(ink, color.copy(if (active) .65f else .16f)),
                        top, size.height), Offset(x, top), Size(bar, h), CornerRadius(radius))
                    drawLine(if (active) Ice else color, Offset(x + radius, top + 1.dp.toPx()),
                        Offset(x + bar - radius, top + 1.dp.toPx()), 1.5.dp.toPx())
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

/** A single tap changes the active date without leaving the daily timeline. */
@Composable
fun DateStrip(day: Long) {
    val ui = LocalState.current
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (date in day.monday..day.monday + 6) {
            val active = day == date
            val current = date == ui.today
            val score = ui.plan.entries(date).score()
            val color = when {
                active -> Night
                current -> Cyan
                else -> Ice
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                .background(if (active) Cyan else if (current) Cyan.copy(.11f) else Panel)
                .clickable { nav.schedule(date) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.label("EEE").take(2), fontSize = 12.sp, lineHeight = 15.sp,
                    color = if (active) Night else Muted)
                Text(date.date.dayOfMonth.toString(), fontSize = 18.sp, lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold, color = color)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.height(5.dp)) {
                    if (score.total > 0) Box(Modifier.size(5.dp).background(
                        if (active) Night else if (score.total == score.done) Aqua else Cyan, CircleShape))
                    if (ui.plan.tasks(date).any { it.completed == null }) Box(Modifier.size(5.dp).background(
                        if (active) Night else Amber, CircleShape))
                }
            }
        }
    }
}
