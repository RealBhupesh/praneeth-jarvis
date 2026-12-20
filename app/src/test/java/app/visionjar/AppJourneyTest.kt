package app.visionjar

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real activity, database and ViewModel through the main journeys and saves screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class AppJourneyTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val out = File("build/screens").apply { mkdirs() }

    @Before fun setUp() {
        org.robolectric.shadows.ShadowLog.stream = System.out
        WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
    }

    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun shot(name: String) {
        rule.waitForIdle()
        scenario.onActivity { activity ->
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            // Composite every window (dialogs and bottom sheets are separate windows), bottom to top.
            val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
            @Suppress("UNCHECKED_CAST")
            val views = global.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<android.view.View>
            for (window in views.ifEmpty { listOf(view) }) {
                val location = IntArray(2).also { window.getLocationOnScreen(it) }
                canvas.save(); canvas.translate(location[0].toFloat(), location[1].toFloat())
                if (window !== view) canvas.drawColor(0x66000000)
                window.draw(canvas); canvas.restore()
            }
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun waitFor(text: String, substring: Boolean = false) {
        try {
            rule.waitUntil(10_000) { rule.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            shot("failure")
            rule.onAllNodes(isRoot()).printToLog("JOURNEY")
            throw AssertionError("Never saw '$text'", e)
        }
    }

    private fun tap(text: String, substring: Boolean = false) {
        val node = rule.onAllNodesWithText(text, substring).onFirst()
        runCatching { node.performScrollTo() }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        node.performClick()
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
    }
    private fun tapIcon(description: String) {
        val node = rule.onAllNodesWithContentDescription(description).onFirst()
        runCatching { node.performScrollTo() }
        rule.mainClock.advanceTimeBy(1500)
        node.performClick()
        rule.mainClock.advanceTimeBy(800)
    }

    private fun tab(name: String) { rule.onNodeWithContentDescription(name, useUnmergedTree = true).performClick(); rule.mainClock.advanceTimeBy(800) }

    @Test fun onboardingThenEveryTabAndAssistant() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("VISIONJAR")
        shot("01-onboarding")
        tap("Continue")
        tap("Explore with sample data")
        shot("02-onboarding-routines")
        tap("Continue")
        tap("Continue")
        tap("Enter command centre")

        waitFor("Today's timeline")
        waitFor("Wake up")
        shot("03-home")
        rule.onAllNodesWithText("1,000", substring = true).assertCountEquals(1)
        rule.onNodeWithText("+250").performClick()
        waitFor("1,250", substring = true)
        rule.onNodeWithText("Today's timeline").performScrollTo()
        rule.mainClock.advanceTimeBy(1500)
        shot("04-home-timeline")

        // Complete an activity from the timeline sheet.
        tap("Cook dinner")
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
        waitFor("Buy groceries")
        shot("12-tasks")
        tap("Overdue", substring = true); waitFor("Pay electricity bill"); shot("13-tasks-overdue")
        tap("Pay electricity bill"); waitFor("Edit task"); shot("14-task-editor")
        tapIcon("Back")

        tab("Insights")
        waitFor("ROUTINE COMPLETION")
        shot("15-insights")

        tab("Home")
        waitFor("Today's timeline")
        tap("MY TIME"); waitFor("What do you feel like doing?"); shot("16-my-time")
        tapIcon("Back")
        tapIcon("Ask JARVIS")
        waitFor("At your service", substring = true)
        rule.onNode(hasSetTextAction()).performTextInput("Add dentist at 5 PM tomorrow")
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
    }
}
