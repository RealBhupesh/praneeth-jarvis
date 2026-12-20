package app.visionjar.data

import app.visionjar.model.*
import java.time.ZonedDateTime

/**
 * Resolve the source and re-check the destination in the same transaction that writes
 * the override. An edit or midnight rollover between preview and confirmation is safe.
 */
private fun Planner.checkOpening(slot: Opening, id: String, now: ZonedDateTime, buffer: Int = 0) {
    require(slot.day in 0..47846 && slot.start in 0..1439 && slot.minutes in 1..1439 && buffer in 0..60)
    val today = now.toLocalDate().day
    check(slot.day > today || slot.day == today && slot.start > now.toLocalTime().minuteOfDay)
    check(slot.validIn(now.zone))
    check(conflicts(slot.day, slot.start - buffer, slot.minutes + buffer * 2, id).isEmpty())
}

typealias UndoMove = suspend VisionDao.() -> Unit

suspend fun VisionDao.moveEntry(original: Entry, to: Opening, now: ZonedDateTime, buffer: Int = 0): UndoMove {
    val records = snapshot()
    val plan = Planner(records)
    check(original in plan.entries(original.day) && original.open)
    plan.checkOpening(to, original.id, now, buffer)
    val previous = records.entries.find { it.id == original.id }
    val moved = original.movedTo(to)
    put(moved)
    return {
        check(moved in entries())
        if (previous == null) remove(moved) else put(previous)
    }
}

suspend fun VisionDao.moveTask(original: Todo, to: Opening, now: ZonedDateTime, buffer: Int = 0): UndoMove {
    require(to.minutes in 5..720)
    val records = snapshot()
    val plan = Planner(records)
    val sources = original.due?.let { plan.tasks(it) } ?: records.todos
    check(original in sources && original.completed == null && original.repeat == Repeat.None)
    plan.checkOpening(to, original.id, now, buffer)
    val previous = records.todos.find { it.id == original.id }
    val moved = original.movedTo(to)
    put(moved)
    return {
        check(moved in todos())
        if (previous == null) remove(moved) else put(previous)
    }
}

/** Called inside Store.edit. A stale task or conflict rolls back the whole batch, including on undo. */
suspend fun VisionDao.moveTogether(moves: List<TaskMove>, now: ZonedDateTime, buffer: Int): UndoMove {
    require(moves.size in 1..PLAN_LIMIT && moves.map { it.task.id }.distinct().size == moves.size)
    require(moves.all { it.slot.day == moves.first().slot.day && it.task.minutes == it.slot.minutes })
    val candidates = moves.map { it.task }.readyToPlan(now.toLocalDate().day, now.toLocalTime().minuteOfDay, moves.first().slot.day)
    check(candidates.size == moves.size)
    val restore = moves.map { moveTask(it.task, it.slot, now, buffer) }
    return { restore.asReversed().forEach { undo -> undo() } }
}

/** A confirmed assistant request moves deadlines together, without assigning new calendar slots. */
suspend fun VisionDao.deferToTomorrow(tasks: List<Todo>, to: Long, today: Long): UndoMove {
    require(to == today + 1 && tasks.isNotEmpty() && tasks.distinctBy { it.id }.size == tasks.size)
    val records = snapshot()
    val originals = records.todos.associateBy { it.id }
    val pending = Planner(records).allTasks(today).associateBy { it.id }
    val deferred = tasks.map { task ->
        check(pending[task.id] == task && task.completed == null && (task.due ?: today) <= today)
        task.copy(due = to, time = null, reminder = null)
    }
    deferred.forEach { put(it) }
    return {
        val latest = todos().associateBy { it.id }
        check(deferred.all { latest[it.id] == it })
        for (task in deferred) {
            val previous = originals[task.id]
            if (previous != null) put(previous)
            else {
                // Removing a generated override is safe only while its underlying rule still matches.
                val series = requireNotNull(task.series)
                check(latest[series] == originals[series])
                remove(task)
            }
        }
    }
}

/** Read the latest occurrence before a quick checklist or completion action, including queued taps. */
suspend fun VisionDao.currentTask(task: Todo): Todo {
    val records = snapshot()
    val candidates = task.due?.let { Planner(records).tasks(it) } ?: records.todos
    return candidates.single { !it.hidden && it.id == task.id && it.due == task.due && it.repeat == Repeat.None }
}
