package app.visionjar

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.visionjar.model.*
import app.visionjar.ui.*
import java.io.File
import java.time.ZonedDateTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drive production navigation with an isolated sample projection, without editing a device's records. */
@RunWith(AndroidJUnit4::class)
class ScreenJourneyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun tap(label: String) {
        rule.onAllNodesWithText(label).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun icon(description: String) {
        rule.onAllNodesWithContentDescription(description).onFirst().performClick()
        rule.waitForIdle()
    }

    /** Screenshots are opt-in. They contain only the fixture below and are kept in the app cache. */
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        val dir = File(rule.activity.cacheDir, "screens").apply { mkdirs() }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun planningAndNavigation() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val day = now.toLocalDate().day
        val fixture = Samples.create(day)
        val completed = Planner(fixture).entries(day).filter {
            it.open && it.step.kind == Kind.Mandatory && (it.step.end ?: 1440) <= now.toLocalTime().minuteOfDay
        }.map { it.copy(status = Status.Completed) }
        val plan = Planner(fixture.copy(entries = fixture.entries + completed))
        val state = UiState(plan, Settings(onboarded = true), now)
        lateinit var vm: VisionViewModel
        rule.runOnUiThread {
            rule.activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            )
        }
        rule.setContent {
            vm = viewModel()
            val holder = rememberSaveableStateHolder()
            val nav = remember(holder) { Navigation(mutableStateOf(Route()), holder) }
            VisionContent(vm, nav, state, remember { SnackbarHostState() })
        }
        rule.onNodeWithText("VISIONJAR").assertIsDisplayed()
        rule.onNodeWithText("1,000 ml").assertExists()
        capture("03-home")
        icon("Schedule")
        rule.onNodeWithText("Find time").assertIsDisplayed()
        capture("07-schedule-day")
        tap("Find time")
        rule.onNodeWithText("Create appointment").assertIsDisplayed()
        tap("Task")
        rule.onNodeWithText("Create task").assertIsDisplayed()
        icon("Back")
        tap("Week")
        rule.onNodeWithText("WEEK SO FAR").assertExists()
        capture("08-schedule-week")
        tap("Month")
        rule.onNodeWithText("80%+").assertExists()
        capture("09-schedule-month")
        tap("Routines")
        rule.onNodeWithText("Office Day").assertExists()
        capture("10-routines")
        icon("Tasks")
        rule.onNodeWithText("Plan my day").assertIsDisplayed()
        capture("12-tasks")
        tap("Plan my day")
        rule.onNodeWithText("Schedule ", substring = true).assertIsEnabled()
        capture("22-plan-tasks")
        tap("Tomorrow")
        rule.onNodeWithText("for tomorrow", substring = true).assertExists()
        icon("Back")
        tap("Overdue")
        rule.onNodeWithText("Pay electricity bill").assertExists()
        capture("13-tasks-overdue")
        icon("Reschedule Pay electricity bill")
        rule.onNodeWithText("Reschedule").assertIsDisplayed()
        capture("06-postpone-slots")
        icon("Back")
        icon("Insights")
        rule.onNodeWithText("ROUTINE COMPLETION").assertExists()
        capture("15-insights")
        icon("Home")
        icon("Ask JARVIS")
        val question = "Find 45 minutes tomorrow afternoon"
        val answer = Assistant(plan, day, state.minute).ask(question)
        rule.runOnIdle {
            vm.chat.value = vm.chat.value + Chat(true, question) + Chat(false, answer.message, answer.proposal)
        }
        rule.onNodeWithText("View free slots").assertExists()
        capture("17-assistant-proposal")
        tap("View free slots")
        rule.onNodeWithText("45m · Afternoon").assertExists()
    }
}
