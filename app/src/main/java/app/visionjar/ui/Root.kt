package app.visionjar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.visionjar.VisionViewModel
import app.visionjar.UiState
import app.visionjar.model.*
import kotlinx.coroutines.launch

@Composable
fun VisionRoot(vm: VisionViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val route = saved { Route() }
    val holder = rememberSaveableStateHolder()
    val nav = remember(holder) { Navigation(route, holder) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.clockLoop() }
    LaunchedEffect(Unit) {
        vm.messages.collect { notice ->
            snackbar.currentSnackbarData?.dismiss()
            scope.launch {
                val result = snackbar.showSnackbar(notice.text, actionLabel = notice.undo?.let { "Undo" },
                    duration = if (notice.undo == null) SnackbarDuration.Short else SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) notice.undo?.invoke()
            }
        }
    }
    VisionContent(vm, nav, state, snackbar)
}

@Composable
internal fun VisionContent(vm: VisionViewModel, nav: Navigation, current: UiState?, snackbar: SnackbarHostState) {
    MaterialTheme(colorScheme = Palette) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF071D32), Night, Night)))) {
            if (current == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HudRing(.25f, Modifier.size(160.dp)) { VisionMark(Modifier.size(50.dp)) }
            } else CompositionLocalProvider(LocalState provides current, LocalNav provides nav, LocalVm provides vm) {
                if (!current.settings.onboarded) Onboarding() else Shell(vm, nav)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp)) { data ->
                Snackbar(data, shape = Corners, containerColor = Color(0xFF12283A), contentColor = Ice, actionColor = Cyan,
                    modifier = Modifier.padding(horizontal = 12.dp).border(1.dp, Cyan.copy(.35f), Corners))
            }
        }
    }
}

@Composable
private fun Shell(vm: VisionViewModel, nav: Navigation) {
    val state = LocalState.current
    val destination by vm.destination.collectAsStateWithLifecycle()
    var detail by remember { mutableStateOf<Entry?>(null) }
    // Notification taps land on the related item.
    LaunchedEffect(destination) {
        val target = destination ?: return@LaunchedEffect
        vm.destination.value = null
        detail = null
        when (target.channel) {
            "Water" -> { nav.select(Tab.Home); nav.push(Page.Water) }
            "Tasks" -> {
                val task = state.plan.tasks(target.day).find { it.id == target.id } ?: state.tasks.find { it.id == target.id }
                nav.tasks(TaskView.Today)
                if (task != null && task.completed == null && target.reschedule) {
                    nav.push(Page.FindTime(maxOf(target.day, state.today), task = task))
                } else if (task != null) nav.edit(task)
            }
            else -> {
                nav.schedule(target.day)
                state.plan.entries(target.day).find { it.id == target.id }?.let {
                    if (target.reschedule && it.open) nav.push(Page.FindTime(maxOf(target.day, state.today), entry = it))
                    else detail = it
                }
            }
        }
    }
    detail?.let { EntrySheet(it) { detail = null } }
    BackHandler(nav.page != null || nav.route.tab != Tab.Home) { nav.back() }

    val frame = nav.route.stack.lastOrNull()
    Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = { if (frame == null) BottomBar(nav) },
    ) { padding ->
        AnimatedContent<Any>(frame ?: nav.route.tab, Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "Page") { target ->
            when (target) {
                is Frame -> Saved(nav, target.key) {
                    CompositionLocalProvider(LocalFrameKey provides target.key) { PageContent(target.page) }
                }
                is Tab -> Saved(nav, target.name) {
                    when (target) {
                        Tab.Home -> HomeScreen()
                        Tab.Schedule -> ScheduleScreen()
                        Tab.Tasks -> TasksScreen()
                        Tab.Insights -> InsightsScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun Saved(nav: Navigation, key: String, content: @Composable () -> Unit) = nav.holder.SaveableStateProvider(key, content)

@Composable
private fun PageContent(page: Page) = when (page) {
    Page.SettingsPage -> SettingsScreen()
    Page.AssistantPage -> AssistantScreen()
    Page.Water -> WaterScreen()
    is Page.PlanTasks -> PlanTasksScreen(page.day)
    is Page.FindTime -> FindTimeScreen(page)
    is Page.MyTime -> MyTimeScreen(page.date)
    is Page.Add -> AddScreen(page.date)
    is Page.RoutineForm -> RoutineEditor(page.item, page.existing)
    is Page.EntryForm -> EntryEditor(page.item, page.existing)
    is Page.TaskForm -> TaskEditor(page.item, page.existing)
    is Page.Exceptions -> ExceptionsScreen(page.date)
}

@Composable
private fun BottomBar(nav: Navigation) {
    val state = LocalState.current
    val minSize = (10f / LocalDensity.current.fontScale.coerceAtLeast(1f)).sp
    Row(Modifier.fillMaxWidth().selectableGroup().background(Color(0xFF060F1C))
        .navigationBarsPadding().heightIn(min = 72.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tab.entries.forEachIndexed { index, tab ->
            if (index == 2) {
                Box(Modifier.size(62.dp).clip(CircleShape).background(Cyan.copy(.10f))
                    .border(1.dp, Cyan.copy(.46f), CircleShape)
                    .clickable(role = Role.Button) {
                        val date = if (nav.route.tab == Tab.Schedule) nav.route.day ?: state.today else state.today
                        nav.push(Page.Add(date))
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(50.dp).background(Brush.linearGradient(listOf(Color(0xFF90FBFF), Cyan, Color(0xFF24B1FE))),
                        CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Glyph.Plus, "Quick add", Modifier.size(29.dp), Night)
                    }
                }
            }
            val active = tab == nav.route.tab
            val ink = if (active) Cyan else Muted
            Column(Modifier.weight(1f).heightIn(min = 72.dp)
                .selectable(active, role = Role.Tab) { nav.select(tab) }
                .background(Brush.verticalGradient(listOf(if (active) Cyan.copy(.14f) else Color.Transparent, Color.Transparent))),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(36.dp).height(2.dp).background(if (active) Cyan else Color.Transparent))
                Spacer(Modifier.height(10.dp))
                Icon(tab.icon, tab.name, Modifier.size(23.dp), ink)
                Spacer(Modifier.height(5.dp))
                BasicText(tab.name, Modifier.padding(horizontal = 2.dp), maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = 12.sp, stepSize = .25.sp),
                    style = TextStyle(color = ink, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium))
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
