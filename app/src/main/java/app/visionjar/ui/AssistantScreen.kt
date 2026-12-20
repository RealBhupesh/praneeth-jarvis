package app.visionjar.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.visionjar.Chat
import app.visionjar.model.*
import java.util.Locale

private val suggestions = listOf(
    "Find 45 minutes tomorrow afternoon", "Plan my day", "What's my schedule today?", "What's my next activity?", "How much water have I consumed?",
    "How much free time do I have today?", "Show my weekly routine consistency", "Add gym at 8 PM",
    "Remind me to cook lunch tomorrow", "I couldn't complete my morning routine", "Move my unfinished tasks to tomorrow",
)

@Composable
fun AssistantScreen() {
    val vm = LocalVm.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val chat by vm.chat.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var speak by rememberSaveable { mutableStateOf(false) }
    var review by remember { mutableStateOf<Entry?>(null) }
    val list = rememberLazyListState()

    // Spoken replies are only used after a voice question, and the engine is released with the screen.
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status -> if (status == TextToSpeech.SUCCESS) tts = engine }
        onDispose { engine.shutdown() }
    }
    LaunchedEffect(chat.size) {
        if (chat.isNotEmpty()) list.animateScrollToItem(chat.size - 1)
        val last = chat.lastOrNull()
        if (speak && last != null && !last.fromUser) {
            tts?.speak(last.text.replace("•", ""), TextToSpeech.QUEUE_FLUSH, null, last.id)
            speak = false
        }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) {
            speak = true
            vm.ask(text)
        }
    }
    fun send() {
        if (input.isBlank()) return
        vm.ask(input)
        input = ""
    }
    val title = LocalState.current.settings.title

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp).heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Glyph.Back, "Back", onClick = nav::back)
            BadgeIcon(Glyph.Voice, Cyan, 38)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Heading("JARVIS", 25)
                Label("Offline assistant", Cyan)
            }
            Link("Clear", Muted) { vm.clearChat() }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(chat, key = { it.id }) { item ->
                Bubble(item) { proposal ->
                    when (proposal) {
                        is Proposal.Plan -> nav.push(Page.PlanTasks(proposal.day))
                        is Proposal.Review -> review = proposal.entry
                        is Proposal.Find -> nav.push(Page.FindTime(proposal.day, proposal.entry, proposal.task,
                            proposal.minutes, proposal.period, proposal.preferred))
                        is Proposal.Appointment -> nav.push(Page.EntryForm(proposal.entry))
                        is Proposal.NewTask -> nav.push(Page.TaskForm(proposal.todo))
                        else -> Unit
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in suggestions) AssistChip({ vm.ask(s) }, { Text(s, fontSize = 12.sp) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { if (it.length <= 300) input = it }, Modifier.weight(1f),
                    placeholder = { Text("Ask JARVIS…") }, singleLine = true, shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }))
                ActionIcon(Glyph.Mic, "Speak", Cyan) {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Yes, $title?")
                    try { voice.launch(intent) } catch (_: ActivityNotFoundException) {
                        vm.message("Voice input isn't available on this device. Typing works the same.")
                    }
                }
                ActionIcon(Glyph.Send, "Send", Cyan, true, ::send)
            }
        }
    }
    review?.let { EntrySheet(it) { review = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Bubble(item: Chat, open: (Proposal) -> Unit) {
    val vm = LocalVm.current
    val user = item.fromUser
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        Column(Modifier.widthIn(max = 320.dp)
            .background(if (user) Cyan.copy(.14f) else Panel, RoundedCornerShape(18.dp, 18.dp, if (user) 4.dp else 18.dp, if (user) 18.dp else 4.dp))
            .border(1.dp, if (user) Cyan.copy(.3f) else Line, RoundedCornerShape(18.dp, 18.dp, if (user) 4.dp else 18.dp, if (user) 18.dp else 4.dp))
            .padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!user) Label("JARVIS", Cyan)
            Body(item.text, Ice)
            val proposal = item.proposal
            if (proposal != null && !item.resolved) {
                if (proposal is Proposal.Preview) {
                    FilledTonalButton({ vm.dismissProposal(item); open(proposal) }) {
                        Text(when (proposal) {
                            is Proposal.Find -> "View free slots"
                            is Proposal.Plan -> "Preview plan"
                            is Proposal.Review -> "Review options"
                        })
                    }
                } else {
                    val ui = LocalState.current
                    val issue = ui.plan.draftIssue(proposal, ui.today, ui.minute, ui.now.zone)
                    if (issue != null && !item.text.contains(issue)) Body(issue, Amber)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (issue == null) Button({ vm.resolve(item, true) }) { Text("Confirm") }
                        else Button({ vm.dismissProposal(item); open(proposal) }) { Text("Review time") }
                        OutlinedButton({ vm.resolve(item, false) }) { Text("Cancel") }
                    }
                    if (issue == null && (proposal is Proposal.Appointment || proposal is Proposal.NewTask)) {
                        Link("Edit details or change time") {
                            vm.dismissProposal(item)
                            open(proposal)
                        }
                    }
                }
            }
        }
    }
}
