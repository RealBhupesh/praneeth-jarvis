package app.visionjar.model

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

internal data class CommandDates(val text: String, val day: Long, val source: Long? = null)

private val weekdays = DayOfWeek.entries.joinToString("|") { it.name.lowercase() }
private val months = Month.entries.joinToString("|") { "${it.name.lowercase()}|${it.name.take(3).lowercase()}" }
private const val dayOfMonth = """\d{1,2}(?:st|nd|rd|th)?"""
private val dateMention = Regex(
    """\b(?:(from|to|on|until|for)\s+)?(""" +
        """(?:the )?day after tomorrow|today|tomorrow|yesterday|in \d{1,4} days?|""" +
        """(?:(?:next|this) )?(?:$weekdays)|\d{4}-\d{1,2}-\d{1,2}|""" +
        """(?:(?:$months) $dayOfMonth|$dayOfMonth (?:$months))(?:,? \d{4})?)\b""",
    RegexOption.IGNORE_CASE,
)
private val unclearDate = Regex(
    """\b(?:\d{1,2}[/.-]\d{1,2}(?:[/.-]\d{2,4})?|(?:this|next) (?:week|weekend|month|year)|in \d+ (?:weeks?|months?|days?))\b""",
    RegexOption.IGNORE_CASE,
)

private fun resolveDate(text: String, today: Long): Long? {
    val value = text.lowercase()
    return try {
        when (value) {
            "yesterday" -> today - 1
            "today" -> today
            "tomorrow" -> today + 1
            "day after tomorrow", "the day after tomorrow" -> today + 2
            else -> when {
                value.startsWith("in ") -> today + value.split(" ")[1].toLong()
                '-' in value -> LocalDate.parse(value).day
                value.any { it.isDigit() } -> {
                    val parts = value.replace(",", "").split(" ")
                    val (name, number) = if (parts[0].first().isDigit()) parts[1] to parts[0] else parts[0] to parts[1]
                    val month = Month.entries.first { it.name.lowercase().startsWith(name) }
                    val explicitYear = parts.getOrNull(2)?.toInt()
                    val day = number.takeWhile { it.isDigit() }.toInt()
                    val base = today.date
                    val year = explicitYear ?: if (month < base.month || month == base.month && day < base.dayOfMonth)
                        base.year + 1 else base.year
                    LocalDate.of(year, month, day).day
                }
                else -> {
                    val target = DayOfWeek.valueOf(value.substringAfterLast(' ').uppercase())
                    val match = if (value.startsWith("next ")) TemporalAdjusters.next(target)
                        else TemporalAdjusters.nextOrSame(target)
                    today.date.with(match).day
                }
            }
        }
    } catch (_: DateTimeException) {
        null
    }
}

/** An explicit source disambiguates recurring items. Never guess between two target dates. */
internal fun commandDates(input: String, today: Long): CommandDates? {
    val mentions = dateMention.findAll(input).toList()
    val text = dateMention.replace(input, " ").replace(Regex("""\s+"""), " ").trim(' ', ',')
    if (unclearDate.containsMatchIn(text)) return null
    if (mentions.isEmpty()) return CommandDates(text, today)
    val first = mentions.first().groupValues
    val last = mentions.last().groupValues
    val source = when {
        mentions.size == 1 && !first[1].equals("from", true) -> null
        mentions.size == 2 && first[1].equals("from", true) && last[1].equals("to", true) ->
            resolveDate(first[2], today)?.takeIf { it in 0..47846 } ?: return null
        else -> return null
    }
    val day = resolveDate(last[2], today)?.takeIf { it in today..47846L } ?: return null
    return CommandDates(text, day, source)
}
