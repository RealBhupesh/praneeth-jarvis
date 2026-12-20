package app.visionjar.model

import java.time.ZoneId

sealed interface Proposal {
    data class Appointment(val entry: Entry) : Proposal
    data class NewTask(val todo: Todo) : Proposal
    data class Move(val tasks: List<Todo>, val to: Long) : Proposal
    data class Water(val ml: Int) : Proposal
    sealed interface Preview : Proposal
    data class Review(val entry: Entry) : Preview
    data class Plan(val day: Long) : Preview
    data class Find(
        val day: Long, val minutes: Int, val period: PartOfDay,
        val entry: Entry? = null, val task: Todo? = null, val preferred: Int? = null,
    ) : Preview
}

data class Answer(val message: String, val proposal: Proposal? = null)

/** Check a chat draft both when presenting it and in the transaction that would save it. */
fun Planner.draftIssue(proposal: Proposal, today: Long, now: Int, zone: ZoneId = ZoneId.systemDefault()): String? {
    val slot = when (proposal) {
        is Proposal.Appointment -> with(proposal.entry) {
            if (day < today) return "That day has passed."
            Opening(day, step.start ?: return null, step.duration)
        }
        is Proposal.NewTask -> with(proposal.todo) {
            Opening(due ?: return null, time ?: return null, minutes)
        }
        else -> return null
    }
    if (slot.day < today || slot.day == today && slot.start <= now) return "That time has passed."
    if (!slot.validIn(zone)) return "The clock changes at that time."
    val busy = conflicts(slot.day, slot.start, slot.minutes)
    return if (busy.isEmpty()) null else "Overlaps ${busy.joinToString { it.name }}."
}

/** The interpreter has no database handle. Mutations always require an explicit UI action. */
class Assistant(private val plan: Planner, private val today: Long, private val now: Int,
                private val zone: ZoneId = ZoneId.systemDefault()) {
    private val timeExpression = Regex("""\bat\s+(\d{1,2})(?::(\d\d))?\s*([ap]m)?\b(?!:\d)""", RegexOption.IGNORE_CASE)
    private val lengthExpression = Regex(
        """\b(?:(\d{1,4})\s*(?:hours?|hrs?|h)(?:\s*(?:and\s+)?(\d{1,3})\s*(?:minutes?|mins?|m))?|(\d{1,4})\s*(?:minutes?|mins?|m))\b""",
        RegexOption.IGNORE_CASE,
    )
    private val prefix = Regex("""^(?:hey\s+)?jarvis[,! ]*""", RegexOption.IGNORE_CASE)

    // Match the entire request so a title like “Call tasks” cannot trigger a group move.
    private val groupMove = Regex("""move (?:(?:all (?:of )?)?my |all )?(?:(?:all|overdue|unfinished|pending) )?tasks""")

    private fun dayName(day: Long) = when (day) {
        today -> "today"
        today + 1 -> "tomorrow"
        else -> day.label("EEE, MMM d, yyyy")
    }

    fun ask(input: String): Answer {
        val raw = input.trim().replaceFirst(prefix, "").trim().trimEnd('.', '?', '!')
        val dates = commandDates(raw, today)
            ?: return Answer("Please give one upcoming date, such as Friday or ${(today + 1).date}. For a move, try “Move gym from Monday to Tuesday”.")
        val command = dates.text
        val q = command.lowercase().replace('’', '\'')
        val day = dates.day
        val whenLabel = dayName(day)
        val moving = q.startsWith("move ") || q.startsWith("reschedule ") || q.startsWith("postpone ") || q.startsWith("delay ")
        if (dates.source != null && !moving) return Answer("Choose a single day, or name the item you want to move.")
        return when {
            q in listOf("plan", "plan my day", "plan my tasks", "schedule my tasks") -> {
                val count = plan.planningCandidates(today, now, day).size
                val detail = if (count == 0) "No flexible tasks are waiting for $whenLabel."
                    else "Review up to ${minOf(count, PLAN_LIMIT)} ${if (count == 1) "task" else "tasks"} for $whenLabel. You choose which times to save."
                Answer(detail, Proposal.Plan(day))
            }
            q == "find" || q.startsWith("find ") || q.startsWith("when can i fit ") -> find(command, day)
            groupMove.matches(q) -> {
                if (day != today + 1 || dates.source != null)
                    return Answer("For group moves, try “Move unfinished tasks to tomorrow” or “Plan my day” to preview specific times.")
                val tasks = plan.allTasks(today).filter {
                    if ("overdue" in q) it.overdue(today, now) else it.completed == null && (it.due ?: today) <= today
                }
                if (tasks.isEmpty()) Answer(if ("overdue" in q) "There are no overdue tasks."
                    else "There are no unfinished tasks due today, overdue or undated.")
                else Answer(
                    "Move ${tasks.size} ${if ("overdue" in q) "overdue" else "unfinished"} " +
                        "${if (tasks.size == 1) "task" else "tasks"} to tomorrow?\n\n" +
                        tasks.joinToString("\n") { "• ${it.title}" } +
                        "\n\nThis clears their scheduled times and custom reminders. Future deadlines stay as they are.",
                    Proposal.Move(tasks, day),
                )
            }
            moving -> find(command, day, moving = true, source = dates.source)
            "water" in q && (q.startsWith("log") || "drank" in q || q == "add water" ||
                q.startsWith("add ") && Regex("""\d\s*ml\b""").containsMatchIn(q)) -> {
                val ml = Regex("""\b(\d{1,5})\s*ml\b""").find(q)?.groupValues?.get(1)?.toInt()
                if (ml != null && ml in 1..10000 && day == today) Answer("Log $ml ml for today?", Proposal.Water(ml))
                else Answer("Try “Log 250 ml of water” for today.")
            }
            q.startsWith("add ") || q.startsWith("remind me ") -> create(command, day)
            "water" in q -> Answer("You’ve logged ${plan.consumed(today)} ml of your ${plan.goal(today)} ml target today.")
            "consisten" in q || "progress" in q || "completion" in q -> {
                val start = when {
                    "month" in q -> today.date.withDayOfMonth(1).day
                    "week" in q -> today.monday
                    else -> today
                }
                val score = plan.summary(start, today).score
                if (score.total == 0) Answer("No mandatory activities were planned for this period.")
                else Answer("${start.label()} – ${today.label()}\n${score.done} of ${score.total} mandatory activities complete · ${score.label()}.")
            }
            "free time" in q || "my time" in q -> {
                val minutes = plan.personalMinutes(day, if (day == today) now else 0)
                if (minutes == 0) Answer("No reserved MY TIME left $whenLabel. You can still enjoy a spontaneous break.")
                else Answer("You have ${duration(minutes)} of reserved MY TIME left $whenLabel. It’s yours to enjoy.")
            }
            "next" in q -> {
                val next = plan.next(day, if (day == today) now else -1)
                if (next == null) Answer("Nothing else is scheduled in the next 30 days.")
                else Answer("Next up: ${next.second.name} · ${next.first.label()} at ${clock(next.second.start)}.")
            }
            "missed" in q || "couldn't" in q || "didn't" in q || "could not" in q -> {
                val missed = plan.entries(today).firstOrNull {
                    it.open && it.step.kind == Kind.Mandatory && (it.step.start ?: 1440) + it.step.duration <= now &&
                        ("morning" !in q || (it.step.start ?: 1440) < 720)
                }
                if (missed == null) Answer("I couldn’t find any missed mandatory activities. Nothing changed.")
                else {
                    val times = plan.openings(today, now + 1, missed.step.duration, missed.id, zone = zone).map { it.start }
                    val suggestion = if (times.isEmpty()) "There’s no clear slot left today."
                    else "Available times: ${times.joinToString { clock(it) }}."
                    Answer("Let’s take it one step at a time. Review ${missed.step.name}? $suggestion", Proposal.Review(missed))
                }
            }
            "schedule" in q || "timeline" in q || "routine" in q || "task" in q -> {
                val items = plan.slots(day).map { "${if (it.start < 0) "Ongoing" else clock(it.start)} · ${it.name}" +
                    if (it.open) "" else if (it.skipped) " (skipped)" else " ✓" } +
                    plan.entries(day).filter { it.step.start == null }.map { "Anytime · ${it.step.name}" } +
                    plan.tasks(day).filter { it.time == null }.map { "Due · ${it.title}" }
                Answer(if (items.isEmpty()) "Your schedule is clear $whenLabel." else items.joinToString("\n"))
            }
            else -> Answer("I can check your schedule, next activity, free time, water or weekly progress. Try “Add gym at 8 PM” or “Remind me to cook lunch tomorrow”.")
        }
    }

    private fun lengthInMinutes(match: MatchResult): Int {
        val (hours, extra, minutes) = match.destructured
        return (hours.toIntOrNull() ?: 0) * 60 + (extra.toIntOrNull() ?: minutes.toIntOrNull() ?: 0)
    }

    private fun find(command: String, requestedDay: Long, moving: Boolean = false, source: Long? = null): Answer {
        val q = command.lowercase()
        var day = requestedDay
        val length = lengthExpression.find(q)
        val requested = length?.let(::lengthInMinutes)
        if (requested != null && requested !in 5..720) return Answer("Choose a duration between 5 minutes and 12 hours.")
        // A delay changes the start, never the existing activity's duration.
        val relativeName = if (moving && length != null) {
            val before = q.take(length.range.first).trimEnd()
            val after = q.drop(length.range.last + 1).trim()
            val unit = Regex("""\s+(by|for|in)$""")
            if (after == "later" || after.isEmpty() && unit.containsMatchIn(before)) before.replace(unit, "") else null
        } else null
        val period = when {
            relativeName != null -> PartOfDay.Any
            "morning" in q -> PartOfDay.Morning
            "afternoon" in q -> PartOfDay.Afternoon
            "evening" in q || "tonight" in q -> PartOfDay.Evening
            else -> PartOfDay.Any
        }
        var entry: Entry? = null
        var task: Todo? = null
        val normalized = q.replace(Regex("""\b(?:to|until)\s+(?=\d)"""), "at ")
        val times = timeExpression.findAll(normalized).toList()
        if (times.size > 1) return Answer("Choose one preferred start time.")
        val time = times.singleOrNull()
        if (time == null && Regex("""\bat\s+""").containsMatchIn(normalized))
            return Answer("Please use a valid time like 8 PM or 20:00.")
        var preferred = time?.let { parseTime(it) ?: return Answer("Please use a valid time like 8 PM or 20:00.") }
        if (moving) {
            if (relativeName != null && (time != null || day != today || source != null))
                return Answer("Choose a delay or a specific date and time, one at a time.")
            val name = (relativeName ?: normalized).substringAfter(' ').replace(Regex("""^(my |the )"""), "")
                .replace(Regex("""\s+(?:to |until )?(?:(?:this )?(?:morning|afternoon|evening|tonight)\b|at \d).*$"""), "")
                .trim()
            val entries = plan.entries(source ?: today).filter { it.open && it.step.name.equals(name, true) }
            val candidates = if (source == null) plan.allTasks(today).filter { (it.due ?: today) <= today } else plan.tasks(source)
            val tasks = candidates.filter { it.completed == null && it.title.equals(name, true) }
            if (entries.isEmpty() && tasks.isEmpty()) return Answer(
                "I couldn’t find that open item for ${source?.label() ?: "today"}. Try “Move gym from Monday to Tuesday”.",
            )
            if (entries.size + tasks.size > 1) return Answer("More than one item matches “$name”. Open the one you want on your timeline or task list.")
            entry = entries.singleOrNull()
            task = tasks.singleOrNull()
        }
        val minutes = entry?.step?.duration?.takeIf { it > 0 } ?: task?.minutes ?: requested?.takeIf { !moving } ?: 30
        val original = entry?.step?.start ?: task?.time
        val originalDay = entry?.day ?: task?.due
        if (relativeName != null) {
            val target = shiftStart(originalDay ?: today, original ?: now, today, now, requireNotNull(requested), minutes)
            day = target.day
            preferred = target.start
        }
        val floor = if (day == today) now + 1 else 0
        val omit = if (original != null && originalDay != null) Opening(originalDay, original, minutes) else null
        val start = if (period == PartOfDay.Any) searchStart(day, floor, originalDay, original, preferred) else floor
        val matches = plan.nextOpenings(day, start, minutes, entry?.id ?: task?.id,
            period, prefer = preferred ?: original, zone = zone, omit = omit)
        val name = entry?.step?.name ?: task?.title
        val summary = if (matches.isEmpty()) "No matching slots this week. You can adjust the search."
            else buildString {
                append(if (name == null) "Free for ${duration(minutes)}" else "Options for $name")
                append(" · ${matches.first().day.label()}\n")
                append(matches.joinToString("\n") { it.label })
                if (preferred != null && matches.none { it.start == preferred && it.day == day })
                    append("\n${clock(preferred)} doesn’t fit. These alternatives keep MY TIME free.")
            }
        return Answer(summary, Proposal.Find(day, minutes, period, entry, task, preferred))
    }

    private fun parseTime(time: MatchResult): Int? {
        val (hour, min, period) = time.destructured
        val h = hour.toInt()
        val m = min.toIntOrNull() ?: 0
        if (m > 59 || (if (period.isEmpty()) h !in 0..23 else h !in 1..12)) return null
        return if (period.isEmpty()) h * 60 + m else (h % 12 + if (period.equals("pm", true)) 12 else 0) * 60 + m
    }

    private fun create(input: String, requestedDay: Long): Answer {
        val reminder = input.startsWith("remind", true) || input.startsWith("add task ", true)
        val inPrefix = Regex("""(?i)\bin\s*$""")
        val delays = lengthExpression.findAll(input).filter { inPrefix.containsMatchIn(input.take(it.range.first)) }.toList()
        if (delays.size > 1) return Answer("Give one delay, like “in 20 minutes”.")
        val delay = delays.singleOrNull()
        val relativeStart = delay?.let {
            val amount = lengthInMinutes(it)
            if (amount !in 1..1440 || requestedDay != today || timeExpression.containsMatchIn(input))
                return Answer("Choose a delay of up to 24 hours or a specific date and time.")
            // “In 30 minutes” means elapsed time, even across a spring clock change.
            today.date.atStartOfDay().plusMinutes(now.toLong()).atZone(zone).plusMinutes(amount.toLong())
        }
        val day = relativeStart?.toLocalDate()?.day ?: requestedDay
        if (day > 47846L) return Answer("Choose a date before 2101.")
        val whenLabel = dayName(day)
        val command = if (delay == null) input else
            (input.take(delay.range.first).replace(inPrefix, "") + input.drop(delay.range.last + 1))
                .replace(Regex("""\s+"""), " ").trim()
        val times = timeExpression.findAll(command).toList()
        if (times.size > 1) return Answer("Give one start time and a duration, like “at 6 PM for 45 minutes”.")
        val time = times.singleOrNull()
        if (time == null && Regex("""\bat\b""", RegexOption.IGNORE_CASE).containsMatchIn(command))
            return Answer("Please give a time like 8 PM or 20:00.")
        val minute = relativeStart?.toLocalTime()?.minuteOfDay ?: time?.let { parseTime(it) ?: return Answer("Please give a valid time like 8 PM or 20:00.") }
        val lengths = lengthExpression.findAll(command).toList()
        if (lengths.size > 1) return Answer("Give one duration, such as “for 45 minutes”.")
        val length = lengths.singleOrNull()
        val minutes = length?.let(::lengthInMinutes) ?: if (reminder) 30 else 60
        if (minutes !in 5..720) return Answer("Choose a duration between 5 minutes and 12 hours.")
        val title = if (length == null) command else {
            val before = command.take(length.range.first).replace(Regex("""(?i)\bfor\s*$"""), "")
            before + command.drop(length.range.last + 1)
        }
        val name = title.replaceFirst(Regex("""^(add\s+(?:task\s+)?|remind me\s+(?:to\s+)?)""", RegexOption.IGNORE_CASE), "")
            .replace(timeExpression, "").replace(Regex("""\s+"""), " ").trim(' ', ',')
        if (name.isBlank() || name.lowercase() in listOf("add", "task", "remind me", "to") || name.length > 512) return Answer("What would you like me to add?")
        fun draft(message: String, proposal: Proposal): Answer {
            val warning = plan.draftIssue(proposal, today, now, zone)?.let { "\n$it Review the time first." }.orEmpty()
            return Answer(message + warning, proposal)
        }
        val at = if (minute != null || !reminder && length == null) minute else {
            val earliest = maxOf(if (day == today) now + 1 else 0, if (reminder) 540 else 0)
            plan.openings(day, earliest, minutes, limit = 1, zone = zone).firstOrNull()?.start
                ?: return Answer("There’s no open ${duration(minutes)} slot for $whenLabel. Try another date or specify a time.")
        }
        return if (reminder) {
            val start = requireNotNull(at)
            draft("Create a reminder for “$name” $whenLabel at ${clock(start)} for ${duration(minutes)}?",
                Proposal.NewTask(Todo(title = name, due = day, time = start, reminder = 0, minutes = minutes)))
        } else {
            val step = Step(name = name, start = at, end = at?.let { (it + minutes) % 1440 }, kind = Kind.Event)
            draft("Add “$name” $whenLabel${at?.let { " at ${clock(it)} for ${duration(minutes)}" }.orEmpty()}?",
                Proposal.Appointment(Entry(day = day, step = step)))
        }
    }
}
