package app.visionjar.ui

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*

@Composable
fun Onboarding() {
    val vm = LocalVm.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    var title by rememberSaveable { mutableStateOf("Sir") }
    var picked by rememberSaveable { mutableStateOf(setOf(Templates.officeDay.name, Templates.weekend.name)) }
    var samples by rememberSaveable { mutableStateOf(false) }
    var goal by rememberSaveable { mutableIntStateOf(2500) }
    var notify by rememberSaveable { mutableStateOf(false) }
    val enable = rememberNotificationSwitch { notify = it }
    val last = 3

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(22.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0..last) Box(Modifier.weight(1f).height(3.dp).background(if (i <= page) Cyan else Line, CircleShape))
        }
        AnimatedContent(page, Modifier.weight(1f), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "Onboarding") { step ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (step) {
                    0 -> {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            HudRing(.72f, Modifier.size(200.dp)) {
                                Text("V", color = Cyan, fontFamily = Display, fontSize = 72.sp)
                            }
                        }
                        Heading("VISIONJAR", 40, modifier = Modifier.fillMaxWidth())
                        Label("Your Routine. Your Responsibilities. Your Time.", Cyan)
                        Body("Create your routine once. JARVIS prepares your checklist every day, tracks your consistency, " +
                            "manages tasks and water, and protects your free time.")
                        Field(title, "How should JARVIS address you?") { title = it }
                    }
                    1 -> {
                        Heading("Pick starter routines", 30)
                        Body("They become your own routines: rename, retime or remove anything later.")
                        for (template in Templates.all.dropLast(1)) {
                            val on = template.name in picked && !samples
                            Glass(glow = on, padding = 12, onClick = {
                                samples = false
                                picked = if (template.name in picked) picked - template.name else picked + template.name
                            }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Title(template.name)
                                        Body("${daysLabel(template.days)} · ${template.steps.size} activities")
                                    }
                                    Tick(on) {
                                        samples = false
                                        picked = if (template.name in picked) picked - template.name else picked + template.name
                                    }
                                }
                            }
                        }
                        Glass(accent = Lilac, glow = samples, padding = 12, onClick = { samples = !samples }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Title("Explore with sample data")
                                    Body("Demo routines, tasks and history. Remove it anytime in Settings.")
                                }
                                Tick(samples, Lilac) { samples = !samples }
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
                        Body("Get notified before routine activities, deadlines and, if you like, water breaks. " +
                            "Only what you set a reminder for. You can change this anytime.")
                        Glass {
                            SwitchRow("Enable notifications", notify) { on -> if (on) enable() else notify = false }
                        }
                        Body("You're all set, ${title.ifBlank { "Sir" }}. JARVIS is ready.", Cyan)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) Link("Back", Muted) { page-- }
            Spacer(Modifier.weight(1f))
            Primary(if (page == last) "Enter command centre" else "Continue", Modifier.width(230.dp),
                enabled = page != 0 || title.isNotBlank()) {
                if (page < last) page++
                else vm.finishOnboarding(title.trim(), if (samples) emptyList() else Templates.all.filter { it.name in picked },
                    goal, samples, notify)
            }
        }
        Text("Inspired by JARVIS. Designed for real life.", Modifier.fillMaxWidth().padding(top = 8.dp), color = Muted,
            fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}
