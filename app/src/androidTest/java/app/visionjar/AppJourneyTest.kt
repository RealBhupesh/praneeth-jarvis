package app.visionjar

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.visionjar.model.Samples
import app.visionjar.model.day
import app.visionjar.model.label
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the complete first-use journey with real Android rendering and isolated local storage. */
@RunWith(AndroidJUnit4::class)
class AppJourneyTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        val directory = File(rule.activity.cacheDir, "journey").apply { mkdirs() }
        val bitmap = if (name == "05-activity-sheet") {
            // The modal uses a second Android window. Capturing only the main root misses it.
            rule.onNodeWithText("Postpone · find a free slot").assertIsDisplayed()
            checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        } else rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun waitFor(text: String, substring: Boolean = false) {
        try {
            rule.waitUntil(60_000) { rule.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: ComposeTimeoutException) {
            shot("failure")
            throw AssertionError("Never saw '$text'", e)
        }
    }

    private fun tap(text: String, last: Boolean = false) {
        waitFor(text)
        val nodes = rule.onAllNodesWithText(text)
        click(if (last) nodes.onLast() else nodes.onFirst())
    }

    private fun click(node: SemanticsNodeInteraction) {
        if (hasAnyAncestor(hasScrollAction()).matches(node.fetchSemanticsNode())) {
            node.performScrollTo()
            rule.mainClock.advanceTimeBy(450)
            rule.waitForIdle()
        }
        node.assertIsDisplayed().performClick()
        rule.waitForIdle()
    }

    private fun tapIcon(description: String) = click(rule.onAllNodesWithContentDescription(description).onFirst())

    private fun tab(name: String) = tapIcon(name)

    @Test fun onboardingThenEveryTabAndAssistant() {
        waitFor("VISIONJAR")
        shot("01-onboarding")
        tap("Continue")
        tap("Explore with sample data")
        shot("02-onboarding-routines")
        tap("Continue")
        waitFor("Daily water target")
        tap("Continue")
        waitFor("Removable sample data")
        rule.onNodeWithText("Enter command centre").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)

        waitFor("Today's timeline")
        waitFor("Wake up")
        shot("03-home")
        rule.onAllNodesWithText("1,000", substring = true).assertCountEquals(1)
        rule.onNodeWithText("+250").performClick()
        waitFor("1,250", substring = true)
        // The hydration snackbar temporarily covers the last visible timeline row.
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(60_000) { rule.onAllNodesWithText("+250 ml logged").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Today's timeline").performScrollTo()
        shot("04-home-timeline")

        // Postpone a single occurrence without changing the routine.
        tap("Cook dinner", last = true)
        waitFor("Postpone · find a free slot")
        shot("05-activity-sheet")
        tap("Postpone · find a free slot")
        waitFor("Tomorrow, same time")
        shot("06-postpone-slots")
        tap("Just mark postponed")
        waitFor("Postponed", substring = true)

        tab("Schedule")
        waitFor("tap for day exceptions", substring = true)
        shot("07-schedule-day")
        tap("Week"); waitFor("WEEK SO FAR"); shot("08-schedule-week")
        tap("Month"); waitFor("80%+"); shot("09-schedule-month")
        tap("Routines"); waitFor("Office Day"); shot("10-routines")
        tap("Office Day"); waitFor("APPLY CHANGES FROM"); shot("11-routine-editor")
        tapIcon("Back")

        tab("Tasks")
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Buy groceries"))
        waitFor("Buy groceries")
        shot("12-tasks")
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        tap("Overdue")
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Pay electricity bill"))
        waitFor("Pay electricity bill")
        shot("13-tasks-overdue")
        tap("Pay electricity bill"); waitFor("Edit task"); shot("14-task-editor")
        tapIcon("Back")

        tab("Insights")
        waitFor("ROUTINE COMPLETION")
        shot("15-insights")

        tab("Home")
        waitFor("Today's timeline")
        tap("Explore"); waitFor("What do you feel like doing?"); shot("16-my-time")
        tapIcon("Back")
        tapIcon("Ask JARVIS")
        waitFor("At your service", substring = true)
        rule.onNode(hasSetTextAction()).performTextInput("Add dentist at 5 AM tomorrow")
        tapIcon("Send")
        waitFor("Confirm")
        shot("17-assistant-proposal")
        tap("Confirm")
        waitFor("Done.")
        rule.onNode(hasSetTextAction()).performTextInput("How much water have I consumed?")
        tapIcon("Send")
        waitFor("1250 ml", substring = true)
        shot("18-assistant")
        tapIcon("Back")

        // The confirmed appointment really exists tomorrow.
        tab("Schedule")
        tap("Day")
        tapIcon("Next")
        waitFor("dentist")

        tab("Home")
        tapIcon("Settings")
        waitFor("Backup & restore")
        shot("19-settings")
        tap("Remove sample data")
        tap("Remove")
        waitFor("Load sample data")
        tapIcon("Back")
        waitFor("No routine scheduled today")
        shot("20-home-empty")
        // The user's own appointment survives sample removal.
        tab("Schedule")
        tap("Day")
        waitFor("TOMORROW") // The schedule tab remembers the day being viewed.
        waitFor("dentist")
        shot("21-schedule-tomorrow")

        val app = rule.activity.application as TestApplication
        rule.mainClock.advanceTimeBy(5_000)
        tap("dentist")
        tap("Postpone · find a free slot")
        tap("+30m")
        val tomorrow = LocalDate.now().day + 1
        tap("Move to ${tomorrow.label("MMM d")} · 5:30 AM")
        waitFor("Undo")
        assertEquals(330, runBlocking { app.store.dao.entries().single().step.start })
        tap("Undo")
        waitFor("Move undone")

        val records = runBlocking { app.store.dao.snapshot() }
        assertFalse(Samples.present(records))
        val appointment = records.entries.single()
        assertEquals("dentist", appointment.step.name)
        assertEquals(300, appointment.step.start)
        assertEquals(tomorrow, appointment.day)
    }
}
