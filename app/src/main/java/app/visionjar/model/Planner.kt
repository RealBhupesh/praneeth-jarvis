package app.visionjar.model

import kotlin.math.roundToInt

data class Score(val done: Int, val total: Int) {
    val percent: Int? get() = if (total == 0) null else (100.0 * done / total).roundToInt()
    val remaining get() = total - done
}

fun Iterable<Entry>.score(): Score {
    val required = filter { it.step.kind == Kind.Mandatory }
    return Score(required.count { it.status == Status.Completed }, required.size)
}

data class Slot(
    val start: Int,
    val end: Int,
    val entry: Entry? = null,
    val todo: Todo? = null,
) {
    val name get() = entry?.step?.name ?: todo!!.title
    val id get() = entry?.id ?: todo!!.id
    val open get() = entry?.open ?: (todo?.completed == null)
    val skipped get() = entry?.status == Status.Skipped
    fun overlaps(from: Int, to: Int) = start < to && from < end
}

data class Summary(
    val entries: List<Entry>,
    val tasksDone: Int,
    val personalMinutes: Int,
    val water: List<Pair<Long, Int>>,
) {
    val mandatory = entries.filter { it.step.kind == Kind.Mandatory }
    val score = mandatory.score()
    val byRoutine = mandatory.groupBy { it.routineId }.values.map { it.last().routineName.orEmpty() to it.score() }
    fun frequent(status: Status) = mandatory.filter { it.status == status }
        .groupingBy { it.step.name }.eachCount().toList().sortedByDescending { it.second }.take(3)
}

/** A read-only projection of a single, consistent database snapshot. No midnight job
 * is required to see a new day, to backfill a week offline, or to preview next month. */
class Planner(val records: Records) {
    private val versions = records.routines.groupBy { it.id }.values.map { list -> list.sortedBy { it.effective } }
    private val exceptions = records.exceptions.groupBy { it.day }
    private val entries = records.entries.groupBy { it.day }
    private val changed = records.entries.mapTo(hashSetOf()) { it.id }
    private val drinks = records.drinks.groupBy { it.day }
    private val templates = records.todos.filter { it.repeat != Repeat.None }
    private val overrides = records.todos.filter { it.repeat == Repeat.None }
    private val taskIds = overrides.mapTo(hashSetOf()) { it.id }
    private val scheduled = overrides.groupBy { it.due }
    private val taskOrder = compareBy<Todo> { it.due ?: Long.MAX_VALUE }.thenBy { it.time ?: 1440 }.thenByDescending { it.priority }

    fun routines(day: Long) = versions.mapNotNull { versions ->
        versions.lastOrNull { it.effective <= day }?.takeUnless { it.deleted }
    }.sortedBy { it.name.lowercase() }

    fun exception(day: Long, id: String = "") = exceptions[day]?.find { it.routineId == id }

    fun active(day: Long, routine: Routine): Boolean =
        exception(day) == null && (exception(day, routine.id)?.include ?: routine.runs(day))

    fun entries(day: Long): List<Entry> = buildList {
        addAll(entries[day].orEmpty().filterNot { it.hidden })
        for (routine in routines(day)) {
            if (!active(day, routine)) continue
            for (step in routine.steps) {
                val id = "${routine.id}:${step.id}:$day"
                if (id !in changed) add(Entry(id, day, step, routine.id, routine.name))
            }
        }
    }.sortedBy { it.step.start ?: 1440 }

    private fun occurrence(rule: Todo, day: Long): Todo? {
        if (!rule.repeatsOn(day)) return null
        val id = "${rule.id}:$day"
        if (id in taskIds) return null
        return rule.copy(id = id, due = day, repeat = Repeat.None, series = rule.id)
    }

    fun tasks(day: Long) = (scheduled[day].orEmpty().filterNot { it.hidden } +
        templates.mapNotNull { occurrence(it, day) }).sortedBy { it.time ?: 1440 }

    /** Include every standalone task and project repeating tasks through the supplied horizon. */
    fun allTasks(through: Long): List<Todo> = buildList {
        addAll(overrides.filterNot { it.hidden })
        for (rule in templates) {
            for (day in (rule.due ?: continue)..through) occurrence(rule, day)?.let { add(it) }
        }
    }.sortedWith(taskOrder)

    /** Retain every explicit change and project one more upcoming occurrence per series. */
    fun taskList(today: Long): List<Todo> {
        val next = templates.mapNotNull { rule ->
            val start = maxOf(today + 1, rule.due ?: return@mapNotNull null)
            (start..47846L).firstNotNullOfOrNull { occurrence(rule, it) }
        }
        return (allTasks(today) + next).sortedWith(taskOrder)
    }

    fun consumed(day: Long) = drinks[day].orEmpty().sumOf { it.ml }
    fun goal(day: Long) = records.goals.filter { it.day <= day }.maxByOrNull { it.day }?.ml ?: 2500

    fun summary(from: Long, through: Long) = Summary(
        (from..through).flatMap { entries(it) },
        overrides.count { !it.hidden && it.completed != null && it.completed in from..through },
        records.leisure.filter { it.day in from..through }.sumOf { it.minutes },
        (from..through).map { it to consumed(it) },
    )

    // Times here are relative to midnight of 'day'. An overnight slot can start below zero.
    fun slots(day: Long): List<Slot> = buildList {
        for (date in day - 1..day) {
            val offset = if (date == day) 0 else -1440
            for (entry in entries(date)) {
                val start = (entry.step.start ?: continue) + offset
                val end = start + entry.step.duration
                if (end > 0) add(Slot(start, end, entry = entry))
            }
            for (task in tasks(date)) {
                val start = (task.time ?: continue) + offset
                if (start + task.minutes > 0) add(Slot(start, start + task.minutes, todo = task))
            }
        }
    }.sortedBy { it.start }

    /** A buffer can start before midnight. Only include a carry-in once over a multi-day search. */
    fun conflicts(day: Long, start: Int, duration: Int, excluding: String? = null): List<Slot> = buildList {
        if (duration <= 0) return@buildList
        val end = start + duration
        val first = Math.floorDiv(start, 1440)
        val last = Math.floorDiv(end - 1, 1440)
        for (offset in first..last) {
            for (slot in slots(day + offset)) {
                if (slot.id == excluding || slot.skipped || offset != first && slot.start < 0) continue
                if (slot.overlaps(start - offset * 1440, end - offset * 1440)) add(slot)
            }
        }
    }

    fun next(day: Long, now: Int): Pair<Long, Slot>? {
        for (date in day..day + 30) {
            val next = slots(date).firstOrNull { it.open && it.start >= 0 && (date != day || it.start > now) }
            if (next != null) return date to next
        }
        return null
    }

    /** Count only explicitly reserved personal windows, merging overlaps once. */
    fun personalMinutes(day: Long, after: Int = 0): Int {
        var cursor = after
        var total = 0
        for (slot in slots(day)) {
            if (slot.entry?.step?.kind != Kind.Personal || slot.skipped) continue
            val end = minOf(slot.end, 1440)
            total += maxOf(0, end - maxOf(cursor, slot.start))
            cursor = maxOf(cursor, end)
        }
        return total
    }

    fun suggestions(day: Long, after: Int, duration: Int, excluding: String? = null): List<Int> =
        openings(day, after, duration, excluding).map { it.start }
}
