package app.visionjar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.visionjar.model.*

private val lengths = listOf(15, 30, 45, 60, 90, 120)

@Composable
private fun RowScope.TimeChoice(
    label: String, active: Boolean, detail: String? = null, busy: Boolean = false, choose: () -> Unit,
) {
    val accent = if (busy) Amber else Cyan
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.weight(1f).clip(shape)
        .background(if (active) accent.copy(.13f) else Panel.copy(.7f))
        .border(1.dp, if (active) accent.copy(.75f) else Line, shape)
        .selectable(active, role = Role.RadioButton, onClick = choose)
        .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp,
            textAlign = TextAlign.Center, color = if (active) accent else Ice)
        if (detail != null) Text(detail, color = if (busy) Amber else Blue, fontSize = 12.sp,
            lineHeight = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun DurationControl(minutes: Int, update: (Int) -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Duration · ${duration(minutes)}", modifier = Modifier.weight(1f))
        Link("Custom") { custom = true }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in lengths.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (length in row) TimeChoice(duration(length), length == minutes) { update(length) }
        }
    }
    if (custom) InputDialog("Duration", "Minutes", minutes.toString(), 5..720, { custom = false }) {
        update(it.toInt())
    }
}

@Composable
fun FindTimeScreen(request: Page.FindTime) {
    val ui = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val save = rememberPageSave()
    val entry = request.entry
    val task = request.task
    val id = entry?.id ?: task?.id
    val original = entry?.step?.start ?: task?.time
    val originalDay = entry?.day ?: task?.due
    val today = ui.today
    var day by rememberSaveable { mutableLongStateOf(maxOf(request.day, today)) }
    var minutes by rememberSaveable {
        mutableIntStateOf(entry?.step?.duration?.takeIf { it > 0 } ?: task?.minutes ?: request.length)
    }
    var period by rememberSaveable { mutableStateOf(request.period) }
    var buffer by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var makeTask by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var laterOnly by rememberSaveable {
        mutableStateOf(request.preferred == null && request.period == PartOfDay.Any)
    }
    val after = if (day == today) ui.minute + 1 else 0
    val padding = if (buffer) 10 else 0
    val starts = remember(day, after, minutes, id, period, buffer, laterOnly, ui.plan, ui.now.zone) {
        val from = if (laterOnly) searchStart(day, after, originalDay, original, null) else after
        val omit = if (original != null && originalDay != null) Opening(originalDay, original, minutes) else null
        ui.plan.nextOpenings(day, from, minutes, id, period, padding, request.preferred ?: original, ui.now.zone, omit)
    }
    val slot = selected?.let { Opening(day, it, minutes) } ?: starts.firstOrNull()
    val conflicts = slot?.let { ui.plan.conflicts(it.day, it.start, it.minutes, id) }.orEmpty()
    val issue = when {
        slot == null -> "No matching slot in the next week. Adjust the filters or choose a time below."
        slot.day < today || slot.day == today && slot.start <= ui.minute -> "Pick a time later than now."
        slot.start == original && slot.day == originalDay -> "That’s the current start. Pick another time."
        !slot.validIn(ui.now.zone) -> "The clock changes at this time. Choose another slot."
        conflicts.isNotEmpty() -> "Overlaps " + conflicts.joinToString { it.name }
        buffer && ui.plan.conflicts(slot.day, slot.start - padding, slot.minutes + 2 * padding, id).isNotEmpty() ->
            "That leaves less than a 10 min gap. Try another time or turn the gap off."
        else -> null
    }

    fun setDate(value: Long) { day = value; selected = null }
    val calendar = datePicker(day, today, ::setDate)
    val separateDate = day.takeIf { it > today + 1 }
    val moving = id != null
    PageColumn(if (moving) "Reschedule" else "Find time", footer = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (issue != null) Body(issue, Amber, lines = 3)
            Primary(when {
                save.saving -> "Moving…"
                slot == null -> "Choose a time"
                !moving -> if (makeTask) "Create task" else "Create appointment"
                else -> "Move to ${slot.day.label("MMM d")} · ${clock(slot.start)}"
            }, enabled = issue == null && !save.saving, icon = if (moving) Glyph.Check else Glyph.Plus) {
                if (slot != null) {
                    when {
                        moving -> save.submit { vm.reschedule(slot, entry, task, padding, it) }
                        makeTask -> { nav.pop(); nav.push(Page.TaskForm(Todo().movedTo(slot))) }
                        else -> {
                            nav.pop()
                            nav.push(Page.EntryForm(Entry(day = slot.day, step = Step(
                                start = slot.start, end = slot.end % 1440, kind = Kind.Event,
                            ))))
                        }
                    }
                }
            }
        }
    }) {
        if (moving) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BadgeIcon(if (entry != null) Glyph.Schedule else Glyph.Tasks, entry?.step?.kind?.color ?: Amber)
                Column(Modifier.weight(1f)) {
                    Title(entry?.step?.name ?: task!!.title, lines = 2)
                    Body(listOfNotNull(originalDay?.label() ?: "No deadline", original?.let(::clock),
                        duration(minutes)).joinToString(" · "))
                }
            }
        } else {
            Segments(listOf(false, true), makeTask, { if (it) "Task" else "Appointment" }) { makeTask = it }
        }
        if (original != null && originalDay != null) {
            Column {
                Label(if (originalDay < today || originalDay == today && original <= ui.minute)
                    "Delay from now" else "Delay from ${clock(original)}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (delta in listOf(15, 30, 60)) {
                        val choice = shiftStart(originalDay, original, today, ui.minute, delta, minutes)
                        val busy = !choice.validIn(ui.now.zone) || ui.plan.conflicts(
                            choice.day, choice.start - padding, minutes + padding * 2, id,
                        ).isNotEmpty()
                        TimeChoice("+${duration(delta)}", day == choice.day && selected == choice.start,
                            if (busy) "Busy" else clock(choice.start), busy) {
                            day = choice.day
                            selected = choice.start
                        }
                    }
                }
            }
        }
        Column {
            Segments(listOf(today, today + 1, separateDate), day, {
                when (it) { today -> "Today"; today + 1 -> "Tomorrow"; else -> it?.label("MMM d") ?: "Pick date" }
            }) { if (it == separateDate) calendar() else setDate(requireNotNull(it)) }
            Row(Modifier.fillMaxWidth().clip(Corners).clickable { advanced = !advanced }
                .heightIn(min = 48.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Glyph.Settings, null, Modifier.size(18.dp), Blue)
                val filter = if (period == PartOfDay.Any) "Any time" else period.name
                val gap = if (buffer) " · 10 min gap" else ""
                Body("${duration(minutes)} · $filter$gap", Ice, Modifier.weight(1f))
                Body(if (advanced) "Close" else "Adjust", Cyan)
            }
            if (advanced) Glass(padding = 12) {
                if (entry?.step?.start == null) {
                    DurationControl(minutes) { minutes = it; selected = null }
                }
                Select("Time of day", PartOfDay.entries, period,
                    show = { if (it == PartOfDay.Any) "Any time" else it.name }) {
                    period = it
                    if (period != PartOfDay.Any) laterOnly = false
                    selected = null
                }
                if (day == originalDay && original != null && original > after) {
                    SwitchRow("Only later times", laterOnly, "Suggest starts after ${clock(original)}") {
                        laterOnly = it
                        selected = null
                    }
                }
                SwitchRow("Keep a 10 min gap", buffer, "Before and after nearby plans") {
                    buffer = it
                    selected = null
                }
            }
        }
        val recommended = starts.firstOrNull()?.day
        val showDay = slot?.day ?: day
        val busy = ui.plan.slots(showDay).filterNot { it.id == id || it.skipped }
        val hours = busy.planningHours()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(if (showDay != day) "Next available · ${showDay.label()}" else "Free slots · ${day.label()}",
                    Cyan, Modifier.weight(1f))
                Body("Tap bar to set", Blue)
            }
            if (request.preferred != null && day == request.day &&
                starts.none { it.day == day && it.start == request.preferred }) {
                Body("${clock(request.preferred)} doesn’t fit these filters or plans.", Amber)
            }
            DayAvailability(busy, slot, if (showDay == today) ui.minute else 0, issue == null) { start ->
                day = showDay
                selected = start
            }
            if (slot != null && slot !in starts) {
                Title("Selected · ${slot.label}", color = if (issue == null) Cyan else Amber)
            }
            if (recommended != null && recommended != showDay) Label("Next available · ${recommended.label()}", Cyan)
            for (option in starts) {
                val active = slot == option
                Row(Modifier.fillMaxWidth().clip(Corners)
                    .background(if (active) Cyan.copy(.13f) else Panel)
                    .border(1.dp, if (active) Cyan.copy(.65f) else Line, Corners)
                    .selectable(active, role = Role.RadioButton) { day = option.day; selected = option.start }
                    .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.Clock, null, Modifier.size(18.dp), if (active) Cyan else Muted)
                    Spacer(Modifier.width(12.dp))
                    val time = if (LocalDensity.current.fontScale >= 1.2f && option.start / 720 == option.end / 720)
                        "${clock(option.start).substringBefore(' ')} – ${clock(option.end)}" else option.label
                    Title(time, Modifier.weight(1f))
                    RadioButton(active, onClick = null, modifier = Modifier.size(40.dp))
                }
            }
        }
        if (entry?.routineId != null || task?.series != null) Body("Only this occurrence will move.", Aqua)
        Body("Suggestions keep MY TIME free and stay between ${clock(hours.from)} and ${clock(hours.until)}.")
        TimeField("Choose your own start · ${day.label("MMM d")}",
            selected ?: starts.firstOrNull()?.takeIf { it.day == day }?.start ?: original ?: 540,
            Modifier.fillMaxWidth()) { selected = it }
        if (original != null && originalDay != null) {
            val nextDay = maxOf(today, originalDay) + 1
            Link(if (nextDay == today + 1) "Tomorrow, same time" else "Next day, same time") {
                day = nextDay
                selected = original
            }
        }
        if (entry != null && entry.step.kind != Kind.Personal) {
            Link("Just mark postponed", Amber) { vm.status(entry, Status.Postponed); nav.pop() }
        }
    }
}

/** Pick a quarter hour here or use the time picker for any exact minute. Selection never saves. */
@Composable
private fun DayAvailability(
    busy: List<Slot>, selected: Opening?, now: Int, valid: Boolean, choose: (Int) -> Unit,
) {
    val fullDay = selected != null && (selected.start !in 360 until 1380 || selected.end > 1380)
    val from = if (fullDay) 0 else 360
    val until = if (fullDay) 1440 else 1380
    val span = until - from
    val pick by rememberUpdatedState(choose)
    fun snap(value: Float) = ((value / 15).roundToInt() * 15).coerceIn(from, until - 15)
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = "Choose start on timeline"
                stateDescription = selected?.let { clock(it.start) } ?: "No time selected"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    (selected?.start ?: now).coerceIn(from, until - 15).toFloat(),
                    from.toFloat()..(until - 15).toFloat(), span / 15 - 2,
                )
                setProgress { pick(snap(it)); true }
            }
            .pointerInput(from, until) {
                detectTapGestures { pick(snap(from + it.x / size.width * span)) }
            }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(6.dp)).background(Panel)) {
                fun x(minute: Int) = size.width * (minute.coerceIn(from, until) - from) / span
                fun block(start: Int, end: Int, color: Color, inset: Float = 0f) {
                    val width = x(end) - x(start)
                    if (width <= 0) return
                    drawRoundRect(color, Offset(x(start), inset), Size(width, size.height - inset * 2),
                        CornerRadius(minOf(width / 2, 3.dp.toPx())))
                }
                for (item in busy) block(item.start, item.end,
                    if (item.entry?.step?.kind == Kind.Personal) Lilac.copy(.72f) else Blue.copy(.36f), 3.dp.toPx())
                for (minute in from..until step 60) {
                    drawLine(Muted.copy(.4f), Offset(x(minute), 0f), Offset(x(minute), 5.dp.toPx()), 1.dp.toPx())
                }
                val hours = busy.planningHours()
                block(from, maxOf(now, hours.from), Night.copy(.6f))
                block(hours.until, until, Night.copy(.6f))
                if (now > from && now < until) {
                    drawLine(Ice, Offset(x(now), 0f), Offset(x(now), size.height), 1.dp.toPx())
                }
                if (selected != null) {
                    val color = if (valid) Cyan else Amber
                    block(selected.start - 12, selected.end + 12, color.copy(.23f))
                    block(selected.start, selected.end, color, 2.dp.toPx())
                }
            }
        }
        // Keep the labels anchored to the same minute positions as the blocks above.
        val marks = if (fullDay) listOf(0 to "12 AM", 720 to "Noon", 1440 to "12 AM")
            else listOf(360 to "6 AM", 720 to "Noon", 1080 to "6 PM", 1380 to "11 PM")
        Layout(content = { for ((_, label) in marks) Label(label) }, modifier = Modifier.fillMaxWidth()) { items, constraints ->
            val labels = items.map { it.measure(constraints.copy(minWidth = 0)) }
            val width = constraints.maxWidth
            layout(width, labels.maxOf { it.height }) {
                for ((index, label) in labels.withIndex()) {
                    val x = width * (marks[index].first - from) / span - label.width / 2
                    label.place(x.coerceIn(0, width - label.width), 0)
                }
            }
        }
    }
}

@Composable
fun EditorTimes(day: Long, id: String, start: Int?, minutes: Int, conflicts: List<Slot>, pick: (Opening) -> Unit) {
    val ui = LocalState.current
    val overlap = conflicts.isNotEmpty()
    var show by rememberSaveable(day, id, start, minutes) { mutableStateOf(false) }
    if (!overlap && !show) {
        Link("Suggest free times") { show = true }
        return
    }
    val options = remember(ui, day, id, start, minutes) {
        val first = maxOf(day, ui.today)
        ui.plan.nextOpenings(first, if (first == ui.today) ui.minute + 1 else 0, minutes, id,
            prefer = start, zone = ui.now.zone, omit = start?.let { Opening(day, it, minutes) })
    }
    Glass(accent = if (overlap) Amber else Cyan, glow = true, padding = 12) {
        if (overlap) {
            Label("Overlaps", Amber)
            Body(conflicts.joinToString { "${it.name} (${clock(it.start)})" }, Ice)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Free slots", Cyan, Modifier.weight(1f))
                Link("Close") { show = false }
            }
        }
        if (options.isEmpty()) Body("No free ${duration(minutes)} slot in the next week. Try a different date.")
        else {
            Body("${options.first().day.label()} · ${duration(minutes)}", Ice)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in options) TimeChoice(clock(option.start), false) {
                    show = false
                    pick(option)
                }
            }
        }
    }
}

/** The footer stays visible even when the conflict itself is below the fold in a long form. */
@Composable
fun ScheduleSaveButton(label: String, valid: Boolean, saving: Boolean, conflicts: List<Slot>, save: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Primary(when {
        saving -> "Saving…"
        conflicts.isNotEmpty() -> "Review overlap"
        else -> label
    }, enabled = valid && !saving, icon = if (conflicts.isEmpty()) Glyph.Check else Glyph.Clock,
        color = if (conflicts.isEmpty()) Cyan else Amber) {
        if (conflicts.isEmpty()) save() else confirm = true
    }
    if (confirm) Confirm(
        "Keep overlapping plans?",
        "This overlaps " + conflicts.joinToString { "${it.name} at ${clock(it.start)}" } +
            ". You can return to the form to choose a free slot.",
        "Save anyway", { confirm = false }, confirm = save,
    )
}
