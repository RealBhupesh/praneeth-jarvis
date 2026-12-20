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
}
