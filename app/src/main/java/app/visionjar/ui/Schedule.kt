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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.currentRoutines
import app.visionjar.model.*

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

fun daysLabel(days: Int, interval: Int = 1): String {
    val base = when (days) {
        127 -> "Every day"
        31 -> "Weekdays"
        96 -> "Weekends"
        else -> dayNames.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
    }
    return if (interval > 1) "$base · every $interval weeks" else base
}

@Composable
fun ScheduleScreen() {
    val state = LocalState.current
    val nav = LocalNav.current
    val route = nav.route
    val day = route.day ?: state.today
    TabColumn {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Heading("SCHEDULE", 29, modifier = Modifier.weight(1f))
            FilledTonalButton({ nav.push(Page.FindTime(day)) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Icon(Glyph.Clock, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Find time")
            }
        }
        Segments(ScheduleView.entries, route.schedule) { nav.schedule(day, it) }
        when (route.schedule) {
            ScheduleView.Day -> DayView(day)
            ScheduleView.Week -> WeekView(day)
            ScheduleView.Month -> MonthView(day)
            ScheduleView.Routines -> RoutinesView()
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Stepper(text: String, detail: String, previous: () -> Unit, reset: () -> Unit, next: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Left, "Previous", onClick = previous)
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = reset).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Heading(text, 21)
            Label(detail, Cyan)
        }
        ActionIcon(Glyph.Right, "Next", onClick = next)
    }
}

@Composable
private fun DayView(day: Long) {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val plan = state.plan
    val today = state.today
    val entries = plan.entries(day)
    val slots = plan.slots(day).filter { it.start < 1440 }
    val score = entries.score()
    var sheet by remember { mutableStateOf<Entry?>(null) }
    val relative = when (day - today) { 0L -> "Today"; 1L -> "Tomorrow"; -1L -> "Yesterday"; else -> day.label("yyyy") }
    Stepper(day.label("EEEE, MMM d"), relative, { nav.schedule(day - 1) }, { nav.schedule(today) }) { nav.schedule(day + 1) }

    DateStrip(day)
    val holiday = plan.exception(day)
    val routines = plan.routines(day).filter { plan.active(day, it) }
    Glass(onClick = { nav.push(Page.Exceptions(day)) }, padding = 14) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HudRing((score.percent ?: 0) / 100f, Modifier.size(58.dp), detailed = false) {
                Text(score.label(), color = Ice, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Title(when {
                    holiday != null && routines.isEmpty() -> "Holiday · routines off"
                    routines.isEmpty() -> "No routine"
                    else -> routines.joinToString(" + ") { it.name }
                })
                Body(if (score.total == 0) "No mandatory activities" else "${score.done} of ${score.total} mandatory done · tap for day exceptions")
            }
        }
    }

    // Include overnight carry-in and protected breaks. Resolve a clash from its warning.
    val busy = slots.filter { it.open }
    val clashes = busy.flatMapIndexed { i, a -> busy.drop(i + 1).filter { b -> a.overlaps(b.start, b.end) }.map { a to it } }
    if (clashes.isNotEmpty()) Glass(accent = Amber, glow = true, padding = 14) {
        Label("Overlap detected", Amber)
        for ((a, b) in clashes.take(3)) {
            val move = if (b.entry?.step?.kind == Kind.Personal) a else b
            Body("${a.name} (${clock(a.start)}) overlaps ${b.name} (${clock(b.start)})", Ice)
            Link("Reschedule ${move.name}", Amber) {
                nav.push(Page.FindTime(day, entry = move.entry, task = move.todo))
            }
        }
    }

    if (day == today && clashes.isEmpty()) {
        val missed = slots.firstOrNull { it.open && it.end <= state.minute && it.entry?.step?.kind == Kind.Mandatory }
        if (missed != null) Glass(padding = 12) {
            OptionRow(Glyph.Clock, "Still need time for ${missed.name}?", "Find a free ${duration(missed.end - missed.start)} slot", Amber) {
                nav.push(Page.FindTime(day, entry = missed.entry))
            }
        }
    }
    if (slots.isEmpty() && entries.none { it.step.start == null }) Glass {
        Empty("Nothing scheduled", "Add an activity, or let this day stay free.")
    } else Glass(padding = 6) {
        val now = if (day == today) state.minute else null
        for (slot in slots) TimelineRow(slot, now,
            onTick = { slot.entry?.let { vm.status(it, if (it.status == Status.Completed) Status.Pending else Status.Completed) }
                ?: slot.todo?.let { vm.complete(it, today) } },
            onClick = { slot.entry?.let { sheet = it } ?: slot.todo?.let(nav::edit) })
        for (entry in entries.filter { it.step.start == null }) TimelineRow(Slot(1440, 1440, entry), null,
            onTick = { vm.status(entry, if (entry.status == Status.Completed) Status.Pending else Status.Completed) },
            onClick = { sheet = entry })
    }

    val due = plan.tasks(day).filter { it.time == null }
    if (due.isNotEmpty()) {
        Section("Due ${if (day == today) "today" else day.label()}")
        for (task in due) TaskRow(task, today, state.minute, { vm.complete(task, today) }) { nav.edit(task) }
    }

    val free = plan.personalMinutes(day, if (day == today) state.minute else 0)
    OptionRow(Glyph.Time, "MY TIME", if (free > 0) "${duration(free)} reserved for you" else "Plan nothing, or something fun", Lilac) {
        nav.push(Page.MyTime(day))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton({ nav.push(Page.EntryForm(Entry(day = day, step = Step(start = 1080, end = 1140, kind = Kind.Event, category = "Personal")))) },
            Modifier.weight(1f).heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) { Text("+ Appointment") }
        OutlinedButton({ nav.push(Page.TaskForm(Todo(due = day))) },
            Modifier.weight(1f).heightIn(min = 50.dp), shape = RoundedCornerShape(15.dp)) { Text("+ Task") }
    }
    sheet?.let { EntrySheet(it) { sheet = null } }
}

@Composable
private fun WeekView(day: Long) {
    val state = LocalState.current
    val nav = LocalNav.current
    val plan = state.plan
    val start = day.monday
    val week = plan.summary(start, minOf(start + 6, state.today))
    Stepper("${start.label("MMM d")} – ${(start + 6).label("MMM d")}",
        if (start == state.today.monday) "This week" else "Week", { nav.schedule(day - 7, ScheduleView.Week) },
        { nav.schedule(state.today, ScheduleView.Week) }) { nav.schedule(day + 7, ScheduleView.Week) }
    if (start <= state.today) Glass(padding = 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Week so far", Cyan)
                Title(if (week.score.total == 0) "No mandatory activities yet" else "${week.score.done} of ${week.score.total} completed")
            }
            Text(week.score.label(), color = Cyan, fontFamily = Display, fontSize = 30.sp)
        }
    }
    for (date in start..start + 6) {
        val entries = plan.entries(date)
        val score = entries.score()
        val tasks = plan.tasks(date)
        val isToday = date == state.today
        Glass(onClick = { nav.schedule(date) }, glow = isToday, padding = 12) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.width(46.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(date.label("EEE"), if (isToday) Cyan else Muted)
                    Text(date.date.dayOfMonth.toString(), color = Ice, fontFamily = Display, fontSize = 24.sp)
                }
                Column(Modifier.weight(1f)) {
                    val names = plan.routines(date).filter { plan.active(date, it) }.joinToString(" + ") { it.name }
                    Title(names.ifEmpty { if (plan.exception(date) != null) "Holiday" else "Free day" }, lines = 1)
                    Body(buildList {
                        if (score.total > 0) add("${score.total} activities")
                        val events = entries.count { it.step.kind == Kind.Event }
                        if (events > 0) add("$events appointment${if (events > 1) "s" else ""}")
                        if (tasks.isNotEmpty()) add("${tasks.size} task${if (tasks.size > 1) "s" else ""}")
                    }.joinToString(" · ").ifEmpty { "Nothing planned" }, lines = 1)
                }
                if (date <= state.today && score.total > 0) HudRing((score.percent ?: 0) / 100f, Modifier.size(44.dp), detailed = false) {
                    Text("${score.percent}", color = Ice, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun MonthView(day: Long) {
    val state = LocalState.current
    val nav = LocalNav.current
    val plan = state.plan
    val first = day.date.withDayOfMonth(1)
    val length = first.lengthOfMonth()
    val offset = first.dayOfWeek.value - 1
    Stepper(first.day.label("MMMM yyyy"), if (first.day <= state.today && state.today < first.day + length) "This month" else "Month",
        { nav.schedule(first.minusMonths(1).day, ScheduleView.Month) }, { nav.schedule(state.today, ScheduleView.Month) }) {
        nav.schedule(first.plusMonths(1).day, ScheduleView.Month)
    }
    Glass(padding = 10) {
        Row(Modifier.fillMaxWidth()) {
            for (name in dayNames) Text(name.take(2), Modifier.weight(1f), color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center)
        }
        val cells = offset + length
        for (row in 0 until (cells + 6) / 7) Row(Modifier.fillMaxWidth()) {
            for (col in 0..6) {
                val index = row * 7 + col - offset
                Box(Modifier.weight(1f).heightIn(min = 54.dp).padding(2.dp)) {
                    if (index in 0 until length) {
                        val date = first.day + index
                        val score = plan.entries(date).score()
                        val tasks = plan.tasks(date).count { it.completed == null }
                        val isToday = date == state.today
                        val color = when {
                            score.total == 0 -> Muted
                            date > state.today -> Blue
                            (score.percent ?: 0) >= 80 -> Aqua
                            (score.percent ?: 0) >= 50 -> Cyan
                            else -> Amber
                        }
                        Column(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (isToday) Cyan.copy(.14f) else Color.Transparent)
                            .border(1.dp, if (isToday) Cyan.copy(.5f) else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { nav.schedule(date) }.padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${index + 1}", color = if (isToday) Cyan else Ice, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
                            if (score.total > 0) {
                                if (date <= state.today) Text("${score.percent}%", color = color, fontSize = 9.sp, lineHeight = 11.sp)
                                else Box(Modifier.size(5.dp).background(color, CircleShape))
                            }
                            if (tasks > 0) Box(Modifier.size(5.dp).background(Amber, CircleShape))
                        }
                    }
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Legend(Aqua, "80%+"); Legend(Cyan, "50%+"); Legend(Amber, "Tasks / below 50%")
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).background(color, CircleShape)); Text(text, color = Muted, fontSize = 11.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutinesView() {
    val state = LocalState.current
    val nav = LocalNav.current
    val vm = LocalVm.current
    val today = state.today
    var choosing by remember { mutableStateOf(false) }
    val routines = state.plan.records.currentRoutines()
    val month = remember(state.plan, today) {
        (today - 29..today).flatMap { state.plan.entries(it) }.filter { it.step.kind == Kind.Mandatory }.groupBy { it.routineId }
    }
    Body("Assign your days once. Past days keep their original plan.")
    for (routine in routines) {
        val score = month[routine.id].orEmpty().score()
        Glass(onClick = { nav.push(Page.RoutineForm(routine, true)) }, padding = 14) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BadgeIcon(Glyph.Routine, if (routine.paused) Muted else Cyan)
                Column(Modifier.weight(1f)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Title(routine.name, lines = 2)
                        if (routine.paused) Pill("Paused", Amber)
                        if (routine.effective > today) Pill("From ${routine.effective.label("MMM d")}", Blue)
                    }
                    Body(daysLabel(routine.days, routine.interval), lines = 1)
                    val timed = routine.steps.mapNotNull { it.start }
                    Body("${routine.steps.size} activities" + if (timed.isNotEmpty()) " · ${clock(timed.min())}" else "", lines = 2)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(score.label(), color = Cyan, fontFamily = Display, fontSize = 22.sp)
                    Label("30 days")
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Link(if (routine.paused) "Resume" else "Pause", Amber) { vm.pauseRoutine(routine, today) }
                Link(if (LocalDensity.current.fontScale >= 1.2f) "Exceptions" else "Today's exceptions", Muted) {
                    nav.push(Page.Exceptions(today))
                }
                Link("Edit") { nav.push(Page.RoutineForm(routine, true)) }
            }
        }
    }
    if (routines.isEmpty()) Glass { Empty("No routines yet", "Start from a template and adjust it to your life.") }
    Primary("New routine", icon = Glyph.Plus) { choosing = true }
    if (choosing) AlertDialog({ choosing = false }, title = { Heading("Start from") }, confirmButton = {},
        dismissButton = { Link("Cancel", Muted) { choosing = false } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (template in Templates.all) OptionRow(Glyph.Routine, template.name,
                    if (template.steps.isEmpty()) "Blank routine" else "${template.steps.size} activities · ${daysLabel(template.days)}") {
                    choosing = false
                    nav.push(Page.RoutineForm(Templates.routine(template, today)))
                }
            }
        })
}

/** Holidays and one-off changes for a single date. The permanent routine is untouched. */
@Composable
fun ExceptionsScreen(date: Long) {
    val state = LocalState.current
    val vm = LocalVm.current
    val plan = state.plan
    val holiday = plan.exception(date)
    PageColumn("Day exceptions") {
        Label(date.label("EEEE, MMMM d, yyyy"), Cyan)
        Body("Changes here affect only this date. Your routines and past records stay exactly as they are.")
        Glass(accent = Amber, glow = holiday != null) {
            SwitchRow("Holiday / day off", holiday != null, "Turn off every routine for this date") { on ->
                vm.edit(if (on) "Marked as a day off" else "Routines restored") {
                    if (on) put(ExceptionDay(date)) else remove(ExceptionDay(date))
                }
            }
        }
        if (holiday != null) {
            Body("Your weekday overrides are saved. Turn off the holiday to use them again.")
            return@PageColumn
        }
        Section("Routines on this date")
        val routines = plan.routines(date)
        if (routines.isEmpty()) Empty("No routines exist yet")
        for (routine in routines) {
            val override = plan.exception(date, routine.id)
            val active = plan.active(date, routine)
            Glass(padding = 12) {
                SwitchRow(routine.name, active, when {
                    override != null -> "Changed for this date only"
                    routine.runs(date) -> "Scheduled by default"
                    else -> "Not scheduled by default"
                }) { on ->
                    vm.edit {
                        val normal = routine.runs(date)
                        if (on == normal) override?.let { remove(it) }
                        else put(ExceptionDay(date, routine.id, on))
                    }
                }
            }
        }
        Body("To swap routines for one day, turn one off and the other on.")
    }
}
