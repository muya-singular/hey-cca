package ke.co.converters.heycca.assistant

import java.util.Locale

/**
 * Offline command parser. Essential operations, above all the restart, never need the internet.
 *
 * Restart is matched against the whole sentence, not by searching for keywords: "how do I restart
 * my phone" and "don't restart my phone" must never reboot the device.
 */
object IntentParser {

    private val apostrophes = Regex("[’'`]")
    private val punctuation = Regex("[^\\p{L}\\p{N}%+ ]")
    private val spaces = Regex("\\s+")

    // Recognisers write the letter P, and Muya, in several ways.
    private val wakePrefix = Regex("^(?:(?:hey|hi|hello|ok|okay) )(?:peter(?: (?:muya|mooya|moya|muia|maya))?|p|pee|pea|pi)(?: |$)")
    private val politePrefix =
        Regex("^(?:please|kindly|can you|could you|would you|will you|i want you to|i need you to) ")
    private val politeSuffix = Regex(" (?:please|for me|thanks|thank you)$")

    private const val DEVICE = "(?:phone|device|smartphone|mobile|handset|redmi|xiaomi)"
    private const val NOW = "(?: now| right now| immediately)?"
    private val restart = listOf(
        Regex("^(?:restart|reboot|re start|re boot)(?: my| the| this)? $DEVICE$NOW$"),
        Regex("^(?:turn|switch) (?:my |the |this )?$DEVICE off and (?:back )?on(?: again)?$NOW$"),
        Regex("^(?:do|perform) a (?:phone |device )?(?:restart|reboot)$NOW$"),
    )
    private val restartWords = Regex("\\b(?:restart|reboot|re start|re boot|off and (?:back )?on)")
    private val notACommand = Regex(
        "\\b(?:dont|do not|never|not|how|why|when|what|should|did|does|was|were|if|after|before|cancel|stop)\\b"
    )

    private val open = Regex("^(?:open|launch|start|run|go to|show me) (?:up )?(?:the |my )?(.+?)(?: app| application)?$")
    private val call = Regex("^(?:call|phone|dial|ring|make a call to|give a call to) (.+)$")
    private val message = Regex(
        "^(?:send (?:a )?(?:whatsapp )?(?:message|text)? ?to|send|message|whatsapp|text|tell) (.+?) " +
            "(?:saying that|saying|that says|that|and say) (.+)$"
    )
    private val percent = Regex("(\\d{1,3}) ?(?:%|percent)?$")

    fun normalize(raw: String): String {
        var text = raw.lowercase(Locale.ROOT)
            .replace(apostrophes, "")
            .replace(punctuation, " ")
            .replace(spaces, " ")
            .trim()
        text = text.replace(wakePrefix, "").trim()
        var previous: String
        do {
            previous = text
            text = text.replace(politePrefix, "").replace(politeSuffix, "").trim()
        } while (text != previous)
        return text
    }

    fun parse(raw: String): AssistantCommand? {
        val greeted = raw.trim().isNotEmpty()
        // "No, thank you" would otherwise lose its polite ending and become a bare "no".
        if (raw.lowercase(Locale.ROOT).replace(punctuation, " ").replace(spaces, " ").trim() in setOf("no thanks", "no thank you")) {
            return AssistantCommand.Cancel
        }
        val text = normalize(raw)
        if (text.isEmpty()) return if (greeted) AssistantCommand.Greeting else null

        if (restart.any { it.matches(text) }) return AssistantCommand.RestartDevice

        when (text) {
            "hello", "hi", "hey", "good morning", "good afternoon", "good evening",
            "who are you", "whats your name", "what is your name", "introduce yourself" ->
                return AssistantCommand.Greeting
            "help", "what can you do", "what can i say" -> return AssistantCommand.Help
            "cancel", "stop", "never mind", "nevermind", "stop listening", "be quiet",
            "bye", "goodbye", "bye bye", "good bye", "good night", "see you later", "talk to you later",
            "thats all", "that is all", "thats it", "im done", "i am done", "we are done", "were done",
            "stop chatting", "stop talking", "end conversation", "end the conversation",
            "thanks", "thank you", "thank you peter", "thanks peter", "bye peter", "goodbye peter" ->
                return AssistantCommand.Cancel
        }

        return parseStatus(text)
            ?: parseFlashlight(text)
            ?: parseVolume(text)
            ?: parseMessaging(text)
            ?: call.matchEntire(text)?.let { AssistantCommand.Call(it.groupValues[1].removePrefix("my ")) }
            ?: parseOpen(text)
    }

    /**
     * Picks a command from the recogniser's alternatives. Only the best transcript may restart the
     * phone; a lower-ranked guess is not good enough evidence for that.
     */
    fun parseAlternatives(alternatives: List<String>): Pair<String, AssistantCommand>? {
        val best = alternatives.firstOrNull() ?: return null
        parse(best)?.let { return best to it }
        for (other in alternatives.drop(1)) {
            val command = parse(other) ?: continue
            if (command != AssistantCommand.RestartDevice) return other to command
        }
        return null
    }

    /** Second check on an AI-suggested restart: the user must have asked for one in their own words. */
    fun plausiblyRequestsRestart(raw: String): Boolean {
        val text = normalize(raw)
        return restartWords.containsMatchIn(text) && !notACommand.containsMatchIn(text)
    }

    private fun parseStatus(text: String): AssistantCommand? = when {
        Regex("^(?:whats |what is )?(?:my |the )?battery(?: level| percentage| status)?$").matches(text) ||
            text.startsWith("how much battery") || text.startsWith("how much charge") ->
            AssistantCommand.BatteryLevel
        Regex("^(?:whats |what is |tell me )?(?:the )?time(?: is it)?(?: now)?$").matches(text) ||
            text.startsWith("what time is it") -> AssistantCommand.CurrentTime
        Regex("^(?:whats |what is |tell me )?(?:the |todays )?date(?: today)?$").matches(text) ||
            text.startsWith("what day is it") || text == "what day is today" -> AssistantCommand.CurrentDate
        text == "am i online" || text == "am i connected" || text.startsWith("am i connected to") ||
            Regex("^(?:check |whats |what is )?(?:my |the )?(?:network|internet|connection|connectivity)(?: status| connection)?$")
                .matches(text) -> AssistantCommand.NetworkStatus
        else -> null
    }

    private fun parseFlashlight(text: String): AssistantCommand? {
        if (!Regex("\\b(?:flashlight|torch|flash light)\\b").containsMatchIn(text)) return null
        return when {
            notACommand.containsMatchIn(text) -> null
            Regex("\\boff\\b").containsMatchIn(text) -> AssistantCommand.Flashlight(false)
            Regex("\\bon\\b").containsMatchIn(text) || text == "flashlight" || text == "torch" ->
                AssistantCommand.Flashlight(true)
            else -> null
        }
    }

    private fun parseVolume(text: String): AssistantCommand? {
        if (text == "mute" || text == "mute my phone" || text == "mute the phone") {
            return AssistantCommand.ChangeVolume(VolumeChange.Mute)
        }
        if (text == "louder") return AssistantCommand.ChangeVolume(VolumeChange.Up)
        if (text == "quieter") return AssistantCommand.ChangeVolume(VolumeChange.Down)
        if (!Regex("\\bvolume\\b").containsMatchIn(text)) return null
        val number = percent.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val change = when {
            number != null -> VolumeChange.Percent(number.coerceIn(0, 100))
            Regex("\\b(?:max|maximum|full)\\b").containsMatchIn(text) -> VolumeChange.Max
            Regex("\\b(?:mute|off)\\b").containsMatchIn(text) -> VolumeChange.Mute
            Regex("\\b(?:up|increase|raise|higher)\\b").containsMatchIn(text) -> VolumeChange.Up
            Regex("\\b(?:down|decrease|lower|reduce)\\b").containsMatchIn(text) -> VolumeChange.Down
            else -> return null
        }
        return AssistantCommand.ChangeVolume(change)
    }

    private fun parseMessaging(text: String): AssistantCommand? {
        if (Regex("^(?:read|check|show)(?: me)?(?: my| the)?(?: latest| last| new| unread| recent)?(?: whatsapp)(?: messages?| notifications?)?$").matches(text)) {
            return AssistantCommand.ReadWhatsApp
        }
        if (Regex("^(?:read|check|show)(?: me)?(?: my| the)?(?: latest| last| new| unread| recent)?(?: gmail)?(?: e ?mails?| gmail| inbox)$").matches(text)) {
            return AssistantCommand.ReadEmail
        }
        val match = message.matchEntire(text) ?: return null
        val contact = match.groupValues[1].removePrefix("my ").removeSuffix(" on whatsapp").trim()
        return AssistantCommand.ComposeWhatsApp(contact, match.groupValues[2].trim())
    }

    private fun parseOpen(text: String): AssistantCommand? {
        val name = open.matchEntire(text)?.groupValues?.get(1)?.trim() ?: return null
        val section = when (name) {
            "settings", "phone settings", "device settings", "android settings" -> SettingsSection.MAIN
            "wifi settings", "wi fi settings", "wifi", "wi fi" -> SettingsSection.WIFI
            "bluetooth settings", "bluetooth" -> SettingsSection.BLUETOOTH
            "display settings" -> SettingsSection.DISPLAY
            "sound settings" -> SettingsSection.SOUND
            "battery settings" -> SettingsSection.BATTERY
            "app settings", "apps settings" -> SettingsSection.APPS
            else -> null
        }
        return if (section != null) AssistantCommand.OpenSettings(section) else AssistantCommand.OpenApplication(name)
    }
}
