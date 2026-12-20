package app.visionjar.data

import app.visionjar.model.*
import java.time.ZonedDateTime

/**
 * Resolve the source and re-check the destination in the same transaction that writes
 * the override. An edit or midnight rollover between preview and confirmation is safe.
 */
private fun Planner.checkOpening(slot: Opening, id: String, now: ZonedDateTime) {
    val today = now.toLocalDate().day
    check(slot.day > today || slot.day == today && slot.start > now.toLocalTime().minuteOfDay)
    check(slot.validIn(now.zone))
    check(conflicts(slot.day, slot.start, slot.minutes, id).isEmpty())
}

typealias UndoMove = suspend VisionDao.() -> Unit

suspend fun VisionDao.moveEntry(original: Entry, to: Opening, now: ZonedDateTime): UndoMove {
    val records = snapshot()
    val plan = Planner(records)
    check(original in plan.entries(original.day) && original.open)
    plan.checkOpening(to, original.id, now)
    val previous = records.entries.find { it.id == original.id }
    val moved = original.movedTo(to)
    put(moved)
    return {
        check(moved in entries())
        if (previous == null) remove(moved) else put(previous)
    }
}

suspend fun VisionDao.moveTask(original: Todo, to: Opening, now: ZonedDateTime): UndoMove {
    val records = snapshot()
    val plan = Planner(records)
    val sources = original.due?.let { plan.tasks(it) } ?: records.todos
    check(original in sources && original.completed == null && original.repeat == Repeat.None)
    plan.checkOpening(to, original.id, now)
    val previous = records.todos.find { it.id == original.id }
    val moved = original.movedTo(to)
    put(moved)
    return {
        check(moved in todos())
        if (previous == null) remove(moved) else put(previous)
    }
}
