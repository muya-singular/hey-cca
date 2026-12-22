package ke.co.converters.heycca.assistant

import ke.co.converters.heycca.assistant.AssistantCommand.*
import ke.co.converters.heycca.data.memory.MemoryRepository
import ke.co.converters.heycca.data.memory.UserMemory
import ke.co.converters.heycca.device.ActionResult
import ke.co.converters.heycca.device.AppLauncher
import ke.co.converters.heycca.device.DeviceStatusManager
import ke.co.converters.heycca.device.MusicController
import ke.co.converters.heycca.device.PhoneController
import ke.co.converters.heycca.device.WebAndMaps
import ke.co.converters.heycca.integrations.whatsapp.WhatsAppController
import ke.co.converters.heycca.shizuku.RebootController
import ke.co.converters.heycca.shizuku.RebootOutcome
import kotlinx.coroutines.flow.first

const val GREETING = "Hello! I'm P, your personal phone assistant. How can I help?"

/** Carries out one allowlisted command. Only [RestartDevice] uses privileged access. */
class CommandRouter(
    private val reboot: RebootController,
    private val apps: AppLauncher,
    private val phone: PhoneController,
    private val status: DeviceStatusManager,
    private val whatsApp: WhatsAppController,
    private val web: WebAndMaps,
    private val music: MusicController,
    private val memory: MemoryRepository,
) {
    suspend fun run(command: AssistantCommand): ActionResult = when (command) {
        RestartDevice -> when (val outcome = reboot.reboot()) {
            RebootOutcome.Dispatched -> ActionResult(true, "Restarting your phone.")
            is RebootOutcome.Unavailable -> ActionResult(false, outcome.message)
        }
        is OpenApplication -> apps.openApp(command.name)
        is OpenSettings -> apps.openSettings(command.section)
        is Call -> phone.call(command.target)
        is ChangeVolume -> phone.changeVolume(command.change)
        is Flashlight -> phone.flashlight(command.on)
        BatteryLevel -> status.battery()
        NetworkStatus -> status.network()
        CurrentTime -> status.time()
        CurrentDate -> status.date()
        is ComposeWhatsApp -> whatsApp.compose(command.contact, command.text, command.business)
        is OpenWhatsAppChat -> whatsApp.openChat(command.contact, command.business)
        // The engine answers searches itself. This is the fallback when no OpenAI key is saved.
        is SearchWeb -> web.searchInBrowser(command.query)
        is SearchInBrowser -> web.searchInBrowser(command.query)
        is Navigate -> web.navigate(command.place)
        is FindOnMap -> web.findOnMap(command.query)
        is OpenMessages -> web.openMessages(command.mpesa)
        is PlayMusic -> music.play(command.song, command.app)
        PlayFavourite -> known().songs.randomOrNull()?.let { music.play(it, null) }
            ?: ActionResult(false, "Tell me your favourite songs first. Say: my favourite song is, and then its name.")
        is ControlMusic -> music.control(command.action)
        // The engine performs songs itself. This is only reached if that changes.
        is Sing -> ActionResult(false, "I can't sing right now.")
        is RememberName -> remembered("Nice to meet you, ${command.name}. I'll remember your name.") { it.copy(name = command.name) }
        is RememberSong -> remembered("Got it. I've added ${command.song} to your favourite songs.") { it.withSong(command.song) }
        is RememberNote -> remembered("Okay, I'll remember that.") { it.withNote(command.note) }
        RecallName -> ActionResult(true, known().name?.let { "Your name is $it." } ?: "You haven't told me yet. Say: my name is, and then your name.")
        RecallSongs -> ActionResult(true, known().songs.let {
            if (it.isEmpty()) "You haven't told me any favourite songs yet." else "Your favourite songs are ${it.joinToString(", ")}."
        })
        RecallEverything -> ActionResult(true, known().describe())
        ForgetEverything -> {
            memory.clear()
            ActionResult(true, "Done. I've forgotten what you told me to remember.")
        }
        ReadWhatsApp -> openInstead("whatsapp", "messages")
        ReadEmail -> openInstead("gmail", "emails")
        Greeting -> ActionResult(true, known().name?.let { "Hello $it! I'm P. How can I help?" } ?: GREETING)
        Help -> ActionResult(
            true, "You can say: search for a school near Nairobi, play some music, take me to Thika, open WhatsApp, call Dad, or restart my phone."
        )
        Cancel -> ActionResult(true, "Okay. Talk to you later.")
        is Reply -> ActionResult(true, command.text)
    }

    private suspend fun known() = memory.memory.first()

    private suspend fun remembered(answer: String, change: (UserMemory) -> UserMemory): ActionResult {
        memory.update(change)
        return ActionResult(true, answer)
    }

    /**
     * Reading aloud would need notification access, which makes Google Play Protect block the
     * install. Until Gmail sign-in exists, P says so and opens the app.
     */
    private fun openInstead(app: String, what: String): ActionResult {
        val opened = apps.openApp(app)
        return if (opened.succeeded) ActionResult(true, "I can't read $what aloud yet. ${opened.message}") else opened
    }
}
