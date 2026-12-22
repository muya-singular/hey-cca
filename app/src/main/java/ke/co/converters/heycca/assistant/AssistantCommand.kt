package ke.co.converters.heycca.assistant

/**
 * The complete allowlist of things P can do. Both the local parser and the AI interpreter can only
 * produce one of these; nothing in the app accepts a free-form shell command.
 */
sealed interface AssistantCommand {
    /** P stops listening after these: the user said goodbye, or the microphone is needed elsewhere. */
    val endsConversation: Boolean get() = this is Cancel || this is RestartDevice || this is Call

    data object RestartDevice : AssistantCommand
    data class OpenApplication(val name: String) : AssistantCommand
    data class OpenSettings(val section: SettingsSection) : AssistantCommand
    data class Call(val target: String) : AssistantCommand
    data class ChangeVolume(val change: VolumeChange) : AssistantCommand
    data class Flashlight(val on: Boolean) : AssistantCommand
    data object BatteryLevel : AssistantCommand
    data object NetworkStatus : AssistantCommand
    data object CurrentTime : AssistantCommand
    data object CurrentDate : AssistantCommand
    data class ComposeWhatsApp(val contact: String, val text: String, val business: Boolean = false) : AssistantCommand
    data class OpenWhatsAppChat(val contact: String, val business: Boolean = false) : AssistantCommand

    /** Searches with OpenAI and reads back an organized answer. */
    data class SearchWeb(val query: String) : AssistantCommand
    data class SearchInBrowser(val query: String) : AssistantCommand
    data class Navigate(val place: String) : AssistantCommand
    data class FindOnMap(val query: String) : AssistantCommand
    data class OpenMessages(val mpesa: Boolean) : AssistantCommand
    data object ReadWhatsApp : AssistantCommand
    data object ReadEmail : AssistantCommand
    data object Greeting : AssistantCommand
    data object Help : AssistantCommand
    data object Cancel : AssistantCommand

    /** A conversational answer from the AI. It performs no action on the phone. */
    data class Reply(val text: String) : AssistantCommand
}

enum class SettingsSection { MAIN, WIFI, BLUETOOTH, DISPLAY, SOUND, BATTERY, APPS }

sealed interface VolumeChange {
    data object Up : VolumeChange
    data object Down : VolumeChange
    data object Mute : VolumeChange
    data object Max : VolumeChange
    data class Percent(val value: Int) : VolumeChange
}
