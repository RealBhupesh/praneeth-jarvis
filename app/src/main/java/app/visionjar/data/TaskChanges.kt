package app.visionjar.data

import app.visionjar.model.*

private fun List<Todo>.current(task: Todo): Todo {
    val candidates = task.due?.let { Planner(Records(todos = this)).tasks(it) } ?: this
    return candidates.single { !it.hidden && it.id == task.id && it.due == task.due && it.repeat == Repeat.None }
}

/** Read the latest occurrence before a quick checklist or completion action, including queued taps. */
suspend fun VisionDao.currentTask(task: Todo): Todo = todos().current(task)

/** Call in Store.edit so a stale editor cannot partly delete a series. */
suspend fun VisionDao.deleteTask(task: Todo, wholeSeries: Todo? = null) {
    val rows = todos()
    check(rows.current(task) == task)
    val rule = rows.find { it.id == task.series && it.repeat != Repeat.None }
    when {
        wholeSeries != null -> {
            check(rule == wholeSeries)
            removeUnfinishedOccurrences(wholeSeries.id)
            detachCompletedOccurrences(wholeSeries.id)
            remove(wholeSeries)
        }
        // Keep the original ID occupied so the rule cannot regenerate a deleted day.
        rule != null -> put(task.copy(hidden = true, completed = null))
        else -> remove(task)
    }
}
