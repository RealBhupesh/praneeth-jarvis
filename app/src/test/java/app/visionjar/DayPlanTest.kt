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

    @Test fun partialPreviewOnlyStartsEarlierWhenItImprovesThePlan() {
        val planner = Planner(Records())
        val quick = task(15)
        val blocked = task(60, Priority.High)
        val partial = planner.previewDay(day, 1331, listOf(blocked, quick))
        assertEquals(quick, partial.single().task)
        assertEquals(1335, partial.single().slot.start)

        val urgent = task(49, Priority.High)
        val tight = planner.previewDay(day, 1331, listOf(urgent, quick))
        assertEquals(urgent, tight.single().task)
        assertEquals(1331, tight.single().slot.start)
        val pair = planner.previewDay(day, 1331, listOf(quick, task(24)))
        assertEquals(listOf(1331, 1356), pair.map { it.slot.start })
        assertEquals(1380, pair.last().slot.end)
    }

    @Test fun fillGapsWithShorterWorkWithoutDroppingUrgentTasksThatFit() {
        val high = task(30, Priority.High)
        val tooLong = listOf(task(180), task(120), task(180))
        val quick = task(15, Priority.Low)
        val short = task(10, Priority.Low)
        val tasks = listOf(high) + tooLong + listOf(quick, short)
        val planner = Planner(Records(entries = listOf(busy(450, 720, Kind.Personal))))
        val suggested = planner.suggestTasks(day, 360, tasks, PartOfDay.Morning)
        assertEquals(listOf(high, quick, short), suggested)
        val plan = planner.planDay(day, 360, suggested, PartOfDay.Morning)
        assertEquals(listOf(360, 400, 425), plan.map { it.slot.start })
        assertTrue(plan.last().slot.end <= 440)
        assertEquals(tasks.take(3), planner.suggestTasks(day, 720, tasks, PartOfDay.Morning))
        assertEquals(tasks.take(3), planner.suggestTasks(day, 1020, tasks, PartOfDay.Evening, buffer = 0))
    }

    @Test fun suggestionCanFillTwoIdenticalGapsButAvoidsStackingMissedRepeats() {
        val planner = Planner(Records())
        val overdue = task(15).copy(series = "read", due = day - 2)
        val next = overdue.copy(id = newId(), due = day - 1)
        val short = listOf(task(15), task(15))
        val tasks = listOf(overdue, next, task(120), task(90)) + short
        assertEquals(listOf(overdue) + short, planner.suggestTasks(day, 1315, tasks))
        assertEquals(listOf(overdue, tasks[2], short[0]), planner.suggestTasks(day, 1340, tasks))
        assertEquals(tasks.filter { it != next }.take(3), planner.suggestTasks(day, 1370, tasks))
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

    @Test fun planningAFutureDayIncludesThatDatesUntimedTasksAndRepeatsOnlyOnce() {
        val future = task(30, Priority.High).copy(due = day + 4)
        val fixed = task(40).copy(due = day + 4, time = 620)
        val otherDay = task(45).copy(due = day + 1)
        val first = task(15).copy(due = day + 1, repeat = Repeat.Daily)
        val pending = task(60).copy(due = null)
        val planner = Planner(Records(todos = listOf(future, fixed, otherDay, first, pending)))
        assertEquals(listOf(pending), planner.planningCandidates(day, 800, day))
        val tomorrow = planner.planningCandidates(day, 800, day + 1)
        assertEquals(3, tomorrow.size)
        assertEquals(1, tomorrow.count { it.series == first.id })
        val later = planner.planningCandidates(day, 800, day + 4)
        assertEquals(3, later.size)
        assertEquals(future, later.first())
        assertEquals(day + 4, later.single { it.series == first.id }.due)
        assertTrue(pending in later && fixed !in later && otherDay !in later)
        val plan = planner.planDay(day + 4, 600, later)
        assertEquals(3, plan.size)
        assertTrue(plan.all { it.slot.start >= 670 })
    }
}
