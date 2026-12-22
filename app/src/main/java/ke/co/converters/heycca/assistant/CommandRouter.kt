package ke.co.converters.heycca.assistant

import android.app.KeyguardManager
import android.content.Context
import ke.co.converters.heycca.assistant.AssistantCommand.*
import ke.co.converters.heycca.device.ActionResult
import ke.co.converters.heycca.device.AppLauncher
import ke.co.converters.heycca.device.DeviceStatusManager
import ke.co.converters.heycca.device.PhoneController
import ke.co.converters.heycca.integrations.gmail.MailGateway
import ke.co.converters.heycca.integrations.notifications.MessageSource
import ke.co.converters.heycca.integrations.notifications.MessageStore
import ke.co.converters.heycca.integrations.whatsapp.WhatsAppController
import ke.co.converters.heycca.security.PermissionManager
import ke.co.converters.heycca.shizuku.RebootController
import ke.co.converters.heycca.shizuku.RebootOutcome

const val GREETING = "Hello! I'm P, your personal phone assistant. How can I help?"

/** Carries out one allowlisted command. Only [RestartDevice] uses privileged access. */
class CommandRouter(
    private val context: Context,
    private val reboot: RebootController,
    private val apps: AppLauncher,
    private val phone: PhoneController,
    private val status: DeviceStatusManager,
    private val whatsApp: WhatsAppController,
    private val messages: MessageStore,
    private val mail: MailGateway,
) {
    suspend fun run(command: AssistantCommand, readWhileLocked: Boolean): ActionResult = when (command) {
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
        is ComposeWhatsApp -> whatsApp.compose(command.contact, command.text)
        ReadWhatsApp -> read(readWhileLocked) { messages.describe(MessageSource.WHATSAPP, limit = 1) }
        ReadEmail -> read(readWhileLocked) { mail.describeLatest() }
        Greeting -> ActionResult(true, GREETING)
        Help -> ActionResult(
            true, "You can say: restart my phone, open WhatsApp, call Dad, turn on the flashlight, or what's my battery level."
        )
        Cancel -> ActionResult(true, "Okay.")
        is Reply -> ActionResult(true, command.text)
    }

    private suspend fun read(whileLocked: Boolean, describe: suspend () -> String): ActionResult = when {
        !PermissionManager.canReadNotifications(context) ->
            ActionResult(false, "To read messages, turn on notification access for Hey P in my settings.")
        !whileLocked && context.getSystemService(KeyguardManager::class.java).isKeyguardLocked ->
            ActionResult(false, "Unlock your phone first and I'll read them.")
        else -> ActionResult(true, describe())
    }
}
