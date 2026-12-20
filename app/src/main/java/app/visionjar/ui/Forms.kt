package app.visionjar.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.visionjar.model.*
import java.time.LocalDate
import java.util.Calendar

@Composable
fun Field(
    value: String, label: String, modifier: Modifier = Modifier, multiline: Boolean = false,
    numeric: Boolean = false, limit: Int = if (multiline) 4000 else 200, change: (String) -> Unit,
) {
    OutlinedTextField(value, { new ->
        if (new.length <= limit && (!numeric || new.all { it in '0'..'9' })) change(new)
    }, modifier.fillMaxWidth(), singleLine = !multiline, maxLines = if (multiline) 5 else 1,
        label = { Text(label) }, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Muted.copy(.45f), unfocusedLabelColor = Muted))
}

@Composable
fun SwitchRow(title: String, checked: Boolean, detail: String = "", change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change).heightIn(min = 50.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Title(title)
            if (detail.isNotBlank()) Body(detail)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<T>, current: T, label: (T) -> String = { it.toString() }, select: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in options) {
            FilterChip(option == current, { select(option) }, label = { Text(label(option)) },
                shape = RoundedCornerShape(20.dp))
        }
    }
}

/** Equal access to each view on small phones, with taller labels at large font sizes. */
@Composable
fun <T> Segments(
    options: List<T>, current: T, label: (T) -> String = { it.toString() }, select: (T) -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val textStyle = LocalTextStyle.current.copy(fontSize = 13.sp, lineHeight = 17.sp,
        textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titles = options.map(label)
    val widths = remember(measurer, textStyle, titles, density) {
        with(density) {
            titles.map { title ->
                maxOf(48.dp.roundToPx(), measurer.measure(title, textStyle, maxLines = 1).size.width + 12.dp.roundToPx())
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().clip(shape)
        .background(Panel.copy(.78f)).border(1.dp, Line, shape).padding(3.dp)) {
        val crowded = constraints.maxWidth < widths.sum() + with(density) { 2.dp.roundToPx() } * (options.size - 1)
        val perRow = if (crowded && options.size == 4) 2 else options.size.coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in options.indices.chunked(perRow)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (index in row) {
                    val option = options[index]
                    val active = option == current
                    val cell = RoundedCornerShape(12.dp)
                    val weight = if (perRow < options.size) 1f else widths[index].toFloat()
                    Box(Modifier.weight(weight).heightIn(min = 42.dp).fillMaxHeight()
                        .clip(cell).selectable(active, role = Role.Tab) { select(option) }
                        .then(if (active) Modifier.background(Cyan.copy(.14f)).border(1.dp, Cyan.copy(.47f), cell)
                            else Modifier).padding(horizontal = 3.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
                        Text(titles[index], Modifier.fillMaxWidth(), color = if (active) Cyan else Muted, style = textStyle)
                    }
                }
            }
        }
    }
}

@Composable
fun Pick(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(Panel).clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(label)
            Title(value)
        }
        Icon(Glyph.Down, null, Modifier.size(16.dp), Muted)
    }
}

@Composable
fun <T> Select(label: String, options: List<T>, value: T, modifier: Modifier = Modifier,
               show: (T) -> String = { it.toString() }, change: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        Pick(label, show(value), Modifier.fillMaxWidth()) { expanded = true }
        DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 320.dp)) {
            options.forEach { option ->
                DropdownMenuItem({ Text(show(option)) }, onClick = { expanded = false; change(option) })
            }
        }
    }
}

@Composable
fun Category(value: String, change: (String) -> Unit) {
    val vm = LocalVm.current
    var custom by rememberSaveable { mutableStateOf(false) }
    val options = (LocalState.current.categories + value).distinct()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Select("Category", options, value, Modifier.weight(1f), change = change)
        ActionIcon(Glyph.Plus, "Create category", Cyan) { custom = true }
    }
    if (custom) InputDialog("New category", "Name", dismiss = { custom = false }) { text ->
        vm.configure { it.copy(customCategories = (it.customCategories + text).distinct()) }
        change(text)
    }
}

@Composable
fun Reminder(minutes: Int?, change: (Int?) -> Unit) {
    val state = LocalState.current
    val nav = LocalNav.current
    Select("Reminder", listOf(null, 0, 5, 10, 15, 30, 60, 120, 1440), minutes,
        show = { when (it) { null -> "Off"; 0 -> "On time"; else -> "${duration(it)} before" } }, change = change)
    if (minutes != null && !state.settings.notifications) {
        Link("Enable notifications in Settings", Amber) { nav.push(Page.SettingsPage) }
    }
}

@Composable
fun DateField(value: Long, label: String = "Date", change: (Long) -> Unit) {
    Pick(label, value.label("EEEE, MMM d, yyyy"), Modifier.fillMaxWidth(), datePicker(value, change = change))
}

@Composable
fun datePicker(value: Long, earliest: Long = 0, change: (Long) -> Unit): () -> Unit {
    val context = LocalContext.current
    val date = value.date
    return {
        DatePickerDialog(context, { _, y, m, d -> change(LocalDate.of(y, m + 1, d).day) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            val first = earliest.date
            datePicker.minDate = Calendar.getInstance().apply {
                clear()
                set(first.year, first.monthValue - 1, first.dayOfMonth)
            }.timeInMillis
            datePicker.maxDate = Calendar.getInstance().apply { set(2100, 11, 31) }.timeInMillis
        }.show()
    }
}

@Composable
fun TimeField(label: String, time: Int, modifier: Modifier = Modifier, change: (Int) -> Unit) {
    val context = LocalContext.current
    Pick(label, clock(time), modifier) {
        TimePickerDialog(context, { _, h, m -> change(h * 60 + m) }, time / 60, time % 60, DateFormat.is24HourFormat(context)).show()
    }
}

@Composable
fun Confirm(title: String, detail: String, action: String, dismiss: () -> Unit,
            destructive: Boolean = false, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Heading(title) }, text = { Body(detail) },
        confirmButton = { Link(action, if (destructive) Coral else Cyan) { dismiss(); confirm() } },
        dismissButton = { Link("Cancel", Muted, dismiss) })
}

@Composable
fun InputDialog(title: String, label: String, initial: String = "", range: IntRange? = null,
                dismiss: () -> Unit, submit: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    val valid = if (range != null) value.toIntOrNull()?.let { it in range } == true else value.isNotBlank()
    AlertDialog(onDismissRequest = dismiss, title = { Heading(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(value, label, numeric = range != null) { value = it }
                if (!valid && range != null) Body("Enter a value from ${range.first} to ${range.last}.", Amber)
            }
        },
        confirmButton = { TextButton({ submit(value.trim()); dismiss() }, enabled = valid) { Text("Save") } },
        dismissButton = { Link("Cancel", Muted, dismiss) })
}

@Composable
fun PageColumn(
    title: String, action: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    PageLayout(title, action, footer) { modifier ->
        Column(modifier.verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            content()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun PageLayout(
    title: String, action: @Composable () -> Unit = {}, footer: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp).heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Glyph.Back, "Back", onClick = nav::back)
            Heading(title, 25, modifier = Modifier.weight(1f))
            action()
        }
        content(Modifier.weight(1f).fillMaxWidth())
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) { footer() }
    }
}

@Composable
fun TabTitle(text: String, icon: ImageVector = Glyph.Plus, action: String = "Add", click: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Heading(text.uppercase(), 30, modifier = Modifier.weight(1f))
        ActionIcon(icon, action, Cyan, true, click)
    }
}

@Composable
fun TabColumn(compact: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp, if (compact) 6.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 13.dp), content = content)
}
