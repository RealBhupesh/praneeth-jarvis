package app.visionjar

import app.visionjar.model.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PlannerTest {
    private val monday = LocalDate.parse("2026-01-05").day
    private val gym = Step(name = "Gym", start = 480, end = 540)
    private val free = Step(name = "My time", kind = Kind.Personal, start = 540, end = 660)
    private val office = Routine(effective = monday, name = "Office", steps = listOf(gym, free), days = 31)
    private val data = Records(routines = listOf(office))

    @Test fun customWeeksAndWeekdays() {
        val alternate = office.copy(interval = 2)
        assertFalse(alternate.runs(monday - 1))
        assertTrue(alternate.runs(monday + 4))
        assertFalse(alternate.runs(monday + 5))
        assertFalse(alternate.runs(monday + 7))
        assertTrue(alternate.runs(monday + 14))
        assertTrue(office.copy(days = 127).runs(monday + 6))
    }

    @Test fun historySurvivesEditingPausingAndDeletion() {
        val complete = Planner(data).entries(monday).first().copy(status = Status.Completed)
        val plan = Planner(data.copy(
            entries = listOf(complete),
            routines = listOf(
                office, office.copy(effective = monday + 1, steps = listOf(gym.copy(name = "Walk"))),
                office.copy(effective = monday + 2, paused = true),
                office.copy(effective = monday + 3, deleted = true),
            ),
        ))
        assertEquals("Gym", plan.entries(monday).first().step.name)
        assertEquals(Score(1, 1), plan.entries(monday).score())
        assertEquals("Walk", plan.entries(monday + 1).single().step.name)
        assertTrue(plan.entries(monday + 2).isEmpty())
        assertTrue(plan.routines(monday + 3).isEmpty())
        assertEquals(50, plan.summary(monday, monday + 10).score.percent)
    }

    @Test fun holidaysAndExtraDatesOverrideOnlyOneDay() {
        val plan = Planner(data.copy(exceptions = listOf(ExceptionDay(monday), ExceptionDay(monday + 5, office.id, true))))
        assertTrue(plan.entries(monday).isEmpty())
        assertEquals(2, plan.entries(monday + 1).size)
        assertEquals(2, plan.entries(monday + 5).size)
    }

    @Test fun optionalActivitiesCannotLowerOrInflateProgress() {
        val steps = List(10) { Entry(day = monday, step = gym, status = when (it) {
            8 -> Status.Skipped
            9 -> Status.Postponed
            else -> Status.Completed
        }) }
        val extra = listOf(Entry(day = monday, step = free), Entry(day = monday, step = free, status = Status.Completed))
        assertNull(extra.score().percent)
        assertEquals(80, (steps + extra).score().percent)
        val summary = Planner(Records(entries = steps + extra)).summary(monday, monday)
        assertEquals("Gym" to 1, summary.frequent(Status.Skipped).single())
        assertEquals("Gym" to 1, summary.frequent(Status.Postponed).single())
    }

    @Test fun movingAnOccurrenceDoesNotDuplicateItOrAlterTheTemplate() {
        val moved = Planner(data).entries(monday).first().copy(day = monday + 1, status = Status.Postponed)
        val plan = Planner(data.copy(entries = listOf(moved)))
        assertEquals(1, plan.entries(monday).size)
        assertEquals(3, plan.entries(monday + 1).size)
        assertEquals(2, plan.entries(monday + 2).size)
    }

    @Test fun overnightSlotsBlockSchedulingAndPersonalWindowsMerge() {
        val sleep = Step(name = "Sleep", start = 1320, end = 420)
        val plan = Planner(data.copy(entries = listOf(
            Entry(day = monday - 1, step = sleep), Entry(day = monday, step = free.copy(start = 600, end = 720)),
        )))
        assertEquals("Sleep", plan.conflicts(monday, 385, 30).single().name)
        assertEquals("Gym", plan.conflicts(monday - 1, 1400, 540).last().name)
        assertEquals(180, plan.personalMinutes(monday))
        assertEquals(60, plan.personalMinutes(monday, 660))
        assertEquals(listOf(420, 720, 780), plan.suggestions(monday, 300, 60))
        assertTrue(plan.suggestions(monday, 1370, 60).isEmpty())
    }

    @Test fun waterResetsAtCivilMidnightAndOldTargetsStayIntact() {
        val plan = Planner(Records(drinks = listOf(Drink(day = monday, ml = 250, minute = 1439)),
            goals = listOf(Goal(monday + 1, 1800))))
        assertEquals(0, plan.consumed(monday + 1))
        assertEquals(250, plan.consumed(monday))
        assertEquals(2500, plan.goal(monday))
        assertEquals(1800, plan.goal(monday + 1))
        val ny = ZoneId.of("America/New_York")
        val spring = LocalDate.parse("2026-03-08").day
        assertEquals(23L * 3600000, (spring + 1).instantAt(0, ny) - spring.instantAt(0, ny))
    }

    @Test fun upcomingShowsMovedAndRegularOccurrencesWithoutCountingDeletedHistory() {
        val rule = Todo(title = "Read", due = monday, time = 540, repeat = Repeat.Daily)
        val original = Planner(Records(todos = listOf(rule))).tasks(monday).single()
        val moved = original.movedTo(Opening(monday + 2, 840, 30)).movedTo(Opening(monday + 1, 840, 30))
        val deleted = original.copy(id = "old", hidden = true, completed = monday)
        val planner = Planner(Records(todos = listOf(rule, moved, deleted)))
        val upcoming = planner.taskList(monday)
        assertEquals(listOf(540, 840), upcoming.map { it.time })
        assertEquals(listOf(monday + 1, monday + 1), upcoming.map { it.due })
        assertNull(upcoming.first().movedFromDay())
        assertEquals(monday, upcoming.last().movedFromDay())
        assertNull(moved.copy(id = "other:$monday").movedFromDay())
        assertNull(moved.copy(id = "${rule.id}:bad").movedFromDay())
        assertEquals(0, planner.summary(monday, monday).tasksDone)
    }

    @Test fun monthlyTasksClampToMonthEndThenRecoverAndResetCheckboxes() {
        val january = LocalDate.parse("2024-01-31").day
        val bill = Todo(title = "Pay", due = january, repeat = Repeat.Monthly, checks = listOf(Check("Sign")))
        val done = Planner(Records(todos = listOf(bill))).tasks(january).single()
            .copy(completed = january, checks = listOf(Check("Sign", true)))
        val plan = Planner(Records(todos = listOf(bill, done)))
        assertTrue(plan.tasks(january).single().checks.first().done)
        assertFalse(plan.tasks(january + 29).single().checks.first().done)
        assertEquals(3, plan.allTasks(january + 60).size)
        assertTrue(plan.tasks(january + 59).isEmpty())
        assertEquals(1, plan.summary(january, january + 60).tasksDone)
    }

    @Test fun holidayWinsOverPerDayInclusionsWithoutErasingThem() {
        val saturday = monday + 5
        val on = ExceptionDay(saturday, office.id, true)
        val holiday = ExceptionDay(saturday)
        assertTrue(Planner(data.copy(exceptions = listOf(on, holiday))).entries(saturday).isEmpty())
        assertEquals(2, Planner(data.copy(exceptions = listOf(on))).entries(saturday).size)
    }

    @Test fun nextTaskDoesNotDependOnAnArbitraryProjectionHorizon() {
        val rule = Todo(title = "Renew", due = monday + 365, repeat = Repeat.Monthly)
        val plan = Planner(Records(todos = listOf(rule)))
        val first = plan.taskList(monday).single()
        assertEquals(monday + 365, first.due)
        val next = Planner(Records(todos = listOf(rule, first.copy(hidden = true)))).taskList(monday).single()
        assertEquals((monday + 365).date.plusMonths(1).day, next.due)
        val daily = rule.copy(due = monday - 2, repeat = Repeat.Daily)
        assertEquals(listOf(monday - 2, monday - 1, monday, monday + 1),
            Planner(Records(todos = listOf(daily))).taskList(monday).map { it.due })
    }
}
