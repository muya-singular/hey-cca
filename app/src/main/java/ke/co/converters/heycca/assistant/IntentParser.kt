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
        Regex("^(?:please|kindly|just|can you|could you|would you|will you|i want you to|i need you to) ")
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
    private val chat = Regex(
        "^(?:open|show|go to|read|check)(?: me)?(?: my| the)? (?:whatsapp )?(?:chat|conversation|messages?|chats) " +
            "(?:with|from|for|of) (.+?)(?: (?:on|in) (?:my )?whatsapp)?$"
    )

    // "Search for X" is answered by P. Naming Chrome or the browser, or saying "Google X", opens the results.
    private const val SEARCH = "(?:search|look)(?: up| for me| the web| the internet| online| google)?(?: for| about| up)?(?: me)?"
    private val browserSearch = listOf(
        Regex("^(?:open|go to|launch|use) (?:my |the |google )?(?:chrome|browser)(?: browser)? and (?:then )?$SEARCH (.+)$"),
        Regex("^$SEARCH (.+) (?:in|on|with|using) (?:my |the |google )?(?:chrome|browser)$"),
        Regex("^google (?!maps?\\b|chrome\\b|play\\b|drive\\b|photos\\b)(.+)$"),
        Regex("^show me (?:the )?google results for (.+)$"),
    )
    private val webSearch = Regex(
        "^(?:(?:open|go to|go on|use) (?:my |the )?(?:google|internet|web) and (?:then )?)?(?:$SEARCH|find out about|find information (?:on|about)) (.+?)" +
            "(?: (?:on|in|from) (?:google|the internet|the web|online))?$"
    )
    private val navigate = Regex(
        "^(?:(?:open|go to|use) (?:my )?(?:google )?maps? and (?:then )?)?(?:navigate(?: me)? to|take me to|" +
            "(?:show me |give me |get |get me )?(?:the )?directions? to|how do i get to) (.+?)(?: (?:on|in|with|using) (?:google )?maps?)?$"
    )
    private val onMap = listOf(
        Regex("^(?:open|go to|use) (?:my )?(?:google )?maps? and (?:then )?(?:find|search for|search|look for|show me|locate) (.+)$"),
        Regex("^(?:find|search for|search|look for|show me|locate|where is) (.+) (?:on|in) (?:the |google )?maps?$"),
    )
    private val nearby = Regex("^(?:find|find me|search for|look for|show me|where is|where are)(?: the| a| an| some)? (?:nearest |closest )?(.+?) (?:near me|nearby|near here|around here|close to me)$")

    private const val ALWAYS = "(?: and (?:you |i want you to )?(?:should |must )?(?:always )?remember(?: it| that| me)?(?: always)?| always)?"
    private val myName = Regex(
        "^(?:remember (?:that )?)?(?:my name is|my names|i am called|call me (?!back\\b|later\\b|when\\b|an? \\b|at\\b|on\\b|tomorrow\\b)) ?(.+?)$ALWAYS$"
    )
    private val mySong = listOf(
        Regex("^(?:remember (?:that )?)?my favou?rite songs?(?: is| are) (.+?)$ALWAYS$"),
        Regex("^add (.+) to my favou?rites?(?: songs?| music)?$"),
    )
    private const val PLAYER = "music|spotify|youtube music|youtube"
    private val play = Regex(
        "^(?:(?:open|go to|launch|use) (?:my |the )?($PLAYER)(?: app| player)? and (?:then )?)?play (?:for )?(?:me )?" +
            "(?:the song |a song called |the music )?(.+?)(?: (?:on|in|from|with|using) (spotify|youtube music|youtube))?$"
    )
    private val sing = Regex("^sing(?: for)?(?: me| us)?(?: a| any| another| the)?(?: song)?(?: for me)?(?: about)?((?: .+)?)$")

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

        return parseMemory(text)
            ?: parseMusic(text)
            ?: parseSearchAndMaps(text)
            ?: parseStatus(text)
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

    private fun title(text: String) = text.trim().split(' ').joinToString(" ") { it.replaceFirstChar(Char::titlecase) }

    private fun parseMemory(text: String): AssistantCommand? {
        when (text) {
            "whats my name", "what is my name", "do you know my name", "do you remember my name", "who am i" ->
                return AssistantCommand.RecallName
            "what do you know about me", "what do you remember about me", "what do you remember" ->
                return AssistantCommand.RecallEverything
            "forget everything", "forget everything about me", "forget everything you know about me" ->
                return AssistantCommand.ForgetEverything
        }
        if (Regex("^(?:what are|whats|what is|tell me) my favou?rite (?:songs?|music)$").matches(text)) return AssistantCommand.RecallSongs
        myName.matchEntire(text)?.let { return AssistantCommand.RememberName(title(it.groupValues[1])) }
        mySong.firstNotNullOfOrNull { it.matchEntire(text) }?.let { return AssistantCommand.RememberSong(title(it.groupValues[1])) }
        return Regex("^remember (?:that )?(.{4,})$").matchEntire(text)?.let { AssistantCommand.RememberNote(it.groupValues[1]) }
    }

    private fun parseMusic(text: String): AssistantCommand? {
        when (text) {
            "pause", "pause music", "pause the music", "pause the song", "stop music", "stop the music", "stop the song", "stop playing",
            "stop playing music" -> return AssistantCommand.ControlMusic(MediaAction.PAUSE)
            "resume", "resume music", "resume the music", "continue the music", "continue playing", "play" ->
                return AssistantCommand.ControlMusic(MediaAction.RESUME)
            "next", "next song", "skip", "skip this song", "skip song", "play the next song", "play next song" ->
                return AssistantCommand.ControlMusic(MediaAction.NEXT)
            "previous song", "play the previous song", "go back a song", "last song" ->
                return AssistantCommand.ControlMusic(MediaAction.PREVIOUS)
        }
        sing.matchEntire(text)?.let { return AssistantCommand.Sing(it.groupValues[1].trim().ifEmpty { null }) }
        val match = play.matchEntire(text) ?: return null
        val app = match.groupValues[1].ifEmpty { match.groupValues[3] }.trim().ifEmpty { null }?.takeIf { it != "music" }
        val song = match.groupValues[2].trim()
        return when {
            Regex("^(?:one of |some of |any of )?my favou?rites?(?: songs?| music| one)?$").matches(song) -> AssistantCommand.PlayFavourite
            Regex("^(?:some |any |a )?(?:music|songs?|something|anything)$").matches(song) -> AssistantCommand.PlayMusic(null, app)
            Regex("\\bgames?\\b").containsMatchIn(song) -> null
            else -> AssistantCommand.PlayMusic(title(song), app)
        }
    }

    private fun parseSearchAndMaps(text: String): AssistantCommand? {
        browserSearch.firstNotNullOfOrNull { it.matchEntire(text) }?.let { return AssistantCommand.SearchInBrowser(it.groupValues[1].trim()) }
        navigate.matchEntire(text)?.let { return AssistantCommand.Navigate(it.groupValues[1].trim()) }
        onMap.firstNotNullOfOrNull { it.matchEntire(text) }?.let { return AssistantCommand.FindOnMap(it.groupValues[1].trim()) }
        nearby.matchEntire(text)?.let { return AssistantCommand.FindOnMap(it.groupValues[1].trim() + " near me") }
        webSearch.matchEntire(text)?.let { return AssistantCommand.SearchWeb(it.groupValues[1].trim()) }
        return null
    }

    private fun parseMessaging(spoken: String): AssistantCommand? {
        val business = Regex("\\bwhatsapp business\\b").containsMatchIn(spoken)
        val text = spoken.replaceFirst("whatsapp business", "whatsapp")
            .replace(Regex("^(?:open|go to|launch) (?:my |the )?whatsapp and (?:then )?"), "")
        if (Regex("\\bm ?pesa balance\\b").containsMatchIn(text)) return AssistantCommand.OpenMessages(mpesa = true)
        if (Regex("^(?:read|check|show|open)(?: me)?(?: my| the)?(?: latest| last| new| unread| recent)?(?: sms| text messages?| messages?| texts?| m ?pesa messages?)$").matches(text)) {
            return AssistantCommand.OpenMessages(mpesa = Regex("\\bm ?pesa\\b").containsMatchIn(text))
        }
        chat.matchEntire(text)?.let { return AssistantCommand.OpenWhatsAppChat(it.groupValues[1].removePrefix("my ").trim(), business) }
        if (Regex("^(?:read|check|show)(?: me)?(?: my| the)?(?: latest| last| new| unread| recent)?(?: whatsapp)(?: messages?| notifications?)?$").matches(text)) {
            return AssistantCommand.ReadWhatsApp
        }
        if (Regex("^(?:read|check|show)(?: me)?(?: my| the)?(?: latest| last| new| unread| recent)?(?: gmail)?(?: e ?mails?| gmail| inbox)$").matches(text)) {
            return AssistantCommand.ReadEmail
        }
        val match = message.matchEntire(text) ?: return null
        val contact = match.groupValues[1].removePrefix("my ").removeSuffix(" on whatsapp").trim()
        return AssistantCommand.ComposeWhatsApp(contact, match.groupValues[2].trim(), business)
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
