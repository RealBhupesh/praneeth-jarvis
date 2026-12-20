package app.visionjar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.model.*

private enum class Period { Today, Week, Month }

fun encouragement(percent: Int?) = when {
    percent == null -> "No mandatory activities in this period. Rest is part of the plan."
    percent >= 90 -> "Outstanding consistency. JARVIS is impressed."
    percent >= 70 -> "Strong and steady. Keep the rhythm going."
    percent >= 40 -> "Building momentum. Small wins add up."
    else -> "Every day is a fresh start. Pick one activity to nail tomorrow."
}

@Composable
fun InsightsScreen() {
    val state = LocalState.current
    val plan = state.plan
    val today = state.today
    var period by rememberSaveable { mutableStateOf(Period.Week) }
    val from = when (period) {
        Period.Today -> today
        Period.Week -> today.monday
        Period.Month -> today.date.withDayOfMonth(1).day
    }
    val summary = remember(plan, from, today) { plan.summary(from, today) }
    val score = summary.score
    // Streak of days at or above 80%, ignoring days with nothing mandatory.
    val streak = remember(plan, today) {
        var count = 0
        var day = today
        while (day > today - 365) {
            val s = plan.entries(day).score()
            if (s.total > 0) { if ((s.percent ?: 0) >= 80) count++ else if (day != today) break }
            day--
        }
        count
    }
    TabColumn {
        Heading("INSIGHTS", 30)
        Segments(Period.entries, period, { if (it == Period.Today) "Today" else "This ${it.name.lowercase()}" }) { period = it }

        Glass(glow = true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HudRing((score.percent ?: 0) / 100f, Modifier.size(120.dp)) {
                    Text(score.label(), color = Ice, fontFamily = Display, fontSize = 30.sp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label("Routine completion", Cyan)
                    Title(if (score.total == 0) "Nothing mandatory" else "${score.done} of ${score.total} done")
                    Body(encouragement(score.percent), Ice)
                }
            }
        }

        val days = when (period) {
            Period.Today -> (today - 6..today).toList()
            Period.Week -> (from..from + 6).toList()
            Period.Month -> (from until from + today.date.lengthOfMonth()).toList()
        }
        Glass {
            Label(if (period == Period.Today) "Last 7 days" else "Daily completion", Cyan)
            Bars(days.map { d -> if (d > today) null else plan.entries(d).score().percent?.let { it / 100f } },
                days.map { d -> when {
                    period == Period.Month -> if ((d - from) % 5 == 0L) d.date.dayOfMonth.toString() else ""
                    else -> d.label("EEE").take(2)
                } }, highlight = days.indexOf(today))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), padding = 14) { Stat("$streak", "Day streak ≥80%", Aqua) }
            Glass(Modifier.weight(1f).fillMaxHeight(), padding = 14) { Stat("${summary.tasksDone}", "Tasks completed", Amber) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            val water = summary.water
            val met = water.count { (d, v) -> v >= plan.goal(d) }
            Glass(Modifier.weight(1f).fillMaxHeight(), padding = 14) {
                Stat(ml(water.sumOf { it.second } / water.size.coerceAtLeast(1)), "Avg water / day", Blue)
                Body("$met of ${water.size} days on target")
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), padding = 14, accent = Lilac) {
                Stat(if (summary.personalMinutes == 0) "—" else duration(summary.personalMinutes), "MY TIME logged", Lilac)
                Body("Only when you choose to record it")
            }
        }

        if (summary.byRoutine.isNotEmpty()) {
            Section("Routine consistency")
            Glass {
                val month = remember(plan, today) {
                    (today - 29..today).flatMap { plan.entries(it) }.filter { it.step.kind == Kind.Mandatory }.groupBy { it.routineName ?: "One-time activities" }
                }
                val week = remember(plan, today) {
                    (today - 6..today).flatMap { plan.entries(it) }.filter { it.step.kind == Kind.Mandatory }.groupBy { it.routineName ?: "One-time activities" }
                }
                Row { Spacer(Modifier.weight(1f)); Label("7 days", modifier = Modifier.width(60.dp)); Label("30 days", modifier = Modifier.width(60.dp)) }
                for ((name, entries) in month.toList().sortedByDescending { it.second.size }) {
                    val monthScore = entries.score()
                    val weekScore = week[name].orEmpty().score()
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Title(name, Modifier.weight(1f), lines = 1)
                            Text(weekScore.label(), Modifier.width(60.dp), color = Ice, fontSize = 14.sp)
                            Text(monthScore.label(), Modifier.width(60.dp), color = Cyan, fontSize = 14.sp)
                        }
                        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(5.dp).background(Line, RoundedCornerShape(3.dp))) {
                            Box(Modifier.fillMaxWidth((monthScore.percent ?: 0) / 100f).fillMaxHeight().background(Cyan, RoundedCornerShape(3.dp)))
                        }
                    }
                }
            }
        }

        val skipped = summary.frequent(Status.Skipped)
        val postponed = summary.frequent(Status.Postponed)
        if (skipped.isNotEmpty() || postponed.isNotEmpty()) {
            Section("Worth a look")
            Glass(accent = Amber) {
                if (skipped.isNotEmpty()) {
                    Label("Often skipped", Coral)
                    for ((name, count) in skipped) Row { Body(name, Ice, Modifier.weight(1f)); Body("${count}×") }
                }
                if (postponed.isNotEmpty()) {
                    Label("Often postponed", Amber)
                    for ((name, count) in postponed) Row { Body(name, Ice, Modifier.weight(1f)); Body("${count}×") }
                }
                Body("If something keeps slipping, a different time may simply suit you better. Adjust the routine; no guilt required.")
            }
        }

        val leisure = plan.records.leisure.filter { it.day in from..today }
        if (leisure.isNotEmpty()) {
            Section("How you enjoyed MY TIME")
            Glass(accent = Lilac) {
                val total = leisure.sumOf { it.minutes }.toFloat()
                for ((title, minutes) in leisure.groupBy { it.title }.mapValues { e -> e.value.sumOf { it.minutes } }.toList().sortedByDescending { it.second }.take(6)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Body(title, Ice, Modifier.weight(1f)); Body(duration(minutes))
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Line, RoundedCornerShape(2.dp))) {
                        Box(Modifier.fillMaxWidth(minutes / total).fillMaxHeight().background(Lilac, RoundedCornerShape(2.dp)))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
