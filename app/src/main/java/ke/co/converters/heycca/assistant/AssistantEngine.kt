package ke.co.converters.heycca.assistant

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.util.Log
import ke.co.converters.heycca.data.history.HistoryEntry
import ke.co.converters.heycca.data.history.HistoryRepository
import ke.co.converters.heycca.data.memory.MemoryRepository
import ke.co.converters.heycca.data.settings.AssistantSettings
import ke.co.converters.heycca.data.settings.SettingsRepository
import ke.co.converters.heycca.device.ActionResult
import ke.co.converters.heycca.device.Link
import ke.co.converters.heycca.voice.AudioRouter
import ke.co.converters.heycca.voice.SpeechRecognitionManager
import ke.co.converters.heycca.voice.SpeechResult
import ke.co.converters.heycca.voice.TextToSpeechManager
import ke.co.converters.heycca.voice.WakeWordManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** P's own song, for when no OpenAI key is saved. */
private const val HOUSE_SONG = "I live in your pocket, I wake when you call,\nI open your apps and I answer them all.\n" +
    "Say hi in the morning, say bye late at night,\nI'll be here beside you, all charged up and bright.\n" +
    "La la, little phone, with a voice of my own,\nWith me in your hand you are never alone!"

enum class Phase { IDLE, LISTENING, PROCESSING, EXECUTING, SPEAKING, ERROR, UNAVAILABLE }

data class AssistantUiState(
    val phase: Phase = Phase.IDLE,
    val command: String = "",
    val response: String = GREETING,
    val level: Float = 0f,
    val links: List<Link> = emptyList(),
)

/** One conversation turn at a time, shared by the screen and the wake-word service. Main thread only. */
class AssistantEngine(
    private val scope: CoroutineScope,
    private val speech: SpeechRecognitionManager,
    private val tts: TextToSpeechManager,
    private val wakeWord: WakeWordManager,
    private val router: CommandRouter,
    private val ai: AiInterpreter,
    private val settings: SettingsRepository,
    private val history: HistoryRepository,
    private val country: () -> String,
    private val memory: MemoryRepository,
    private val audio: AudioRouter,
) {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()
    private var turn: Job? = null
    private val recent = ArrayDeque<Exchange>()
    private var lastExchange = 0L

    /** P answers first, so the user knows it heard its name without looking at the phone. */
    fun onWakeWord() = startTurn {
        val name = memory.memory.first().name?.substringBefore(' ')
        say(if (name == null) "Yes?" else "Yes, $name?", settings.flow.first(), succeeded = true)
        listenAndHandle()
    }

    /** The microphone button: starts a turn, finishes a recording, or interrupts P. */
    fun onMicrophoneButton() {
        when (_state.value.phase) {
            Phase.LISTENING -> speech.finish()
            Phase.PROCESSING, Phase.EXECUTING -> Unit
            Phase.SPEAKING -> {
                tts.stop()
                turn?.cancel()
            }
            else -> startTurn { listenAndHandle() }
        }
    }

    /** Drops an old "Shizuku isn't running" message once restarting works. */
    fun onRestartAvailable() {
        if (_state.value.phase == Phase.ERROR) _state.value = AssistantUiState(response = "Phone restart is ready.")
    }

    /** A typed command interrupts P while it is listening or speaking, instead of being lost. */
    fun submitText(text: String) {
        if (text.isBlank()) return
        scope.launch {
            if (_state.value.phase == Phase.LISTENING || _state.value.phase == Phase.SPEAKING) {
                tts.stop()
                turn?.cancelAndJoin()
            }
            Log.i("HeyP", "Typed command, starting: ${turn?.isActive != true}")
            startTurn { handle(listOf(text.trim())) }
        }
    }

    fun greetOnce() = scope.launch {
        if (!settings.flow.first().greeted) {
            settings.update { it.copy(greeted = true) }
            startTurn { say(GREETING, settings.flow.first(), succeeded = true) }
        }
    }

    private fun startTurn(block: suspend () -> Unit) {
        if (turn?.isActive == true) return
        turn = scope.launch {
            try {
                wakeWord.pauseAndReleaseMicrophone()
                audio.pauseMusic()
                block()
            } catch (e: CancellationException) {
                _state.update { it.copy(phase = Phase.IDLE, level = 0f) }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(phase = Phase.ERROR, response = "Something went wrong: ${e.message}", level = 0f) }
            } finally {
                audio.usePhone()
                audio.letMusicPlay()
                wakeWord.resume()
            }
        }
    }

    /** Listens and answers, again and again, until the user is finished. */
    private suspend fun listenAndHandle() {
        var silences = 0
        while (true) {
            val current = settings.flow.first()
            _state.update { AssistantUiState(Phase.LISTENING, response = it.response, links = it.links) }
            if (current.useEarbuds) audio.useEarbuds()
            val result = speech.listen(
                language = current.language,
                onReady = ::readyTone,
                onPartial = { partial -> _state.update { it.copy(command = partial) } },
                onLevel = { level -> _state.update { it.copy(level = level) } },
            )
            when (result) {
                is SpeechResult.Heard -> {
                    silences = 0
                    val finished = handle(result.alternatives)
                    if (finished || !current.keepTalking) return
                }
                SpeechResult.Nothing -> {
                    // One quiet moment is thinking time. Two means the conversation is over.
                    if (++silences >= 2 || !current.keepTalking) {
                        // A search answer stays on screen so the user can read it and open the links.
                        _state.update {
                            if (it.links.isNotEmpty()) it.copy(phase = Phase.IDLE, level = 0f)
                            else AssistantUiState(response = "Say “${current.wakePhrase.label}” when you need me.")
                        }
                        return
                    }
                }
                is SpeechResult.Failed -> {
                    val phase = if (speech.isAvailable()) Phase.ERROR else Phase.UNAVAILABLE
                    say(result.message, current, succeeded = false, failedPhase = phase)
                    return
                }
            }
        }
    }

    /** Returns true when the conversation should end after this command. */
    private suspend fun handle(alternatives: List<String>): Boolean {
        val current = settings.flow.first()
        val local = IntentParser.parseAlternatives(alternatives)
        val heard = local?.first ?: alternatives.first()
        _state.value = AssistantUiState(Phase.PROCESSING, heard, "")

        val command = local?.second ?: when (val answer = askAi(heard, current)) {
            is AiResult.Understood -> answer.command
            is AiResult.Failed -> {
                record(heard, answer.message, succeeded = false, current)
                say(answer.message, current, succeeded = false)
                return true
            }
        }

        _state.update { it.copy(phase = Phase.EXECUTING) }
        if (command is AssistantCommand.Sing) {
            sing(command, heard, current)
            return false
        }
        // Give the speaker back first, or the music would start and pause again at once.
        if (command.controlsMusic()) audio.letMusicPlay()
        val result = (command as? AssistantCommand.SearchWeb)?.let { search(it.query, current) } ?: router.run(command)
        record(heard, result.message, result.succeeded, current)
        remember(Exchange(heard, result.spoken))
        _state.update { it.copy(links = result.links) }
        if (command.controlsMusic() && result.succeeded) {
            // Shown, not spoken, so P doesn't talk over the song.
            _state.update { it.copy(phase = Phase.IDLE, response = result.message) }
            return true
        }
        say(result.message, current, result.succeeded, spoken = result.spoken)

        if (command == AssistantCommand.RestartDevice && result.succeeded) {
            // Still running means the phone accepted the command but did not act on it. Say so.
            delay(20_000)
            say("The phone accepted the restart command but hasn't restarted.", current, succeeded = false)
        }
        return command.endsConversation
    }

    private fun AssistantCommand.controlsMusic() =
        this is AssistantCommand.PlayMusic || this is AssistantCommand.ControlMusic || this == AssistantCommand.PlayFavourite

    private suspend fun sing(command: AssistantCommand.Sing, heard: String, current: AssistantSettings) {
        val written = settings.openAiKey()?.let { ai.writeSong(command.topic, about(), it, current.openAiModel) }
        val song = written?.takeIf { it.succeeded }?.message ?: HOUSE_SONG
        record(heard, song, succeeded = true, current)
        remember(Exchange(heard, song))
        audio.usePhone()
        _state.update { it.copy(phase = Phase.SPEAKING, response = song, level = 0f) }
        tts.perform(song.lines().filter { it.isNotBlank() }, current.language, current.speechRate, current.voice)
        _state.update { it.copy(phase = Phase.IDLE) }
    }

    /** What the user asked P to remember, for answers that fit them. */
    private suspend fun about(): String = memory.memory.first().let {
        if (it.isEmpty) "" else "Facts the user asked you to remember, written as if said to them: ${it.describe()}"
    }

    /** Null without an OpenAI key, so the router opens the results in the browser instead. */
    private suspend fun search(query: String, current: AssistantSettings): ActionResult? {
        val key = settings.openAiKey() ?: return null
        say("Searching for $query.", current, succeeded = true)
        _state.update { it.copy(phase = Phase.PROCESSING) }
        return ai.search(query, recent.toList(), key, current.openAiModel, country())
    }

    /** Kept in memory only, so follow-up questions make sense. Forgotten after ten quiet minutes. */
    private fun remember(exchange: Exchange) {
        recent.addLast(exchange)
        if (recent.size > 10) recent.removeFirst()
        lastExchange = SystemClock.elapsedRealtime()
    }

    private suspend fun askAi(heard: String, current: AssistantSettings): AiResult {
        val key = settings.openAiKey()
            ?: return AiResult.Failed("I don't know how to do that yet. Add an OpenAI key in Settings for open questions.")
        if (SystemClock.elapsedRealtime() - lastExchange > 10 * 60_000L) recent.clear()
        return ai.interpret(heard, recent.toList(), key, current.openAiModel, about())
    }

    private suspend fun record(command: String, response: String, succeeded: Boolean, current: AssistantSettings) {
        if (current.saveHistory) history.add(HistoryEntry(System.currentTimeMillis(), command, response, succeeded))
    }

    private suspend fun say(
        text: String, current: AssistantSettings, succeeded: Boolean, failedPhase: Phase = Phase.ERROR,
        spoken: String = text,
    ) {
        audio.usePhone()
        _state.update { it.copy(phase = Phase.SPEAKING, response = text, level = 0f) }
        tts.speak(spoken, current.language, current.speechRate, current.voice)
        _state.update { it.copy(phase = if (succeeded) Phase.IDLE else failedPhase) }
    }

    /** Tells a user who isn't looking at the screen that it's time to speak. */
    private fun readyTone() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
            scope.launch {
                delay(250)
                tone.release()
            }
        } catch (_: RuntimeException) {
        }
    }
}
