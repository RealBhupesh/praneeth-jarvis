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

/** Half-open gaps between merged busy intervals, measured in local wall-clock minutes. */
internal fun Planner.freeWindows(
    day: Long, after: Int, period: PartOfDay, buffer: Int, excluding: String? = null,
): List<IntRange> = buildList {
    var cursor = maxOf(period.from, after)
    for (slot in slots(day)) {
        if (slot.id == excluding || slot.skipped || slot.end + buffer <= cursor) continue
        val end = minOf(period.until, slot.start - buffer)
        if (end > cursor) add(cursor until end)
        cursor = maxOf(cursor, slot.end + buffer)
        if (cursor >= period.until) return@buildList
    }
    if (cursor < period.until) add(cursor until period.until)
}

/**
 * Find starts in gaps between busy intervals. Use the same occupied time for events, tasks,
 * overnight carry-in and protected MY TIME. A skipped item frees its slot. The moving
 * occurrence is excluded by its instance ID, never by routine or recurring task series.
 */
fun Planner.openings(
    day: Long, after: Int, minutes: Int, excluding: String? = null,
    period: PartOfDay = PartOfDay.Any, buffer: Int = 0, prefer: Int? = null, limit: Int = 3,
    zone: ZoneId = ZoneId.systemDefault(),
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
    zone: ZoneId = ZoneId.systemDefault(),
): List<Opening> {
    for (date in day..minOf(day + 7, 47846L)) {
        val available = openings(date, if (day == date) after else 0, minutes, excluding, period, buffer, prefer, zone = zone)
        if (available.isNotEmpty()) return available
    }
    return emptyList()
}

fun Entry.movedTo(opening: Opening) = copy(
    day = opening.day,
    step = step.copy(start = opening.start, end = opening.end % 1440),
    status = if (open && step.kind != Kind.Personal) Status.Postponed else status,
)

fun Todo.movedTo(opening: Opening) = copy(due = opening.day, time = opening.start, minutes = opening.minutes)
