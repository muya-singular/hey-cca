package ke.co.converters.heycca.assistant

import ke.co.converters.heycca.assistant.AssistantCommand.*
import ke.co.converters.heycca.device.ActionResult
import ke.co.converters.heycca.device.AppLauncher
import ke.co.converters.heycca.device.DeviceStatusManager
import ke.co.converters.heycca.device.PhoneController
import ke.co.converters.heycca.device.WebAndMaps
import ke.co.converters.heycca.integrations.whatsapp.WhatsAppController
import ke.co.converters.heycca.shizuku.RebootController
import ke.co.converters.heycca.shizuku.RebootOutcome

const val GREETING = "Hello! I'm P, your personal phone assistant. How can I help?"

/** Carries out one allowlisted command. Only [RestartDevice] uses privileged access. */
class CommandRouter(
    private val reboot: RebootController,
    private val apps: AppLauncher,
    private val phone: PhoneController,
    private val status: DeviceStatusManager,
    private val whatsApp: WhatsAppController,
    private val web: WebAndMaps,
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
        ReadWhatsApp -> openInstead("whatsapp", "messages")
        ReadEmail -> openInstead("gmail", "emails")
        Greeting -> ActionResult(true, GREETING)
        Help -> ActionResult(
            true, "You can say: search for a school near Nairobi, take me to Thika, open WhatsApp, call Dad, or restart my phone."
        )
        Cancel -> ActionResult(true, "Okay. Talk to you later.")
        is Reply -> ActionResult(true, command.text)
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
