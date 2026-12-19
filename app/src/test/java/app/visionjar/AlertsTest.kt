package app.visionjar

import app.visionjar.model.*
import app.visionjar.reminders.*
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class AlertsTest {
    private val now = ZonedDateTime.parse("2026-01-11T23:55:00+05:30[Asia/Kolkata]")
    private val day = now.toLocalDate().day
    private val millis = now.toInstant().toEpochMilli()
    private val setup = Settings(notifications = true)
    private val data = Records(
        routines = listOf(Routine(name = "Night shift", effective = day + 1,
            steps = listOf(Step(name = "Clock in", start = 5, end = 25, reminder = 10)))),
        todos = listOf(Todo(title = "Submit", due = day + 1, time = 60, reminder = 30)),
    )

    @Test fun midnightCrossingAndDeliveryDeduplication() {
        val planner = Planner(data)
        val queue = planner.alerts(setup, now, emptyList())
        assertEquals("Clock in", queue.due.single().title)
        assertEquals(millis + 35 * 60_000L, queue.next)
        val sent = Delivery(queue.due.single().key, millis)
        assertTrue(planner.alerts(setup, now, listOf(sent)).due.isEmpty())
        val snooze = sent.copy(snoozedUntil = millis + 600_000)
        assertEquals(snooze.snoozedUntil, planner.alerts(setup, now, listOf(snooze)).next)
        assertEquals(1, planner.alerts(setup, now.plusMinutes(10), listOf(snooze)).due.size)
    }

    @Test fun completedSkippedAndDisabledDoNotNotify() {
        val skipped = Planner(data).entries(day + 1).single().copy(status = Status.Skipped)
        val plan = Planner(data.copy(entries = listOf(skipped), todos = data.todos.map { it.copy(completed = day) }))
        assertTrue(plan.alerts(setup, now, emptyList()).due.isEmpty())
        assertTrue(plan.alerts(setup, now.plusMinutes(35), emptyList()).due.isEmpty())
        assertTrue(Planner(data).alerts(Settings(), now, emptyList()).live.isEmpty())
    }

    @Test fun waterStopsAtGoalAndResumesTomorrow() {
        val morning = now.withHour(9).withMinute(0)
        val options = setup.copy(waterHours = 3)
        assertEquals(Channel.Water, Planner(Records()).alerts(options, morning, emptyList()).due.single().channel)
        val plan = Planner(Records(drinks = listOf(Drink(day = day, ml = 2500, minute = 500))))
        val queue = plan.alerts(options, morning, emptyList())
        assertTrue(queue.due.isEmpty())
        assertEquals(morning.plusDays(1).toInstant().toEpochMilli(), queue.next)
    }
}
