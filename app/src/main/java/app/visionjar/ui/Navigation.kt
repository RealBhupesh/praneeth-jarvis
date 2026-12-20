package app.visionjar.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.graphics.vector.ImageVector
import app.visionjar.UiState
import app.visionjar.VisionViewModel
import app.visionjar.model.*
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class Tab(val icon: ImageVector) {
    Home(Glyph.Home), Schedule(Glyph.Schedule), Tasks(Glyph.Tasks), Insights(Glyph.Insights),
}

enum class TaskView { Today, Upcoming, Pending, Overdue, Completed }
enum class ScheduleView { Day, Week, Month, Routines }

@Serializable
sealed interface Page {
    @Serializable data object SettingsPage : Page
    @Serializable data object AssistantPage : Page
    @Serializable data object Water : Page
    @Serializable data class PlanTasks(val day: Long? = null) : Page
    @Serializable data class MyTime(val date: Long) : Page
    @Serializable data class FindTime(
        val day: Long, val entry: Entry? = null, val task: Todo? = null, val length: Int = 30,
        val period: PartOfDay = PartOfDay.Any, val preferred: Int? = null,
    ) : Page
    @Serializable data class Add(val date: Long) : Page
    @Serializable data class RoutineForm(val item: Routine, val existing: Boolean = false) : Page
    @Serializable data class EntryForm(val item: Entry, val existing: Boolean = false) : Page
    @Serializable data class TaskForm(val item: Todo, val existing: Boolean = false) : Page
    @Serializable data class Exceptions(val date: Long) : Page
}

@Serializable
data class Frame(val page: Page, val key: String = newId())

@Serializable
data class Route(
    val tab: Tab = Tab.Home,
    val stack: List<Frame> = emptyList(),
    val schedule: ScheduleView = ScheduleView.Day,
    val day: Long? = null,
    val tasks: TaskView = TaskView.Today,
)

class Navigation(private val saved: MutableState<Route>, val holder: SaveableStateHolder) {
    var route by saved
        private set
    val page get() = route.stack.lastOrNull()?.page

    fun push(page: Page) { route = route.copy(stack = route.stack + Frame(page)) }
    fun pop() {
        val current = route.stack.lastOrNull() ?: return
        holder.removeState(current.key)
        route = route.copy(stack = route.stack.dropLast(1))
    }

    fun back() { if (page != null) pop() else select(Tab.Home) }

    fun select(tab: Tab) {
        route.stack.forEach { holder.removeState(it.key) }
        route = route.copy(tab = tab, stack = emptyList())
    }

    fun schedule(date: Long, mode: ScheduleView = ScheduleView.Day) {
        select(Tab.Schedule)
        route = route.copy(day = date.takeUnless { it == LocalDate.now().day }, schedule = mode)
    }

    fun tasks(view: TaskView) {
        select(Tab.Tasks)
        route = route.copy(tasks = view)
    }

    fun newRoutine() = push(Page.RoutineForm(Routine(effective = LocalDate.now().day)))
    fun edit(item: Todo) = push(Page.TaskForm(item, true))
    fun edit(item: Entry) = push(Page.EntryForm(item, true))
}

@Composable
inline fun <reified T> saved(noinline initial: () -> T) = rememberSaveable(
    stateSaver = Saver<T, String>({ Json.encodeToString(it) }, { Json.decodeFromString<T>(it) }),
) { mutableStateOf(initial()) }

val LocalState = compositionLocalOf<UiState> { error("Missing UI state") }
val LocalNav = staticCompositionLocalOf<Navigation> { error("Missing navigation") }
val LocalVm = staticCompositionLocalOf<VisionViewModel> { error("Missing ViewModel") }
internal val LocalFrameKey = staticCompositionLocalOf<String> { error("Missing page key") }

/** Keep edits and the user's place on a failed save. A late write must never pop a new screen. */
@Stable
class PageSave(private val nav: Navigation, private val key: String) {
    var saving by mutableStateOf(false)
        private set

    fun submit(write: (finished: (Boolean) -> Unit) -> Unit) {
        if (saving) return
        saving = true
        write { success ->
            saving = false
            if (success && nav.route.stack.lastOrNull()?.key == key) nav.pop()
        }
    }
}

@Composable
fun rememberPageSave(): PageSave {
    val nav = LocalNav.current
    // During the transition both the outgoing and the incoming page are composed.
    val key = LocalFrameKey.current
    return remember(nav, key) { PageSave(nav, key) }
}
