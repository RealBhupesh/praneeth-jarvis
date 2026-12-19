package app.visionjar.reminders

import app.visionjar.model.*
import java.time.ZonedDateTime

enum class Channel(val label: String) {
    Schedule("Activities and appointments"), Tasks("Tasks and deadlines"), Water("Water breaks"),
}

data class Alert(
    val channel: Channel,
    val target: String,
    val day: Long,
    val whenMillis: Long,
    val title: String,
    val detail: String,
    val key: String,
)

data class Queue(val live: List<Alert>, val due: List<Alert>, val next: Long?)

/** Rebuild this small window after edits, reboots and zone changes. Keys use local occurrence
 * identity, not the current offset, so falling back across a DST boundary won't ring twice. */
fun Planner.alerts(settings: Settings, now: ZonedDateTime, deliveries: List<Delivery>): Queue {
    if (!settings.notifications) return Queue(emptyList(), emptyList(), null)
    val day = now.toLocalDate().day
    val millis = now.toInstant().toEpochMilli()
    val sent = deliveries.associateBy { it.id }
    val future = mutableListOf<Long>()
    val due = mutableListOf<Alert>()
    val live = mutableListOf<Alert>()

    fun offer(channel: Channel, id: String, date: Long, at: Int, lead: Int, title: String, body: String) {
        val key = "${channel.name}:$id:$date:$at:$lead"
        val delivery = sent[key]
        val time = delivery?.snoozedUntil ?: (date.instantAt(at, now.zone) - lead * 60_000L)
        val item = Alert(channel, id, date, time, title, body, key)
        if (millis - time > 60 * 60_000L) return
        live.add(item)
        if (delivery != null && delivery.snoozedUntil == null) return
        if (time > millis) future.add(time) else due.add(item)
    }

    for (date in day - 1..day + 2) {
        if (settings.activities) for (entry in entries(date)) {
            if (!entry.open) continue
            val start = entry.step.start ?: continue
            val lead = entry.step.reminder ?: continue
            offer(Channel.Schedule, entry.id, date, start, lead, entry.step.name,
                "${entry.routineName ?: entry.step.category} · ${date.label()} at ${clock(start)}")
        }
        if (settings.tasks) for (task in tasks(date)) {
            if (task.completed != null) continue
            val lead = task.reminder ?: if (settings.highPriority && task.priority == Priority.High) 0 else continue
            val at = task.time ?: 540
            offer(Channel.Tasks, task.id, date, at, lead, task.title,
                "${task.priority.name} priority · Due ${date.label()}${task.time?.let { " at ${clock(it)}" }.orEmpty()}")
        }
        if (settings.waterHours > 0 && date >= day && consumed(date) < goal(date)) {
            for (hour in 9..20 step settings.waterHours) {
                offer(Channel.Water, "water", date, hour * 60, 0, "Water break",
                    "${consumed(date)} of ${goal(date)} ml · Take a moment to hydrate.")
            }
        }
    }
    return Queue(live, due, future.minOrNull())
}
