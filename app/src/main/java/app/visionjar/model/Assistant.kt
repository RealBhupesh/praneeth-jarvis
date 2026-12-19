package app.visionjar.model

sealed interface Proposal {
    data class Appointment(val entry: Entry) : Proposal
    data class NewTask(val todo: Todo) : Proposal
    data class Move(val tasks: List<Todo>, val to: Long) : Proposal
    data class Water(val ml: Int) : Proposal
    data class Review(val entry: Entry) : Proposal
}

data class Answer(val message: String, val proposal: Proposal? = null)

/** The interpreter has no database handle. Mutations always require an explicit UI action. */
class Assistant(private val plan: Planner, private val today: Long, private val now: Int) {
    private val timeExpression = Regex("""\bat\s+(\d{1,2})(?::(\d\d))?\s*([ap]m)?\b""", RegexOption.IGNORE_CASE)
    private val dateExpression = Regex("""\b(today|tomorrow)\b""", RegexOption.IGNORE_CASE)
    private val prefix = Regex("""^(?:hey\s+)?jarvis[,! ]*""", RegexOption.IGNORE_CASE)

    fun ask(input: String): Answer {
        val command = input.trim().replaceFirst(prefix, "").trim().trimEnd('.', '?', '!')
        val q = command.lowercase().replace('’', '\'')
        val day = if ("tomorrow" in q) today + 1 else today
        val whenLabel = if (day == today) "today" else "tomorrow"
        return when {
            q.startsWith("move") && "task" in q && day > today -> {
                val tasks = plan.allTasks(today).filter { it.completed == null && (it.due ?: today) <= today }
                if (tasks.isEmpty()) Answer("There are no unfinished tasks due today, overdue or undated.")
                else Answer(
                    "Move ${tasks.size} unfinished tasks to tomorrow?\n\n" +
                        tasks.joinToString("\n") { "• ${it.title}" } +
                        "\n\nThey’ll be unscheduled, with no timed reminders. Future deadlines stay as they are.",
                    Proposal.Move(tasks, day),
                )
            }
            "water" in q && (q.startsWith("log") || q.startsWith("add") || "drank" in q) -> {
                val ml = Regex("""\b(\d{1,5})\s*ml\b""").find(q)?.groupValues?.get(1)?.toInt()
                if (ml != null && ml in 1..10000 && day == today) Answer("Log $ml ml for today?", Proposal.Water(ml))
                else Answer("Try “Log 250 ml of water” for today.")
            }
            q.startsWith("add ") || q.startsWith("remind me ") -> create(command, day, whenLabel)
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
                val next = plan.next(today, now)
                if (next == null) Answer("Nothing else is scheduled in the next 30 days.")
                else Answer("Next up: ${next.second.name} · ${next.first.label()} at ${clock(next.second.start)}.")
            }
            "missed" in q || "couldn't" in q || "didn't" in q || "could not" in q -> {
                val missed = plan.entries(today).firstOrNull {
                    it.open && it.step.kind == Kind.Mandatory && (it.step.start ?: 1440) < now &&
                        ("morning" !in q || (it.step.start ?: 1440) < 720)
                }
                if (missed == null) Answer("I couldn’t find any missed mandatory activities. Nothing changed.")
                else {
                    val times = plan.suggestions(today, now, missed.step.duration, missed.id)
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

    private fun create(command: String, day: Long, whenLabel: String): Answer {
        val reminder = command.startsWith("remind", true) || command.startsWith("add task ", true)
        val time = timeExpression.find(command)
        if (time == null && Regex("""\bat\b""", RegexOption.IGNORE_CASE).containsMatchIn(command))
            return Answer("Please give a time like 8 PM or 20:00.")
        val minute = time?.let {
            val (hour, min, period) = it.destructured
            val h = hour.toInt()
            val m = min.toIntOrNull() ?: 0
            if (m > 59 || (if (period.isEmpty()) h !in 0..23 else h !in 1..12))
                return Answer("Please give a valid time like 8 PM or 20:00.")
            if (period.isEmpty()) h * 60 + m else (h % 12 + if (period.equals("pm", true)) 12 else 0) * 60 + m
        }
        val name = command.replaceFirst(Regex("""^(add\s+(?:task\s+)?|remind me\s+(?:to\s+)?)""", RegexOption.IGNORE_CASE), "")
            .replace(timeExpression, "").replace(dateExpression, "").trim()
        if (name.isBlank() || name.length > 512) return Answer("What would you like me to add?")
        val conflicts = minute?.let { plan.conflicts(day, it, if (reminder) 30 else 60) }.orEmpty()
        val warning = if (conflicts.isEmpty()) "" else "\nOverlaps ${conflicts.joinToString { it.name }}. Review the time first."
        return if (reminder) {
            val at = minute ?: 540
            Answer("Create a reminder for “$name” $whenLabel at ${clock(at)}?$warning",
                Proposal.NewTask(Todo(title = name, due = day, time = at, reminder = 0)))
        } else {
            val step = Step(name = name, start = minute, end = minute?.let { (it + 60) % 1440 }, kind = Kind.Event)
            Answer("Add “$name” $whenLabel${minute?.let { " at ${clock(it)} for 1h" }.orEmpty()}?$warning",
                Proposal.Appointment(Entry(day = day, step = step)))
        }
    }
}
