package app.visionjar.model

import java.time.ZoneId
import kotlin.math.abs

enum class PartOfDay(val from: Int, val until: Int) {
    Any(360, 1380), Morning(360, 720), Afternoon(720, 1020), Evening(1020, 1380)
}

data class Opening(val day: Long, val start: Int, val minutes: Int) {
    val end get() = start + minutes
    val label get() = "${clock(start)} – ${clock(end)}" + if (end >= 1440) " (+1 day)" else ""

    fun validIn(zone: ZoneId): Boolean {
        val local = day.date.atStartOfDay().plusMinutes(start.toLong())
        // Skip missing wall-clock times at a spring DST jump.
        return zone.rules.getValidOffsets(local).isNotEmpty() &&
            zone.rules.getValidOffsets(local.plusMinutes(minutes.toLong())).isNotEmpty()
    }
}

/** Postpone to a later slot, but let an explicit request move an item earlier on the same day. */
fun searchStart(day: Long, after: Int, originalDay: Long?, original: Int?, preferred: Int?): Int =
    if (day == originalDay && original != null && preferred == null) maxOf(after, original + 1) else after

/** Use explicit routine anchors when present. Appointments with similar names have no effect. */
data class PlanningHours(val from: Int = PartOfDay.Any.from, val until: Int = PartOfDay.Any.until)

fun List<Slot>.planningHours(): PlanningHours {
    val anchors = filter { it.start >= 0 && !it.skipped && it.entry?.step?.kind == Kind.Mandatory }
    val wake = anchors.firstOrNull { it.name.trim().lowercase() in setOf("wake up", "wakeup", "wake-up") }
    val bed = anchors.firstOrNull { it.name.trim().lowercase() in setOf("sleep", "bedtime", "go to bed") &&
        it.start > (wake?.end ?: 720) }
    return PlanningHours(
        maxOf(PartOfDay.Any.from, wake?.end ?: 0),
        minOf(PartOfDay.Any.until, bed?.start ?: 1440),
    )
}

/** Half-open gaps between merged busy intervals, measured in local wall-clock minutes. */
internal fun Planner.freeWindows(
    day: Long, after: Int, period: PartOfDay, buffer: Int, excluding: String? = null,
): List<IntRange> = buildList {
    val busy = slots(day).filterNot { it.id == excluding || it.skipped }
    val hours = busy.planningHours()
    var cursor = maxOf(period.from, after, hours.from)
    val endOfSearch = minOf(hours.until, period.until)
    for (slot in busy) {
        if (slot.end + buffer <= cursor) continue
        val end = minOf(endOfSearch, slot.start - buffer)
        if (end > cursor) add(cursor until end)
        cursor = maxOf(cursor, slot.end + buffer)
        if (cursor >= endOfSearch) return@buildList
    }
    if (cursor < endOfSearch) add(cursor until endOfSearch)
}

/**
 * Find starts in gaps between busy intervals. Use the same occupied time for events, tasks,
 * overnight carry-in and protected MY TIME. A skipped item frees its slot. The moving
 * occurrence is excluded by its instance ID, never by routine or recurring task series.
 */
fun Planner.openings(
    day: Long, after: Int, minutes: Int, excluding: String? = null,
    period: PartOfDay = PartOfDay.Any, buffer: Int = 0, prefer: Int? = null, limit: Int = 3,
    zone: ZoneId = ZoneId.systemDefault(), omit: Opening? = null,
): List<Opening> {
    if (minutes <= 0 || limit <= 0 || after + minutes > period.until) return emptyList()
    val options = mutableListOf<Int>()
    for (window in freeWindows(day, after, period, buffer, excluding)) {
        val cursor = window.first
        val last = window.last + 1 - minutes
        if (cursor > last) continue
        // Round a live search unless the exact start is needed to fit the requested length.
        val rounded = (cursor + 14) / 15 * 15
        if (cursor != after || rounded > last) options.add(cursor)
        if (prefer != null && prefer in cursor..last) options.add(prefer)
        for (start in rounded..last step 15) options.add(start)
        options.add(last)
    }

    val result = mutableListOf<Opening>()
    val ranked = options.distinct().sortedWith(compareBy<Int> { abs(it - (prefer ?: 0)) }.thenBy { it < (prefer ?: 0) })
    for (start in ranked) {
        if (omit?.day == day && omit.start == start) continue
        if (result.any { abs(it.start - start) < maxOf(60, minutes) }) continue
        val opening = Opening(day, start, minutes)
        if (!opening.validIn(zone)) continue
        result += opening
        if (result.size == limit) break
    }
    return result
}

/** Look on later days only when the requested date has no fit. Never auto-book a fallback. */
fun Planner.nextOpenings(
    day: Long, after: Int, minutes: Int, excluding: String? = null,
    period: PartOfDay = PartOfDay.Any, buffer: Int = 0, prefer: Int? = null,
    zone: ZoneId = ZoneId.systemDefault(), omit: Opening? = null,
): List<Opening> {
    for (date in day..minOf(day + 7, 47846L)) {
        val available = openings(date, if (day == date) after else 0, minutes, excluding, period, buffer, prefer, zone = zone, omit = omit)
        if (available.isNotEmpty()) return available
    }
    return emptyList()
}

fun Entry.movedTo(opening: Opening) = copy(
    day = opening.day,
    step = step.copy(start = opening.start, end = opening.end % 1440),
    status = if (open && step.kind != Kind.Personal && (opening.day > day ||
        opening.day == day && step.start != null && opening.start > step.start)) Status.Postponed else status,
)

fun Todo.movedTo(opening: Opening) = copy(due = opening.day, time = opening.start, minutes = opening.minutes)

/** Shift from the original start, or from now if that start has already passed. */
fun shiftStart(day: Long, start: Int, today: Long, now: Int, delta: Int, minutes: Int): Opening {
    val baseDay = maxOf(day, today)
    val base = when {
        day < today -> now
        day == today -> maxOf(now, start)
        else -> start
    }
    val minute = base + delta
    return Opening(baseDay + minute / 1440, minute % 1440, minutes)
}
