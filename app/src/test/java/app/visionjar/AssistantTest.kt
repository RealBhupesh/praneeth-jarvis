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
}
