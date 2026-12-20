package app.visionjar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
fun DurationControl(minutes: Int, update: (Int) -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Duration · ${duration(minutes)}", modifier = Modifier.weight(1f))
        Link("Custom") { custom = true }
    }
    Choices(lengths, minutes, ::duration, update)
    if (custom) InputDialog("Duration", "Minutes", minutes.toString(), 5..720, { custom = false }) {
        update(it.toInt())
    }
}

@Composable
fun FindTimeScreen(request: Page.FindTime) {
    val ui = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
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
    val after = if (day == today) ui.minute + 1 else 0
    val starts = remember(day, after, minutes, id, period, buffer, ui.plan, ui.now.zone) {
        val from = searchStart(day, after, originalDay, original, request.preferred)
        ui.plan.nextOpenings(day, from, minutes, id, period, if (buffer) 10 else 0, request.preferred ?: original, ui.now.zone)
    }
    val slot = selected?.let { Opening(day, it, minutes) } ?: starts.firstOrNull()
    val conflicts = slot?.let { ui.plan.conflicts(it.day, it.start, it.minutes, id) }.orEmpty()
    val issue = when {
        slot == null -> "No free slot in the next seven days. Try another time of day or a shorter duration."
        slot.day < today || slot.day == today && slot.start <= ui.minute -> "Pick a time later than now."
        slot.start == original && slot.day == originalDay -> "This is the current time. Choose a new start."
        !slot.validIn(ui.now.zone) -> "The clock changes at this time. Choose another slot."
        conflicts.isNotEmpty() -> "Overlaps " + conflicts.joinToString { it.name }
        else -> null
    }

    fun setDate(value: Long) { day = value; selected = null }

    PageColumn(if (id == null) "Find time" else "Reschedule", footer = {
        Primary(when {
            slot == null -> "Choose a time"
            id == null -> if (makeTask) "Create task" else "Create appointment"
            else -> "Move to ${slot.day.label("EEE")} · ${clock(slot.start)}"
        }, enabled = issue == null, icon = Glyph.Check) {
            if (slot != null) {
                when {
                    id != null -> { vm.reschedule(slot, entry, task); nav.pop() }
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
    }) {
        if (id == null) {
            Choices(listOf(false, true), makeTask, { if (it) "Task" else "Appointment" }) { makeTask = it }
        } else {
            Title(entry?.step?.name ?: task!!.title)
            Body(listOfNotNull(originalDay?.label() ?: "No deadline", original?.let(::clock), duration(minutes)).joinToString(" · "))
        }
        Choices(listOf(today, today + 1, today + 2), day, {
            when (it) { today -> "Today"; today + 1 -> "Tomorrow"; else -> it.label("EEE, d") }
        }) { setDate(it) }
        DateField(day, "Search from", ::setDate)
        if (entry == null || entry.step.start == null) {
            DurationControl(minutes) { minutes = it; selected = null }
        }
        Choices(PartOfDay.entries, period, { if (it == PartOfDay.Any) "Any time" else it.name }) {
            period = it
            selected = null
        }
        SwitchRow("Allow a 10 min gap", buffer, "Between suggestions and nearby plans") {
            buffer = it
            selected = null
        }
        if (starts.isNotEmpty()) {
            val recommended = starts.first().day
            Label(if (recommended != day) "Next available · ${recommended.label()}" else "Free slots · ${day.label()}", Cyan)
            for (option in starts) {
                val active = slot == option
                Row(Modifier.fillMaxWidth().clip(Corners)
                    .background(if (active) Cyan.copy(.13f) else Panel)
                    .border(1.dp, if (active) Cyan.copy(.65f) else Line, Corners)
                    .clickable { day = option.day; selected = option.start }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.Clock, null, Modifier.size(18.dp), if (active) Cyan else Muted)
                    Spacer(Modifier.width(12.dp))
                    Title(option.label, Modifier.weight(1f))
                    RadioButton(active, onClick = null, modifier = Modifier.size(40.dp))
                }
            }
        }
        Body("Suggestions keep MY TIME free and stay between 6 AM and 11 PM.")
        TimeField("Choose your own start · ${day.label("MMM d")}",
            selected ?: starts.firstOrNull()?.start ?: original ?: 540, Modifier.fillMaxWidth()) { selected = it }
        if (original != null && originalDay != null && originalDay >= today) {
            Link("Tomorrow, same time") { day = originalDay + 1; selected = original }
        }
        if (issue != null) Glass(accent = Amber, glow = true) { Body(issue, Amber) }
        else if (slot != null) {
            Body("${slot.day.label()} · ${slot.label}", Aqua)
            if (entry?.routineId != null || task?.series != null) Body("Only this occurrence will move.")
        }
        if (entry != null && entry.step.kind != Kind.Personal) {
            Link("Just mark postponed", Amber) { vm.status(entry, Status.Postponed); nav.pop() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConflictOptions(day: Long, id: String, minutes: Int, conflicts: List<Slot>, pick: (Opening) -> Unit) {
    val ui = LocalState.current
    Glass(accent = Amber, glow = true, padding = 12) {
        Label("Overlaps", Amber)
        Body(conflicts.joinToString { "${it.name} (${clock(it.start)})" }, Ice)
        val firstDay = maxOf(day, ui.today)
        val options = ui.plan.nextOpenings(firstDay, if (firstDay == ui.today) ui.minute + 1 else 0, minutes, id)
        if (options.isNotEmpty()) {
            Body("Free slots · ${options.first().day.label()}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in options) AssistChip({ pick(option) }, { Text(clock(option.start)) })
            }
        }
    }
}
