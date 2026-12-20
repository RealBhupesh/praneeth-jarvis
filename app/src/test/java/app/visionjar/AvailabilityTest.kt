package app.visionjar

import app.visionjar.data.Backup
import app.visionjar.model.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AvailabilityTest {
    private val today = LocalDate.parse("2026-01-05").day
    private fun block(from: Int, to: Int, date: Long = today, kind: Kind = Kind.Mandatory) =
        Entry(day = date, step = Step(name = "Plan", start = from, end = to, kind = kind))

    @Test fun exactGapsAndBreathingRoom() {
        val planner = Planner(Records(entries = listOf(block(360, 610), block(640, 720))))
        fun morning(buffer: Int) = planner.openings(today, 0, 30, buffer = buffer, period = PartOfDay.Morning)
        assertEquals(610, morning(0).single().start)
        assertTrue(morning(10).isEmpty())
        assertTrue(planner.openings(today, 611, 30, period = PartOfDay.Morning).isEmpty())
    }

    @Test fun excludesOnlyTheInstanceBeingMoved() {
        val task = Todo(title = "Focus", due = today, time = 600, minutes = 90, repeat = Repeat.Daily)
        val planner = Planner(Records(todos = listOf(task)))
        val current = planner.tasks(today).single()
        assertEquals(600, planner.openings(today, 480, 90, current.id, prefer = 600).first().start)
        val tomorrow = planner.openings(today + 1, 480, 90, current.id, prefer = 600)
        assertTrue(tomorrow.all { it.end <= 600 || it.start >= 690 })
        assertEquals(690, tomorrow.first().start)
        val moved = current.copy(reminder = 10).movedTo(tomorrow.first())
        assertEquals(10, moved.reminder)
        val result = Planner(Records(todos = listOf(task, moved)))
        assertTrue(result.tasks(today).isEmpty())
        assertEquals(2, result.tasks(today + 1).size)
    }

    @Test fun protectLeisureCarryOverAndMultipleOverlaps() {
        val busy = listOf(block(1320, 450, today - 1), block(420, 600, kind = Kind.Personal),
            block(490, 520), block(550, 670), block(660, 750).copy(status = Status.Skipped))
        val plan = Planner(Records(entries = busy))
        val picks = plan.openings(today, 365, 45)
        assertEquals(670, picks.first().start)
        assertTrue(picks.all { plan.conflicts(it.day, it.start, it.minutes).isEmpty() })
    }

    @Test fun freeTomorrowWhenTodayIsFull() {
        val plan = Planner(Records(entries = listOf(block(360, 1380), block(360, 600, today + 1))))
        val before = plan.records
        val picks = plan.nextOpenings(today, 540, 45, period = PartOfDay.Morning)
        assertEquals(Opening(today + 1, 600, 45), picks.first())
        assertEquals(before, plan.records)
        assertTrue(plan.nextOpenings(today, 0, 721, period = PartOfDay.Evening).isEmpty())
    }

    @Test fun overnightTaskAndActivityPreserveDurationAndReminders() {
        val task = Todo(title = "Late", due = today, time = 1430, minutes = 120)
        val plan = Planner(Records(todos = listOf(task)))
        assertEquals(110, plan.slots(today + 1).single().end)
        assertEquals("Late", plan.conflicts(today + 1, 100, 10).single().name)
        val activity = block(480, 570).let { it.copy(step = it.step.copy(reminder = 15)) }
        val moved = activity.movedTo(Opening(today + 1, 1410, 90))
        assertEquals(60, moved.step.end)
        assertEquals(90, moved.step.duration)
        assertEquals(15, moved.step.reminder)
        assertEquals(Status.Postponed, moved.status)
    }

    @Test fun oldBackupsDefaultToThirtyMinutes() {
        val text = Backup(Backup.VERSION, Records(todos = listOf(Todo(title = "Old"))), Settings()).encode()
        val old = text.replace(",\"minutes\":30", "")
        assertNotEquals(text, old)
        assertEquals(30, Backup.decode(old).records.todos.single().minutes)
        assertThrows(IllegalArgumentException::class.java) {
            Backup.decode(text.replace("\"minutes\":30", "\"minutes\":-30"))
        }
    }

    @Test fun nonexistentTimeOnClockChangeIsInvalid() {
        val spring = LocalDate.parse("2026-03-08").day
        assertFalse(Opening(spring, 150, 30).validIn(ZoneId.of("America/New_York")))
        assertTrue(Opening(spring, 150, 30).validIn(ZoneId.of("Asia/Kolkata")))
    }

    @Test fun roundsALiveSearchButKeepsExactTimesWhenNecessary() {
        val plan = Planner(Records())
        assertEquals(615, plan.openings(today, 601, 30).first().start)
        assertEquals(601, plan.openings(today, 601, 30, prefer = 601).first().start)
        assertEquals(601, plan.openings(today, 601, 119, period = PartOfDay.Morning).single().start)
        assertEquals(601, searchStart(today, 450, today, 600, null))
        assertEquals(450, searchStart(today, 450, today, 600, 480))
        assertEquals(0, searchStart(today + 1, 0, today, 600, null))
    }

    @Test fun sleepAndWakeTimesProtectRestButNotExplicitManualChoices() {
        val wake = Entry(day = today, step = Step(name = "Wake up", start = 480, end = 495))
        val bed = Entry(day = today, step = Step(name = "Sleep", start = 1260, end = 1290))
        val planner = Planner(Records(entries = listOf(wake, bed)))
        assertEquals(495, planner.openings(today, 0, 30).first().start)
        assertEquals(505, planner.openings(today, 0, 30, buffer = 10).first().start)
        assertTrue(planner.openings(today, 1240, 30).isEmpty())
        assertTrue(planner.conflicts(today, 360, 30).isEmpty())
        assertEquals(360, planner.openings(today, 0, 30, excluding = wake.id).first().start)
        assertEquals(360, Planner(Records(entries = listOf(wake.copy(status = Status.Skipped))))
            .openings(today, 0, 30).first().start)
    }

    @Test fun delayButtonsRespectTheClockAndRollOverMidnight() {
        assertEquals(Opening(today + 1, 15, 45), shiftStart(today, 1430, today, 1435, 20, 45))
        assertEquals(Opening(today, 630, 20), shiftStart(today - 1, 900, today, 600, 30, 20))
        assertEquals(Opening(today + 1, 660, 60), shiftStart(today + 1, 600, today, 690, 60, 60))
        val entry = block(720, 765)
        assertEquals(Status.Pending, entry.movedTo(Opening(today, 600, 45)).status)
        assertEquals(Status.Postponed, entry.movedTo(Opening(today, 750, 45)).status)
    }

    @Test fun aBufferSeesYesterdayAndDoesNotDoubleCountAnOvernightEvent() {
        val carry = block(1420, 30, today - 1)
        val plan = Planner(Records(entries = listOf(block(1410, 1439, today - 1), carry)))
        assertEquals(2, plan.conflicts(today, -10, 55).size)
        assertEquals(1, plan.conflicts(today, 0, 45).size)
        assertEquals(1, plan.conflicts(today, -4, 15, carry.id).size)
        assertTrue(plan.conflicts(today, 30, 30).isEmpty())
    }

    @Test fun originalStartIsNotOfferedAsARescheduleOption() {
        val item = block(600, 660)
        val plan = Planner(Records(entries = listOf(item)))
        val skip = Opening(today, 600, 60)
        val choices = plan.nextOpenings(today, 360, 60, item.id, prefer = 600, omit = skip)
        assertFalse(skip in choices)
        assertEquals(615, choices.first().start)
        assertTrue(choices.any { it.start < 600 })
        assertEquals(600, plan.nextOpenings(today + 1, 360, 60, item.id, prefer = 600, omit = skip).first().start)
    }
}
