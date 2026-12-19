package app.visionjar.model

import java.time.format.DateTimeFormatter
import java.util.Locale

fun clock(minutes: Int): String {
    val time = Math.floorMod(minutes, 1440)
    val h = time / 60
    return "${(h + 11) % 12 + 1}:${(time % 60).toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"
}

fun duration(minutes: Int): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

fun Long.label(pattern: String = "EEE, MMM d"): String = date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
fun Score.label() = percent?.let { "$it%" } ?: "—"
val Long.monday: Long get() = this - date.dayOfWeek.value + 1
