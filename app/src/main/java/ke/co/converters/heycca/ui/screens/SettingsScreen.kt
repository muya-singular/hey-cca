package ke.co.converters.heycca.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ke.co.converters.heycca.data.memory.UserMemory
import ke.co.converters.heycca.data.settings.AssistantSettings
import ke.co.converters.heycca.shizuku.ShizukuState
import ke.co.converters.heycca.voice.WakePhrase
import ke.co.converters.heycca.voice.WakeSensitivity
import java.util.Locale

/** A permission or special access, whether it is on, and how to change it. */
data class Access(val title: String, val reason: String, val granted: Boolean, val request: () -> Unit)

class SettingsActions(
    val update: ((AssistantSettings) -> AssistantSettings) -> Unit,
    val updateWake: ((AssistantSettings) -> AssistantSettings) -> Unit,
    val saveKey: (String?) -> Unit,
    val connectShizuku: () -> Unit,
    val openShizuku: () -> Unit,
    val releaseOwner: () -> Unit,
    val openDeveloperOptions: () -> Unit,
    val startPairing: () -> Unit,
    val forgetPairing: () -> Unit,
    val clearHistory: () -> Unit,
    val forgetMemory: () -> Unit,
)

@Composable
fun SettingsScreen(
    settings: AssistantSettings,
    voices: List<String>,
    shizuku: ShizukuState,
    isOwner: Boolean,
    isPaired: Boolean,
    memory: UserMemory,
    diagnostics: List<Pair<String, String>>,
    access: List<Access>,
    actions: SettingsActions,
    onBack: () -> Unit,
) = Column(Modifier.fillMaxSize()) {
    ScreenHeader("Settings", onBack)
    Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Section("Phone restart") {
            if (isOwner) {
                var confirming by remember { mutableStateOf(false) }
                Text("Ready without Shizuku", style = MaterialTheme.typography.bodyLarge)
                Note("Hey P is this phone's device owner, so restarting needs neither Shizuku nor Wi-Fi.")
                OutlinedButton({ confirming = true }) { Text("Stop being device owner") }
                if (confirming) AlertDialog(
                    onDismissRequest = { confirming = false },
                    title = { Text("Stop being device owner?") },
                    text = { Text("Restarting will need Shizuku again. Turning this back on means removing every account from the phone first.") },
                    confirmButton = { TextButton({ confirming = false; actions.releaseOwner() }) { Text("Stop") } },
                    dismissButton = { TextButton({ confirming = false }) { Text("Keep") } },
                )
                return@Section
            }
            if (isPaired) {
                Text("Ready without Shizuku", style = MaterialTheme.typography.bodyLarge)
                Note(
                    "When you ask for a restart, P connects to this phone's own Wireless debugging. The phone must be on Wi-Fi " +
                        "you have allowed. If P has to switch Wireless debugging on, it switches it off again after the restart."
                )
                OutlinedButton(actions.forgetPairing) { Text("Remove pairing") }
            } else {
                Text("Restart without Shizuku", style = MaterialTheme.typography.bodyLarge)
                Note("1. Connect to your home Wi-Fi and tap Start setup.")
                Note("2. In Wireless debugging, tap Pair device with pairing code. Leave the code window open.")
                Note("3. Pull down the notifications, tap Enter code under Hey P, and type the 6 digits.")
                Button(actions.startPairing) { Text("Start setup") }
            }
            Text("Shizuku: ${shizuku.label()}", Modifier.padding(top = 8.dp))
            diagnostics.forEach { (name, value) ->
                Row(Modifier.fillMaxWidth()) {
                    Note(name, Modifier.weight(1f))
                    Note(value)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shizuku == ShizukuState.NEEDS_PERMISSION) Button(actions.connectShizuku) { Text("Allow restart") }
                OutlinedButton(actions.openShizuku) { Text("Open Shizuku") }
            }
            if (shizuku == ShizukuState.NOT_RUNNING) {
                Note(
                    "Without root, Android stops Shizuku every time the phone restarts. Connect to your trusted Wi-Fi, " +
                        "then start Shizuku. If it won't start, turn Wireless debugging off and on once."
                )
                TextButton(actions.openDeveloperOptions) { Text("Open Developer options") }
            }
        }

        Section("Wake phrase") {
            WakePhrase.entries.forEach { phrase ->
                Choice(phrase.label, phrase.note, phrase == settings.wakePhrase) { actions.updateWake { it.copy(wakePhrase = phrase) } }
            }
            Text("Sensitivity", Modifier.padding(top = 8.dp))
            val notes = mapOf(
                WakeSensitivity.STRICT to "Fewest accidental activations",
                WakeSensitivity.BALANCED to "Recommended",
                WakeSensitivity.SENSITIVE to "Hears you more often, with more accidents",
            )
            WakeSensitivity.entries.forEach { level ->
                Choice(
                    level.name.lowercase().replaceFirstChar(Char::uppercase), notes.getValue(level), level == settings.wakeSensitivity,
                ) { actions.updateWake { it.copy(wakeSensitivity = level) } }
            }
            Toggle("Keep the conversation going", "P listens again after each answer until you say “that’s all” or go quiet", settings.keepTalking) { on ->
                actions.update { it.copy(keepTalking = on) }
            }
            Toggle(
                "Listen through Bluetooth earbuds",
                "Uses their microphone while they're connected and no music is playing. Drains earbuds faster. Android 12 or later",
                settings.useEarbuds,
            ) { on -> actions.updateWake { it.copy(useEarbuds = on) } }
            Note("Say the phrase. P answers “Yes?” and beeps, then give your command.")
        }

        Section("Voice") {
            Text("Language you speak")
            listOf("en-US" to "English (US)", "en-GB" to "English (UK)", "en-KE" to "English (Kenya)").forEach { (tag, label) ->
                Choice(label, null, settings.language == tag) { actions.update { it.copy(language = tag) } }
            }
            var rate by remember(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
            Text("Speaking speed: ${String.format(Locale.US, "%.1f", rate)}×", Modifier.padding(top = 8.dp))
            Slider(rate, { rate = it }, valueRange = 0.5f..2f, onValueChangeFinished = { actions.update { it.copy(speechRate = rate) } })
            if (voices.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }
                TextButton({ expanded = !expanded }) { Text("P's voice: ${settings.voice ?: "Phone default"}") }
                if (expanded) {
                    Choice("Phone default", null, settings.voice == null) { actions.update { it.copy(voice = null) } }
                    voices.forEach { voice -> Choice(voice, null, settings.voice == voice) { actions.update { it.copy(voice = voice) } } }
                }
            }
        }

        Section("OpenAI") {
            Note(
                "Used only for questions and commands P can't handle on the phone. The text of what you said, and up to " +
                    "ten recent questions and answers, goes to OpenAI. What you asked P to remember goes too. Audio, contacts and messages are never sent."
            )
            var key by remember { mutableStateOf("") }
            OutlinedTextField(
                key, { key = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (settings.hasOpenAiKey) "Replace saved API key" else "API key") },
                visualTransformation = PasswordVisualTransformation(),
            )
            var model by remember(settings.openAiModel) { mutableStateOf(settings.openAiModel) }
            OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Model") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    {
                        if (key.isNotBlank()) actions.saveKey(key)
                        key = ""
                        actions.update { it.copy(openAiModel = model.trim().ifEmpty { AssistantSettings.DEFAULT_MODEL }) }
                    },
                    enabled = key.isNotBlank() || model != settings.openAiModel,
                ) { Text("Save") }
                if (settings.hasOpenAiKey) OutlinedButton({ actions.saveKey(null) }) { Text("Remove key") }
            }
        }

        Section("Access") {
            access.forEach { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(item.title)
                        Note(item.reason)
                    }
                    if (item.granted) Text("On", color = MaterialTheme.colorScheme.primary) else OutlinedButton(item.request) { Text("Turn on") }
                }
            }
            Note(
                "On Xiaomi phones, also open App info for Hey P, turn on Background autostart, set Battery saver to No " +
                    "restrictions, and under Other permissions allow showing on the lock screen and opening new windows while " +
                    "running in the background."
            )
        }

        Section("What P remembers") {
            Text(memory.describe())
            Note("Kept on this phone. When P uses OpenAI, it sends these too, so answers fit you.")
            if (!memory.isEmpty) OutlinedButton(actions.forgetMemory) { Text("Forget everything") }
        }

        Section("Privacy") {
            Toggle("Save command history", "Kept only on this phone", settings.saveHistory) { on -> actions.update { it.copy(saveHistory = on) } }
            Note(
                "The wake phrase is detected on this phone and that audio is never saved or sent. After the beep, your phone's " +
                    "speech service, usually Google's, turns your command into text and may use the internet."
            )
            OutlinedButton(actions.clearHistory) { Text("Clear history") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
        )
        content()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Choice(title: String, note: String?, selected: Boolean, onSelect: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(selected, null)
    Column(Modifier.padding(start = 12.dp)) {
        Text(title)
        if (note != null) Note(note)
    }
}

@Composable
private fun Toggle(title: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title)
        Note(note)
    }
    Switch(on, null)
}
