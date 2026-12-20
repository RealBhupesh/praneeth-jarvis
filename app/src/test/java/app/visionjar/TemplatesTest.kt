package app.visionjar

import app.visionjar.data.Backup
import app.visionjar.model.*
import org.junit.Assert.*
import org.junit.Test

class TemplatesTest {
    private val today = 20500L

    @Test fun templatesAreValidRoutinesWithFreshIds() {
        val routines = Templates.all.filter { it.steps.isNotEmpty() }.map { Templates.routine(it, today) }
        Backup.decode(Backup(Backup.VERSION, Records(routines = routines), Settings()).encode())
        val a = Templates.routine(Templates.officeDay, today)
        val b = Templates.routine(Templates.officeDay, today)
        assertNotEquals(a.id, b.id)
        assertTrue(a.steps.map { it.id }.intersect(b.steps.map { it.id }.toSet()).isEmpty())
        // MY TIME in a routine never counts towards completion.
        val entries = Planner(Records(routines = listOf(a))).entries(today - today.date.dayOfWeek.value + 1)
        assertEquals(entries.count { it.step.kind == Kind.Mandatory }, entries.score().total)
        assertTrue(entries.any { it.step.kind == Kind.Personal })
    }

    @Test fun samplesAreValidAndFullyIdentifiable() {
        val samples = Samples.create(today)
        assertTrue(Samples.present(samples))
        Backup.decode(Backup(Backup.VERSION, samples, Settings()).encode())
        val ids = samples.routines.map { it.id } + samples.entries.map { it.id } + samples.todos.map { it.id } +
            samples.drinks.map { it.id } + samples.ideas.map { it.id } + samples.leisure.map { it.id }
        assertTrue(ids.all { it.startsWith(Samples.PREFIX) })
        assertFalse(Samples.present(Records(todos = listOf(Todo(title = "Mine")))))
        // History exists but stays imperfect and encouraging, not a perfect score.
        val week = Planner(samples).summary(today - 7, today - 1).score
        assertTrue(week.total > 0 && week.percent!! in 50..99)
    }
}
