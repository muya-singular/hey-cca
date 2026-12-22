package ke.co.converters.heycca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ke.co.converters.heycca.R
import ke.co.converters.heycca.assistant.AssistantUiState
import ke.co.converters.heycca.assistant.Phase
import ke.co.converters.heycca.shizuku.ShizukuState
import ke.co.converters.heycca.ui.components.VoiceOrb
import ke.co.converters.heycca.ui.theme.Good
import ke.co.converters.heycca.ui.theme.Warning
import ke.co.converters.heycca.voice.WakeStatus

fun ShizukuState.label() = when (this) {
    ShizukuState.NOT_INSTALLED -> "Shizuku isn't installed"
    ShizukuState.NOT_RUNNING -> "Shizuku isn't running"
    ShizukuState.UNSUPPORTED -> "Shizuku is too old"
    ShizukuState.NEEDS_PERMISSION -> "Tap to allow in Shizuku"
    ShizukuState.DENIED -> "Denied in Shizuku"
    ShizukuState.READY -> "Ready"
}

fun WakeStatus.label() = when (this) {
    WakeStatus.Off -> "Off"
    WakeStatus.Starting -> "Starting…"
    WakeStatus.Listening -> "Listening on this phone only"
    WakeStatus.Paused -> "Paused while you talk to P"
    is WakeStatus.Retrying -> "Microphone busy, trying again"
    is WakeStatus.Failed -> "Stopped: $reason"
}

@Composable
fun HomeScreen(
    state: AssistantUiState,
    shizuku: ShizukuState,
    worksWithoutShizuku: Boolean,
    isAssistant: Boolean,
    wake: WakeStatus,
    wakePhrase: String,
    battery: Int,
    network: String?,
    onMicrophone: () -> Unit,
    onText: (String) -> Unit,
    onShizuku: () -> Unit,
    onWakeToggle: (Boolean) -> Unit,
    onAssistantSetup: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    val screenHeight = maxHeight
    Column(
        Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()).heightIn(min = screenHeight)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.tagline), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onHistory) { Icon(painterResource(R.drawable.ic_history), "Command history") }
            IconButton(onSettings) { Icon(painterResource(R.drawable.ic_settings), "Settings") }
        }

        Column(Modifier.padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            VoiceOrb(state.phase, state.level, if (screenHeight < 640.dp) 190.dp else 250.dp, onMicrophone)
            Spacer(Modifier.height(12.dp))
            Text(
                when (state.phase) {
                    Phase.IDLE -> "Tap to speak"
                    Phase.LISTENING -> "Listening…"
                    Phase.PROCESSING -> "Thinking…"
                    Phase.EXECUTING -> "Working on it…"
                    Phase.SPEAKING -> "P is speaking"
                    Phase.ERROR -> "That didn't work"
                    Phase.UNAVAILABLE -> "Speech recognition is unavailable"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            if (state.command.isNotEmpty()) {
                Text(
                    "“${state.command}”", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                state.response, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                textAlign = if (state.response.length > 160) TextAlign.Start else TextAlign.Center,
                style = if (state.response.length > 160) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
            )
            if (state.links.isNotEmpty()) {
                val browser = LocalUriHandler.current
                Spacer(Modifier.height(12.dp))
                state.links.forEachIndexed { index, link ->
                    Text(
                        "${index + 1}. ${link.title}",
                        Modifier.fillMaxWidth().clickable(onClickLabel = "Open website") {
                            try {
                                browser.openUri(link.url)
                            } catch (_: IllegalArgumentException) {
                            }
                        }.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val focus = LocalFocusManager.current
            var typed by rememberSaveable { mutableStateOf("") }
            fun send() {
                onText(typed)
                typed = ""
                focus.clearFocus()
            }
            OutlinedTextField(
                typed, { typed = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Or type: open WhatsApp") }, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
            )
            Column(Modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onShizuku).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dot(if (worksWithoutShizuku || shizuku == ShizukuState.READY) Good else Warning)
                    Text("Phone restart", Modifier.padding(start = 12.dp).weight(1f))
                    Text(if (worksWithoutShizuku) "Ready without Shizuku" else shizuku.label(), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (wake is WakeStatus.Listening) Good else MaterialTheme.colorScheme.outline)
                    Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                        Text("“$wakePhrase”")
                        Text(wake.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(wake !is WakeStatus.Off && wake !is WakeStatus.Failed, onWakeToggle)
                }
                if (!isAssistant) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable(onClick = onAssistantSetup).padding(16.dp)) {
                        Text("Listen again after a restart", Modifier.weight(1f))
                        Text("Set up", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Text(
                "Battery $battery%  ·  ${network ?: "Offline"}", Modifier.fillMaxWidth().padding(bottom = 8.dp),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(9.dp).clip(CircleShape).background(color))
