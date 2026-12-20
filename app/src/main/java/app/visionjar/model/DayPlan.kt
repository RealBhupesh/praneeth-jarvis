package app.visionjar.model

import java.time.ZoneId

const val PLAN_LIMIT = 3
data class TaskMove(val task: Todo, val slot: Opening)

/** Untimed work due on the selected date is eligible alongside today's backlog. */
fun List<Todo>.readyToPlan(today: Long, now: Int, day: Long = today): List<Todo> = filter {
    it.completed == null && !it.hidden && it.repeat == Repeat.None &&
        ((it.time == null && ((it.due ?: today) <= today || it.due == day)) || it.overdue(today, now))
}.sortedWith(compareByDescending<Todo> { it.priority }.thenBy { it.due ?: Long.MAX_VALUE }.thenBy { it.title })

/** Project the actual occurrence on a later date, including repeats beyond the task list's preview. */
fun Planner.planningCandidates(today: Long, now: Int, day: Long, known: List<Todo> = taskList(today)): List<Todo> {
    val candidates = if (day > today) (known + tasks(day)).distinctBy { it.id } else known
    return candidates.readyToPlan(today, now, day)
}

/**
 * Try every ordering of the selected tasks. A short item can use an early gap while a longer
 * one takes a later window. Prefer more high-priority tasks, then normal ones, then low ones.
 * Only the requested date is considered. Unplaced items stay untouched.
 */
fun Planner.planDay(
    day: Long, after: Int, selected: List<Todo>, period: PartOfDay = PartOfDay.Any,
    buffer: Int = 10, zone: ZoneId = ZoneId.systemDefault(),
): List<TaskMove> {
    require(selected.size <= PLAN_LIMIT && selected.distinctBy { it.id }.size == selected.size)
    require(buffer in 0..60 && selected.all { it.minutes in 5..720 && it.completed == null && it.repeat == Repeat.None })
    val windows = freeWindows(day, after, period, buffer)
    val rank = compareBy<List<TaskMove>>(
        { moves -> moves.count { it.task.priority == Priority.High } },
        { moves -> moves.count { it.task.priority == Priority.Normal } },
        { it.size },
    )
    var best = emptyList<TaskMove>()
    fun fit(placed: List<TaskMove>, remaining: List<Todo>, earliest: Int) {
        if (rank.compare(placed, best) > 0) best = placed
        for (task in remaining) {
            val slot = windows.firstNotNullOfOrNull { window ->
                val from = maxOf(earliest, window.first)
                val last = window.last + 1 - task.minutes
                if (from > last) return@firstNotNullOfOrNull null
                (from..last).firstNotNullOfOrNull { minute ->
                    Opening(day, minute, task.minutes).takeIf { it.validIn(zone) }
                }
            } ?: continue
            fit(placed + TaskMove(task, slot), remaining - task, slot.end + buffer)
        }
    }
    fit(emptyList(), selected.sortedByDescending { it.priority }, after)
    return best
}
