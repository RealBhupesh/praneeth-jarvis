package app.visionjar

import app.visionjar.model.*
import org.junit.Assert.*
import org.junit.Test

class AssistantTest {
    private val today = 20000L
    private val records = Records(
        entries = listOf(
            Entry(day = today, step = Step(name = "Breakfast", start = 480, end = 520)),
            Entry(day = today, step = Step(name = "Office", start = 600, end = 1020)),
            Entry(day = today, step = Step(name = "MY TIME", start = 1200, end = 1260, kind = Kind.Personal)),
        ),
        todos = listOf(Todo(title = "Overdue", due = today - 1), Todo(title = "Next", due = today + 2),
            Todo(title = "Done", due = today, completed = today)),
        drinks = listOf(Drink(day = today, ml = 500, minute = 530)),
    )
    private val assistant = Assistant(Planner(records), today, 550)

    @Test fun readsLiveData() {
        assertTrue(assistant.ask("Jarvis, what's my schedule today?").message.contains("Breakfast"))
        assertTrue(assistant.ask("What's my next activity?").message.contains("Office"))
        assertTrue(assistant.ask("How much water have I consumed?").message.contains("500 ml"))
        assertTrue(assistant.ask("Show my weekly routine consistency.").message.contains("0 of 2"))
        assertTrue(assistant.ask("How much free time do I have today?").message.contains("1h"))
    }

    @Test fun changesAreProposalsAndNeverWrites() {
        val gym = assistant.ask("Add gym at 8 PM.")
        val entry = (gym.proposal as Proposal.Appointment).entry
        assertEquals(1200, entry.step.start)
        assertEquals("gym", entry.step.name)
        assertTrue(gym.message.contains("Overlaps"))
        val reminder = assistant.ask("Remind me to cook lunch tomorrow.")
        val todo = (reminder.proposal as Proposal.NewTask).todo
        assertEquals(today + 1, todo.due)
        assertEquals("cook lunch", todo.title)
        val missed = assistant.ask("I couldn't complete my morning routine.")
        assertEquals("Breakfast", (missed.proposal as Proposal.Review).entry.step.name)
        val move = assistant.ask("Move my unfinished tasks to tomorrow.").proposal as Proposal.Move
        assertEquals("Overdue", move.tasks.single().title)
        assertEquals(today - 1, records.todos.first().due)
        assertNull(assistant.ask("Add gym at 28:60").proposal)
    }

    @Test fun searchesByLengthAndPartOfDayWithoutBooking() {
        val result = assistant.ask("Jarvis, find 45 minutes tomorrow afternoon.")
        val search = result.proposal as Proposal.Find
        assertEquals(today + 1, search.day)
        assertEquals(45, search.minutes)
        assertEquals(PartOfDay.Afternoon, search.period)
        assertTrue(result.message.contains(clock(720)))
        assertEquals(120, (assistant.ask("Find 2 hours").proposal as Proposal.Find).minutes)
        assertNull(assistant.ask("Find 14 hours tonight").proposal)
        assertNull(search.task)
        assertNull(search.entry)
    }

    @Test fun rescheduleMatchesAUniqueOpenItemAndKeepsItsLength() {
        val move = assistant.ask("Reschedule Office tomorrow at 8 PM").proposal as Proposal.Find
        assertEquals(1200, move.preferred)
        assertEquals(today + 1, move.day)
        assertEquals(records.entries[1], move.entry)
        assertEquals(420, move.minutes)
        val task = assistant.ask("Move my Overdue to tomorrow at 7 PM").proposal as Proposal.Find
        assertEquals(1140, task.preferred)
        assertEquals(records.todos.first(), task.task)
        assertNull(assistant.ask("Postpone Done until tomorrow").proposal)
        assertNull(assistant.ask("Move Office to 31:15").proposal)
        assertNull(assistant.ask("Move unknown to tomorrow").proposal)
        val duplicate = records.copy(todos = records.todos + Todo(title = "Office"))
        assertNull(Assistant(Planner(duplicate), today, 550).ask("Move Office to tomorrow").proposal)
    }

    @Test fun overdueMoveLeavesFutureAndUnscheduledItemsAlone() {
        val extra = records.copy(todos = records.todos + Todo(title = "Read") +
            Todo(title = "Cook", due = today, time = 620))
        val jarvis = Assistant(Planner(extra), today, 550)
        val overdue = jarvis.ask("Move overdue tasks to tomorrow").proposal as Proposal.Move
        assertEquals("Overdue", overdue.tasks.single().title)
        val all = jarvis.ask("Move my unfinished tasks to tomorrow").proposal as Proposal.Move
        assertEquals(setOf("Overdue", "Read", "Cook"), all.tasks.map { it.title }.toSet())
    }

    @Test fun aDelayUsesTheLaterOfNowAndStartWithoutResizingTheItem() {
        val future = assistant.ask("Postpone Office by 30 minutes").proposal as Proposal.Find
        assertEquals(630, future.preferred)
        assertEquals(420, future.minutes)
        val missed = assistant.ask("Delay my breakfast for 1 hour and 15 minutes").proposal as Proposal.Find
        assertEquals(625, missed.preferred)
        assertEquals(40, missed.minutes)
        assertEquals(90, (assistant.ask("Find 1h30m tomorrow").proposal as Proposal.Find).minutes)
        val late = Assistant(Planner(records), today, 1430)
        val afterMidnight = late.ask("Move Overdue 30 min later").proposal as Proposal.Find
        assertEquals(today + 1, afterMidnight.day)
        assertEquals(20, afterMidnight.preferred)
        assertEquals(30, afterMidnight.minutes)
    }

    @Test fun malformedTimesAndAmbiguousDelaysNeverCreateAProposal() {
        assertNull(assistant.ask("Move Office to tomorrow at 7:3 PM").proposal)
        assertNull(assistant.ask("Move Office tomorrow at eleven").proposal)
        assertNull(assistant.ask("Delay Breakfast tomorrow by 15 minutes").proposal)
        assertNull(assistant.ask("Postpone Breakfast by 13 hours").proposal)
        assertEquals(1200, (assistant.ask("Postpone Breakfast until 8 PM").proposal as Proposal.Find).preferred)
    }

    @Test fun draftsAreRecheckedWhenTimePassesOrAnotherPlanIsAdded() {
        val plan = Planner(records)
        val proposed = assistant.ask("Add gym at 6 PM").proposal!!
        assertNull(plan.draftIssue(proposed, today, 550))
        assertNotNull(plan.draftIssue(proposed, today, 1080))
        val busy = Entry(day = today, step = Step(name = "Dinner", start = 1100, end = 1170))
        val updated = Planner(records.copy(entries = records.entries + busy))
        assertEquals("Overlaps Dinner.", updated.draftIssue(proposed, today, 550))
        val duringBreak = assistant.ask("Add gym at 8 PM").proposal!!
        assertEquals("Overlaps MY TIME.", plan.draftIssue(duringBreak, today, 550))
        assertNull(plan.draftIssue(Proposal.Water(250), today, 550))
    }

    @Test fun unspecifiedRemindersUseRemainingTimeToday() {
        val request = assistant.ask("Remind me to call back")
        val task = (request.proposal as Proposal.NewTask).todo
        assertEquals("call back", task.title)
        assertEquals(555, task.time)
        assertEquals(today, task.due)
        assertTrue(assistant.ask("Add breakfast at 8 AM").message.contains("passed"))
    }

    @Test fun weekdayAndCalendarDatesAreRemovedFromTitlesAndShownBeforeSaving() {
        // day 20000 is Friday, 4 October 2024.
        val appointment = assistant.ask("Add dentist on Monday at 2 PM for 45 minutes")
        val item = (appointment.proposal as Proposal.Appointment).entry
        assertEquals(today + 3, item.day)
        assertTrue(appointment.message.contains("Mon, Oct 7"))
        assertEquals("dentist", item.step.name)
        assertEquals(840, item.step.start)
        assertEquals(45, item.step.duration)
        val remind = assistant.ask("Remind me to call Sam for 15 minutes on 8 October at 9 AM")
        val task = (remind.proposal as Proposal.NewTask).todo
        assertEquals("call Sam", task.title)
        assertEquals(15, task.minutes)
        assertEquals(today + 4, task.due)
        assertEquals(540, task.time)
        assertEquals(today + 5, (assistant.ask("Find 45 minutes on 2024-10-09").proposal as Proposal.Find).day)
        assertEquals(today + 7, (assistant.ask("Plan my day next Friday").proposal as Proposal.Plan).day)
        assertEquals(today + 2, (assistant.ask("Find 1 hour the day after tomorrow").proposal as Proposal.Find).day)
        assertEquals(today + 3, (assistant.ask("Plan my tasks in 3 days").proposal as Proposal.Plan).day)
        assertEquals(today, (assistant.ask("Plan my day").proposal as Proposal.Plan).day)
        val future = (assistant.ask("Add appointment on Jan 6 at 9 am").proposal as Proposal.Appointment).entry
        assertEquals("2025-01-06", future.day.date.toString())
    }

    @Test fun moveFromASpecificDayTargetsJustThatOccurrence() {
        val rule = Todo(title = "Read", due = today, time = 900, minutes = 25, repeat = Repeat.Daily)
        val routine = Routine(effective = today, name = "Daily",
            steps = listOf(Step(name = "Gym", start = 690, end = 735)))
        val plan = Planner(Records(routines = listOf(routine), todos = listOf(rule)))
        val jarvis = Assistant(plan, today, 550)
        val activity = jarvis.ask("Move gym from Monday to Wednesday at 6 PM").proposal as Proposal.Find
        assertEquals(plan.entries(today + 3).single(), activity.entry)
        assertEquals(today + 5, activity.day)
        assertEquals(1080, activity.preferred)
        assertEquals(45, activity.minutes)
        val task = jarvis.ask("Move Read from tomorrow to Tuesday morning").proposal as Proposal.Find
        assertEquals(plan.tasks(today + 1).single(), task.task)
        assertEquals(today + 4, task.day)
        assertEquals(PartOfDay.Morning, task.period)
        assertEquals(25, task.minutes)
        assertNull(jarvis.ask("Move gym from Monday").proposal)
        assertNull(jarvis.ask("Move my unfinished tasks to Tuesday").proposal)
    }

    @Test fun invalidOrConflictingDatesAndLengthsNeverSilentlyUseToday() {
        for (q in listOf("Add gym on 2024-02-30 at 8 PM", "Add gym tomorrow and on Friday",
            "Add gym on 2020-05-01", "Plan my day on April 31", "Add gym on 04/08 at 8 AM",
            "Add Gym next week", "Add gym at 9 AM for 14 hours", "Add lunch at 2 PM at 3 PM",
            "Add dentist for 40 min for 30 min", "Remind me to pay yesterday")) {
            assertNull(q, assistant.ask(q).proposal)
        }
    }

    @Test fun proposedLengthsUseFreeWindowsAndCheckTheWholeAppointment() {
        val request = assistant.ask("Add project review for 1 hour and 15 minutes")
        val step = (request.proposal as Proposal.Appointment).entry.step
        assertEquals("project review", step.name)
        assertEquals(75, step.duration)
        assertEquals(1020, step.start)
        val late = assistant.ask("Add supper at 7 PM for 1h30m")
        assertTrue(late.message.contains("Overlaps MY TIME"))
        val full = Assistant(Planner(records), today, 1370)
        assertNull(full.ask("Remind me to read today for 45 min").proposal)
    }

    @Test fun relativeRemindersKeepTheWaitSeparateFromTheTaskLength() {
        val answer = assistant.ask("Remind me in 20 minutes to call Sam for 10 minutes")
        val task = (answer.proposal as Proposal.NewTask).todo
        assertEquals("call Sam", task.title)
        assertEquals(570, task.time)
        assertEquals(10, task.minutes)
        val late = Assistant(Planner(records), today, 1430)
        val nextDay = late.ask("Remind me to call Sam in 30 minutes")
        val later = (nextDay.proposal as Proposal.NewTask).todo
        assertEquals(today + 1, later.due)
        assertTrue(nextDay.message.contains("tomorrow"))
        assertEquals(20, later.time)
        assertEquals(30, later.minutes)
        assertNull(assistant.ask("Remind me to call Sam in 20 minutes at 7 PM").proposal)
        assertNull(assistant.ask("Remind me to read tomorrow in 30 minutes").proposal)
        assertNull(assistant.ask("Remind me in 45 minutes").proposal)
        assertEquals(PartOfDay.Evening, (assistant.ask("Find 30 minutes tonight").proposal as Proposal.Find).period)
    }

    @Test fun relativeReminderCrossesTheSpringClockChangeAndMonthDatesAreValidated() {
        val zone = java.time.ZoneId.of("America/New_York")
        val day = java.time.LocalDate.of(2026, 3, 8).day
        val jarvis = Assistant(Planner(Records()), day, 110, zone)
        val afterJump = jarvis.ask("Remind me to check the train in 30 minutes").proposal as Proposal.NewTask
        assertEquals(day, afterJump.todo.due)
        assertEquals(200, afterJump.todo.time)
        val later = jarvis.ask("Add dentist on March 10th at 3 PM").proposal as Proposal.Appointment
        assertEquals(day + 2, later.entry.day)
        assertEquals("dentist", later.entry.step.name)
        assertNull(jarvis.ask("Add lunch on February 29 at noon").proposal)
        assertNull(jarvis.ask("Add lunch on February 29 at 12 PM").proposal)
    }

    @Test fun namesContainingCommandWordsStayIndividualItems() {
        val call = Todo(title = "Call tasks", due = today)
        val jarvis = Assistant(Planner(records.copy(todos = records.todos + call)), today, 550)
        val moved = jarvis.ask("Move Call tasks to tomorrow").proposal as Proposal.Find
        assertEquals(call, moved.task)
        val group = jarvis.ask("Move all my unfinished tasks to tomorrow").proposal as Proposal.Move
        assertEquals(setOf(call, records.todos.first()), group.tasks.toSet())
        val plants = jarvis.ask("Add task water plants tomorrow at 10 AM").proposal as Proposal.NewTask
        assertEquals("water plants", plants.todo.title)
        assertEquals(250, (jarvis.ask("Add 250 ml of water").proposal as Proposal.Water).ml)
    }
}
