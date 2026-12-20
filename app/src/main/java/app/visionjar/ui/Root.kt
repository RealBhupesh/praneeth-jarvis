package app.visionjar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.visionjar.VisionViewModel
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
        vm.messages.collect { text ->
            snackbar.currentSnackbarData?.dismiss()
            scope.launch { snackbar.showSnackbar(text) }
        }
    }
    MaterialTheme(colorScheme = Palette) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A1520), Night, Night)))) {
            val current = state
            if (current == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HudRing(.25f, Modifier.size(120.dp)) { Text("V", color = Cyan, fontFamily = Display, fontSize = 40.sp) }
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
    // Notification taps land on the related item.
    LaunchedEffect(destination) {
        val target = destination ?: return@LaunchedEffect
        vm.destination.value = null
        when (target.channel) {
            "Water" -> { nav.select(Tab.Home); nav.push(Page.Water) }
            "Tasks" -> {
                val task = state.plan.tasks(target.day).find { it.id == target.id } ?: state.tasks.find { it.id == target.id }
                if (task != null) { nav.select(Tab.Tasks); nav.edit(task) } else nav.tasks(TaskView.Today)
            }
            else -> nav.schedule(target.day)
        }
    }
    BackHandler(nav.page != null || nav.route.tab != Tab.Home) { nav.back() }

    val frame = nav.route.stack.lastOrNull()
    Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = { if (frame == null) BottomBar(nav) },
        floatingActionButton = {
            if (frame == null && nav.route.tab != Tab.Insights) FloatingActionButton(
                { nav.push(Page.Add(if (nav.route.tab == Tab.Schedule) nav.route.day ?: state.today else state.today)) },
                containerColor = Cyan, contentColor = Night) { Icon(Glyph.Plus, "Quick add", Modifier.size(26.dp)) }
        }) { padding ->
        AnimatedContent<Any>(frame ?: nav.route.tab, Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "Page") { target ->
            when (target) {
                is Frame -> Saved(nav, target.key) { PageContent(target.page) }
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
    is Page.MyTime -> MyTimeScreen(page.date)
    is Page.Add -> AddScreen(page.date)
    is Page.RoutineForm -> RoutineEditor(page.item, page.existing)
    is Page.EntryForm -> EntryEditor(page.item, page.existing)
    is Page.TaskForm -> TaskEditor(page.item, page.existing)
    is Page.Exceptions -> ExceptionsScreen(page.date)
}

@Composable
private fun BottomBar(nav: Navigation) {
    NavigationBar(containerColor = Color(0xF00A131C), tonalElevation = 0.dp) {
        for (tab in Tab.entries) {
            val selected = nav.route.tab == tab
            NavigationBarItem(selected, { nav.select(tab) },
                icon = { Icon(tab.icon, tab.name, Modifier.size(24.dp)) },
                label = { Text(tab.name.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = Cyan, selectedTextColor = Cyan,
                    indicatorColor = Cyan.copy(.12f), unselectedIconColor = Muted, unselectedTextColor = Muted))
        }
    }
}
