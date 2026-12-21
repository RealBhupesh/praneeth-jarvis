package app.visionjar

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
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

    private lateinit var vm: VisionViewModel

    private fun show(state: UiState, initial: Route = Route()) {
        rule.runOnUiThread {
            rule.activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            )
        }
        rule.setContent {
            vm = viewModel()
            val holder = rememberSaveableStateHolder()
            val nav = remember(holder) { Navigation(mutableStateOf(initial), holder) }
            VisionContent(vm, nav, state, remember { SnackbarHostState() })
        }
    }

    @Test fun planFindsAShortTaskAndRespectsAManualSelection() {
        val now = ZonedDateTime.parse("2026-12-19T22:10:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val long = (1..3).map { Todo(title = "Report $it", minutes = 60, priority = Priority.High, due = today) }
        val quick = Todo(title = "Send notes", minutes = 15, due = today)
        val state = UiState(Planner(Records(todos = long + quick)), Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.PlanTasks()))))
        rule.onNodeWithText("Schedule 1 task for today").assertIsEnabled()
        rule.onNodeWithText("10:15 PM").assertExists()
        val list = rule.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Clear"))
        tap("Clear")
        list.performScrollToNode(hasText("Report 1"))
        tap("Report 1")
        rule.onNodeWithText("No tasks to schedule").assertIsNotEnabled()
        list.performScrollToIndex(0)
        tap("Tomorrow")
        rule.onNodeWithText("Schedule 1 task for tomorrow").assertIsEnabled()
        rule.onAllNodesWithText("Report 1").onFirst().assertIsDisplayed()
    }

    @Test fun fullDayOffersAnotherDateWithoutAutomaticallyBookingIt() {
        val now = ZonedDateTime.parse("2026-12-17T08:42:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val state = UiState(Planner(Samples.create(today)), Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.PlanTasks()))))
        rule.onNodeWithText("No tasks to schedule").assertIsNotEnabled()
        val label = (today + 2).label()
        rule.onNodeWithText("Preview $label").performScrollTo().performClick()
        rule.onNodeWithText("for $label", substring = true).assertIsEnabled()
    }

    @Test fun timelineActivityOpensPostponeOptions() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val dinner = Entry(day = today, step = Step(name = "Cook dinner", start = 1170, end = 1230))
        val plan = Planner(Records(entries = listOf(dinner)))
        show(UiState(plan, Settings(onboarded = true), now))
        val row = rule.onAllNodesWithText("Cook dinner").onLast()
        row.performScrollTo()
        rule.waitForIdle()
        row.assertIsDisplayed().performClick()
        rule.waitForIdle()
        val postpone = rule.onNodeWithText("Postpone · find a free slot")
        if (rule.onAllNodesWithText("Postpone · find a free slot").fetchSemanticsNodes().isEmpty()) {
            rule.onAllNodes(isRoot()).printToLog("VISIONJAR_TEST")
        }
        postpone.assertExists().performScrollTo().performClick()
        rule.onNodeWithText("Reschedule").assertIsDisplayed()
        rule.onNodeWithText("Tomorrow, same time").assertExists()
    }

    @Test fun timelineTimeOpensRescheduleAndTitleStillOpensTaskDetails() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val task = Todo(title = "Send report", due = today, time = 720)
        val rest = Entry(day = today, step = Step(name = "MY TIME", kind = Kind.Personal, start = 750, end = 810))
        val done = Todo(title = "Coffee", due = today, time = 540, completed = today)
        val plan = Planner(Records(todos = listOf(task, done), entries = listOf(rest)))
        show(UiState(plan, Settings(onboarded = true), now), Route(tab = Tab.Schedule))
        rule.onNodeWithContentDescription("Reschedule Coffee from timeline").assertDoesNotExist()
        rule.onNodeWithContentDescription("Reschedule MY TIME from timeline").assertExists()
        rule.onNodeWithContentDescription("Reschedule Send report from timeline").performScrollTo().performClick()
        rule.onNodeWithText("Reschedule").assertIsDisplayed()
        tap("+15m")
        rule.onNodeWithText("Overlaps MY TIME").assertIsDisplayed()
        rule.onNodeWithText("Move to Dec 19 · 12:15 PM").assertIsNotEnabled()
        icon("Back")
        rule.onNodeWithText("Send report").performScrollTo().performClick()
        rule.onNodeWithText("Edit task").assertIsDisplayed()
        rule.onNodeWithText("Send report").assertExists()
    }

    @Test fun overlapReviewAllowsReturningToAnUnchangedForm() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val task = Todo(title = "Send report", due = today, time = 750)
        val rest = Entry(day = today, step = Step(name = "MY TIME", kind = Kind.Personal, start = 750, end = 780))
        val state = UiState(Planner(Records(entries = listOf(rest))), Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.TaskForm(task)))))
        tap("Review overlap")
        rule.onNodeWithText("Keep overlapping plans?").assertIsDisplayed()
        rule.onNodeWithText("Save anyway").assertIsEnabled()
        tap("Cancel")
        rule.onNodeWithText("Send report").assertExists()
        rule.onNodeWithText("Review overlap").assertIsDisplayed()
    }

    @Test fun upcomingKeepsAMovedTaskBesideTheNextRegularOccurrence() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val series = Todo(title = "Read", due = today, time = 540, repeat = Repeat.Daily)
        val original = Planner(Records(todos = listOf(series))).tasks(today).single()
        val moved = original.movedTo(Opening(today + 1, 840, 30))
        val state = UiState(Planner(Records(todos = listOf(series, moved))), Settings(onboarded = true), now)
        show(state, Route(tab = Tab.Tasks, tasks = TaskView.Upcoming))

        val list = rule.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Tomorrow · 9:00 AM · 30m"))
        rule.onNodeWithText("Tomorrow · 9:00 AM · 30m").assertIsDisplayed()
        list.performScrollToNode(hasText("Moved from Sat, Dec 19"))
        rule.onNodeWithText("Tomorrow · 2:00 PM · 30m").assertIsDisplayed()
        rule.onNodeWithText("Moved from Sat, Dec 19").assertIsDisplayed()
        capture("27-upcoming-moves")
        tap("Moved from Sat, Dec 19")
        icon("Delete")
        rule.onNodeWithText("Only this occurrence is removed.").assertIsDisplayed()
        tap("Cancel")
        tap("Edit the whole series")
        icon("Delete")
        rule.onNodeWithText("Delete whole series?").assertIsDisplayed()
        rule.onNodeWithText("including moved ones", substring = true).assertIsDisplayed()
        tap("Cancel")
        rule.onNodeWithText("Save changes").assertIsDisplayed()
    }

    @Test fun selectAnUpcomingDayToPlanOnlyItsFlexibleTasks() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val tomorrow = now.toLocalDate().day + 1
        val report = Todo(title = "Review report", due = tomorrow)
        val meeting = Todo(title = "Team call", due = tomorrow, time = 720)
        val state = UiState(Planner(Records(todos = listOf(report, meeting))), Settings(onboarded = true), now)
        show(state, Route(tab = Tab.Tasks, tasks = TaskView.Upcoming))
        tap("Plan tomorrow")
        rule.onNodeWithText("Schedule 1 task for tomorrow").assertIsEnabled()
        rule.onAllNodesWithText("Review report").onFirst().assertExists()
        rule.onNodeWithText("Team call").assertDoesNotExist()
        tap("Today")
        rule.onNodeWithText("No tasks to schedule").assertIsNotEnabled()
    }

    @Test fun assistantCanPreviewAnUpcomingDayWithoutBookingIt() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val report = Todo(title = "Draft report", due = today + 2, minutes = 45)
        val plan = Planner(Records(todos = listOf(report)))
        val state = UiState(plan, Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.AssistantPage))))
        val command = "Plan my day on Monday"
        val answer = Assistant(plan, today, state.minute).ask(command)
        rule.runOnIdle { vm.chat.value = listOf(Chat(true, command), Chat(false, answer.message, answer.proposal)) }
        rule.onNodeWithText("Confirm").assertDoesNotExist()
        tap("Preview plan")
        rule.onNodeWithText("Schedule 1 task for Mon, Dec 21").assertIsEnabled()
        rule.onAllNodesWithText("Draft report").onFirst().assertExists()
        icon("Back")
        rule.onNodeWithText("Preview plan").assertDoesNotExist()
        rule.onNodeWithText(command).assertExists()
    }

    @Test fun assistantOverlapsRequireReviewAndOfferFreeAlternatives() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val rest = Entry(day = today, step = Step(name = "MY TIME", kind = Kind.Personal, start = 1200, end = 1260))
        val plan = Planner(Records(entries = listOf(rest)))
        val state = UiState(plan, Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.AssistantPage))))
        val answer = Assistant(plan, today, state.minute).ask("Add gym at 8 PM")
        rule.runOnIdle { vm.chat.value = listOf(Chat(false, answer.message, answer.proposal)) }
        rule.onNodeWithText("Confirm").assertDoesNotExist()
        tap("Review time")
        rule.onNodeWithText("Review overlap").assertIsEnabled()
        rule.onNodeWithText("7:00 PM").performScrollTo().performClick()
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test fun pickingAnOpeningInsideADraftPreservesTheTaskAndEstimate() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val rest = Entry(day = today, step = Step(name = "MY TIME", kind = Kind.Personal, start = 720, end = 765))
        val task = Todo(title = "Edit photos", minutes = 45)
        val state = UiState(Planner(Records(entries = listOf(rest))), Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.TaskForm(task)))))
        rule.onNodeWithText("Suggest free times").performScrollTo().performClick()
        rule.onNodeWithText("12:45 PM").performScrollTo()
        capture("24-editor-times")
        tap("12:45 PM")
        rule.onNodeWithText("Edit photos").assertExists()
        rule.onNodeWithText("DURATION · 45M").assertExists()
        rule.onNodeWithText("Appears on your timeline at 12:45 PM").assertExists()
        rule.onNodeWithText("Add task").assertIsEnabled()
    }

    @Test fun routineFrequencyChoicesKeepWordsIntact() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val sample = Samples.create(now.toLocalDate().day)
        val routine = sample.routines.first { it.name == "Office Day" }
        val state = UiState(Planner(sample), Settings(onboarded = true), now)
        show(state, Route(stack = listOf(Frame(Page.RoutineForm(routine, true)))))
        capture("11-routine-editor")
        for (name in listOf("Daily", "Weekdays", "Weekends", "Custom")) {
            val layout = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(name, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            val text = layout.single()
            check(text.lineCount == 1 && !text.hasVisualOverflow) {
                "Clipped label: $name, ${text.lineCount} lines, ${text.size}, " +
                    "width overflow=${text.didOverflowWidth}, height overflow=${text.didOverflowHeight}"
            }
        }
    }

    @Test fun reminderActionOffersDelaysAndBlocksProtectedTime() {
        val now = ZonedDateTime.parse("2026-12-19T11:46:00+05:30[Asia/Kolkata]")
        val today = now.toLocalDate().day
        val task = Todo(title = "Send report", due = today, time = 720, minutes = 30)
        val rest = Entry(day = today, step = Step(name = "MY TIME", kind = Kind.Personal, start = 750, end = 780))
        val state = UiState(Planner(Records(todos = listOf(task), entries = listOf(rest))), Settings(onboarded = true), now)
        show(state)
        rule.runOnIdle {
            vm.open(Intent().putExtra("channel", "Tasks").putExtra("target", task.id)
                .putExtra("reschedule", true).putExtra("day", today))
        }
        rule.onNodeWithText("Reschedule").assertIsDisplayed()
        rule.onNodeWithText("+30m").performScrollTo().performClick()
        rule.onNodeWithText("Overlaps MY TIME").assertIsDisplayed()
        rule.onNodeWithText("Move to ", substring = true).assertIsNotEnabled()
        capture("25-quick-delay")
        rule.onNodeWithText("+1h").performScrollTo().performClick()
        rule.onNodeWithText("Move to Dec 19 · 1:00 PM").assertIsEnabled()
        val strip = rule.onNodeWithContentDescription("Choose start on timeline")
        strip.performScrollTo().performTouchInput { click(center) }
        rule.onNodeWithText("Move to Dec 19 · 2:30 PM").assertIsEnabled()
        strip.performSemanticsAction(SemanticsActions.SetProgress) { it(750f) }
        rule.onNodeWithText("Overlaps MY TIME").assertIsDisplayed()
        rule.onNodeWithText("Move to ", substring = true).assertIsNotEnabled()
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
        show(state)
        rule.onNodeWithText("VISIONJAR").assertIsDisplayed()
        rule.onNodeWithText("1,000 ml").assertExists()
        capture("03-home")
        rule.onNodeWithText("Explore").performScrollTo().performClick()
        rule.onNodeWithText("What do you feel like doing?").assertExists()
        capture("16-my-time")
        icon("Back")
        rule.onNodeWithText("1,000 ml").performScrollTo().performClick()
        rule.onNodeWithText("Custom amount").assertExists()
        capture("23-water")
        icon("Back")
        rule.onNodeWithText("Cook dinner").performScrollTo()
        capture("04-home-timeline")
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
        tap("Office Day")
        rule.onNodeWithText("APPLY CHANGES FROM").assertExists()
        capture("11-routine-editor")
        icon("Back")
        icon("Tasks")
        rule.onNodeWithText("Plan my day").assertIsDisplayed()
        capture("12-tasks")
        rule.onNodeWithText("0/4 steps").performScrollTo().performClick()
        rule.onNodeWithText("Rice").assertExists()
        rule.onNodeWithText("0/4 steps").performClick()
        rule.onNodeWithText("Plan my day").performScrollTo().performClick()
        rule.onNodeWithText("Schedule ", substring = true).assertIsEnabled()
        capture("22-plan-tasks")
        tap("Tomorrow")
        rule.onNodeWithText("for tomorrow", substring = true).assertExists()
        icon("Back")
        tap("Overdue")
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Pay electricity bill"))
        rule.onNodeWithText("Pay electricity bill").assertIsDisplayed()
        capture("13-tasks-overdue")
        icon("Reschedule Pay electricity bill")
        rule.onNodeWithText("Reschedule").assertIsDisplayed()
        capture("06-postpone-slots")
        icon("Back")
        icon("Insights")
        rule.onNodeWithText("ROUTINE COMPLETION").assertExists()
        capture("15-insights")
        icon("Home")
        rule.onNodeWithText("VISIONJAR").performScrollTo()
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
