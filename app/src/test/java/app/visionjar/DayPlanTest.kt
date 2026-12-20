package app.visionjar

import app.visionjar.model.*
import org.junit.Assert.*
import org.junit.Test

class DayPlanTest {
    private val day = 20_100L
    private fun task(length: Int, priority: Priority = Priority.Normal) =
        Todo(title = "$length min", minutes = length, due = day, priority = priority)
    private fun busy(from: Int, to: Int, kind: Kind = Kind.Mandatory) =
        Entry(day = day, step = Step(name = "Busy", start = from, end = to, kind = kind))

    @Test fun fitsDifferentLengthsWithoutDisplacingPersonalTime() {
        val short = task(30)
        val long = task(90, Priority.High)
        val planner = Planner(Records(entries = listOf(busy(400, 600, Kind.Personal), busy(710, 1300))))
        val moves = planner.planDay(day, 360, listOf(long, short), PartOfDay.Morning)
        assertEquals(listOf(short, long), moves.map { it.task })
        assertEquals(listOf(360, 610), moves.map { it.slot.start })
        assertTrue(moves.all { planner.conflicts(day, it.slot.start - 10, it.slot.minutes + 20).isEmpty() })
    }

    @Test fun prefersUrgentWorkAndDoesNotSpillToTomorrow() {
        val high = task(40, Priority.High)
        val low = task(25, Priority.Low)
        val planner = Planner(Records())
        val selection = listOf(low, high)
        assertEquals(high, planner.planDay(day, 1330, selection).single().task)
        assertTrue(planner.planDay(day, 1370, selection).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { planner.planDay(day, 0, listOf(high, high)) }
    }

    @Test fun bufferSeparatesEachPairButCanBeTurnedOff() {
        val list = List(3) { task(30) }
        val planner = Planner(Records())
        val breakTimes = planner.planDay(day, 630, list, PartOfDay.Morning)
        assertEquals(listOf(630, 670), breakTimes.map { it.slot.start })
        val contiguous = planner.planDay(day, 630, list, PartOfDay.Morning, 0)
        assertEquals(listOf(630, 660, 690), contiguous.map { it.slot.start })
    }

    @Test fun onlyUnscheduledOrMissedItemsAreOffered() {
        val active = task(60).copy(time = 530)
        val carryIn = task(720).copy(time = 1380, due = day - 1)
        val late = task(45).copy(time = 510)
        val flexible = task(30, Priority.High).copy(due = null)
        val reminders = listOf(active, carryIn, late, flexible, task(30).copy(due = day + 1),
            task(30).copy(completed = day), task(30).copy(time = 680), task(30).copy(hidden = true))
        assertEquals(listOf(flexible, late), reminders.readyToPlan(day, 555))
        assertFalse(carryIn.overdue(day, 659))
        assertTrue(carryIn.overdue(day, 660))
    }
}
