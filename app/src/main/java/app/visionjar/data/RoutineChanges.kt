package app.visionjar.data

import app.visionjar.model.Routine

/** Apply a new version without disturbing history. Replacing future edits needs explicit consent. */
suspend fun VisionDao.saveFrom(routine: Routine, from: Long, replaceLater: Boolean = false) {
    val later = routines().any { it.id == routine.id && it.effective > from }
    check(!later || replaceLater)
    if (later) removeChangesAfter(routine.id, from)
    put(routine.copy(effective = from, anchor = minOf(routine.anchor, from)))
}

/** A pause affects today's version immediately and keeps future edits paused until resume. */
suspend fun VisionDao.setPaused(latest: Routine, today: Long, paused: Boolean) {
    val versions = routines().filter { it.id == latest.id }.sortedBy { it.effective }
    check(versions.lastOrNull() == latest && !latest.deleted)
    versions.lastOrNull { it.effective <= today && !it.deleted }?.let {
        put(it.copy(effective = today, paused = paused))
    }
    for (version in versions.filter { it.effective > today }) put(version.copy(paused = paused))
}

suspend fun VisionDao.stopRoutine(latest: Routine, today: Long) {
    check(routines().filter { it.id == latest.id }.maxByOrNull { it.effective } == latest)
    removeChangesAfter(latest.id, today)
    put(latest.copy(effective = today, deleted = true))
}
