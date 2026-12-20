package app.visionjar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.visionjar.model.*

@Composable
fun Onboarding() {
    val vm = LocalVm.current
    val saving by vm.settingUp.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var title by rememberSaveable { mutableStateOf("Sir") }
    var picked by rememberSaveable { mutableStateOf(setOf(Templates.officeDay.name, Templates.weekend.name)) }
    var samples by rememberSaveable { mutableStateOf(false) }
    var goal by rememberSaveable { mutableIntStateOf(2500) }
    var notify by rememberSaveable { mutableStateOf(false) }
    val enable = rememberNotificationSwitch { notify = it }
    val last = 3
    val compact = LocalWindowInfo.current.containerSize.height < with(LocalDensity.current) { 730.dp.toPx() }
    BackHandler(page > 0) { if (!saving) page-- }
    fun select(template: Templates.Template) {
        if (samples) {
            samples = false
            picked = setOf(template.name)
        } else if (template.name in picked) {
            picked = picked - template.name
        } else {
            // Starter templates sharing a weekday would otherwise double-book the first day.
            val clash = Templates.all.filter { it.days and template.days != 0 }.map { it.name }
            picked = (picked - clash.toSet()) + template.name
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0..last) Box(Modifier.weight(1f).height(3.dp).background(if (i <= page) Cyan else Line, CircleShape))
        }
        AnimatedContent(page, Modifier.weight(1f), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "Onboarding") { step ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = if (compact) 14.dp else 26.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp, Alignment.CenterVertically)) {
                when (step) {
                    0 -> {
                        Box(Modifier.fillMaxWidth().gridGlow(), contentAlignment = Alignment.Center) {
                            HudRing(.72f, Modifier.size(if (compact) 146.dp else 220.dp)) {
                                VisionMark(Modifier.fillMaxWidth(.39f))
                            }
                        }
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Wordmark(large = true)
                            Text("Your routine. Your responsibilities. Your time.", color = Cyan,
                                fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
                        }
                        Text("Plan once and wake up to your daily schedule. Track tasks and water, and keep your free time yours.",
                            Modifier.fillMaxWidth(), color = Muted, fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                        Field(title, "How should JARVIS address you?", limit = 40) { title = it }
                    }
                    1 -> {
                        Heading("Pick starter routines", 30)
                        Body("Choose one plan per day. Selecting another for the same days replaces the first. You can edit them later.")
                        for (template in Templates.all.dropLast(1)) {
                            val on = template.name in picked && !samples
                            Glass(glow = on, padding = 10, onClick = { select(template) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Title(template.name)
                                        Body("${daysLabel(template.days)} · ${template.steps.size} activities")
                                    }
                                    Tick(on, label = template.name) { select(template) }
                                }
                            }
                        }
                        Glass(accent = Lilac, glow = samples, padding = 12, onClick = { samples = !samples }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Title("Explore with sample data")
                                    Body("Demo routines, tasks and history. Remove it anytime in Settings.")
                                }
                                Tick(samples, Lilac, label = "Sample data") { samples = !samples }
                            }
                        }
                    }
                    2 -> {
                        Heading("Daily water target", 30)
                        Body("A simple goal you can change anytime.")
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            HudRing(goal / 4000f, Modifier.size(180.dp), Blue) {
                                Text(ml(goal), color = Ice, fontFamily = Display, fontSize = 28.sp)
                            }
                        }
                        Choices(listOf(1500, 2000, 2500, 3000, 3500), goal, { "${it / 1000.0} L" }) { goal = it }
                    }
                    else -> {
                        Heading("Reminders", 30)
                        Body("Enable activity and task reminders now, or set them up later in Settings.")
                        Glass {
                            SwitchRow("Enable notifications", notify) { on -> if (on) enable() else notify = false }
                        }
                        Glass(glow = true) {
                            Label("Your setup", Cyan)
                            Title(if (samples) "Removable sample data" else picked.joinToString("  +  ").ifBlank { "Start with a clear schedule" })
                            Body("${ml(goal)} daily water target")
                            Body("You can change these settings anytime.")
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (page > 0 && !saving) ActionIcon(Glyph.Back, "Back", Muted) { page-- }
            val action = when {
                saving -> "Preparing your schedule…"
                page == last -> "Enter command centre"
                else -> "Continue"
            }
            Primary(action, Modifier.weight(1f), enabled = !saving && (page != 0 || title.isNotBlank())) {
                if (page < last) page++
                else vm.finishOnboarding(title.trim(), if (samples) emptyList() else Templates.all.filter { it.name in picked },
                    goal, samples, notify)
            }
        }
    }
}
