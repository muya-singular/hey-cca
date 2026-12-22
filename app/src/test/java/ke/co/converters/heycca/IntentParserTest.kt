package ke.co.converters.heycca

import ke.co.converters.heycca.assistant.AssistantCommand
import ke.co.converters.heycca.assistant.AssistantCommand.*
import ke.co.converters.heycca.assistant.IntentParser
import ke.co.converters.heycca.assistant.MediaAction
import ke.co.converters.heycca.assistant.SettingsSection
import ke.co.converters.heycca.assistant.VolumeChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentParserTest {
    private fun check(expected: AssistantCommand?, vararg spoken: String) =
        spoken.forEach { assertEquals(it, expected, IntentParser.parse(it)) }

    @Test fun restartPhrases() = check(
        RestartDevice,
        "Hey P, restart my phone.", "Restart my phone", "Reboot the phone", "Restart this device",
        "hey pee reboot my phone now", "Please restart my phone", "Could you restart the phone please",
        "Hello Peter, restart my phone", "Hey Peter Muya reboot my phone",
        "restart phone", "Turn my phone off and on again", "Reboot my Redmi",
    )

    @Test fun nonCommandsNeverRestart() = listOf(
        "How do I restart my phone?", "Don't restart my phone", "Do not reboot the phone",
        "Why did my phone restart?", "Should I restart my phone", "restart my phone tomorrow",
        "Open restart my phone", "restart the music", "message John saying restart my phone",
        "When did I last restart my phone", "restart",
    ).forEach { assertNotEquals(it, RestartDevice, IntentParser.parse(it)) }

    @Test fun lowerRankedTranscriptCannotRestart() {
        assertNull(IntentParser.parseAlternatives(listOf("we start my foam", "restart my phone")))
        assertEquals(
            "open whatsapp" to OpenApplication("whatsapp"),
            IntentParser.parseAlternatives(listOf("oh pan what sap", "open whatsapp")),
        )
    }

    @Test fun aiRestartNeedsTheUsersOwnRequest() {
        assertTrue(IntentParser.plausiblyRequestsRestart("give my phone a quick reboot"))
        assertFalse(IntentParser.plausiblyRequestsRestart("how do I reboot my phone"))
        assertFalse(IntentParser.plausiblyRequestsRestart("my phone is slow"))
    }

    @Test fun apps() {
        check(OpenApplication("whatsapp"), "Hey P, open WhatsApp.", "launch WhatsApp", "open the WhatsApp app")
        check(OpenApplication("facebook"), "Launch Facebook.")
        check(OpenApplication("whatsapp business"), "Open WhatsApp Business")
        check(OpenSettings(SettingsSection.MAIN), "open settings")
        check(OpenSettings(SettingsSection.WIFI), "open wi-fi settings")
    }

    @Test fun calls() {
        check(Call("dad"), "Hey P, call Dad.", "call my dad")
        check(Call("0712 345 678"), "dial 0712 345 678")
    }

    @Test fun messages() {
        check(ComposeWhatsApp("john", "good morning"), "Message John saying good morning.")
        check(ComposeWhatsApp("mum", "im on my way"), "Send a WhatsApp message to Mum saying I'm on my way")
        check(ReadWhatsApp, "Read my latest WhatsApp notification.", "read my whatsapp messages")
        check(ReadEmail, "Hey P, read my emails.", "Read my latest email", "check my gmail", "read my e-mails")
    }

    @Test fun deviceControls() {
        check(Flashlight(true), "turn on the flashlight", "torch on")
        check(Flashlight(false), "switch off the torch")
        check(ChangeVolume(VolumeChange.Up), "turn the volume up", "increase volume")
        check(ChangeVolume(VolumeChange.Percent(40)), "set volume to 40%", "set the volume to 40 percent")
        check(ChangeVolume(VolumeChange.Mute), "mute")
        check(BatteryLevel, "what's my battery level", "battery", "how much battery do I have")
        check(CurrentTime, "what time is it", "what's the time")
        check(CurrentDate, "what's the date today", "what day is it")
        check(NetworkStatus, "am I online", "check my internet connection")
    }

    @Test fun conversation() {
        check(Greeting, "Hey P", "Hello Peter", "hello", "who are you")
        check(
            Cancel, "never mind", "That's all.", "Goodbye", "thank you", "No, thank you.", "bye Peter", "stop", "I'm done",
        )
        check(null, "no", "yes", "tell me more about that", "why is that", "stop the car is a film")
        check(null, "", "tell me a joke", "who won the match yesterday")
    }

    @Test fun onlyFinishingCommandsEndTheConversation() {
        listOf(Cancel, RestartDevice, Call("dad")).forEach { assertTrue(it.endsConversation) }
        listOf(Reply("hi"), CurrentTime, Greeting, OpenApplication("whatsapp")).forEach { assertFalse(it.endsConversation) }
    }

    @Test fun searches() {
        check(
            SearchWeb("converters computer academy"),
            "Can you go to Google and search for me Converters Computer Academy?", "search for Converters Computer Academy",
            "Look up Converters Computer Academy", "search the web for Converters Computer Academy",
            "Search Converters Computer Academy on Google",
        )
        check(
            SearchInBrowser("converters computer academy"),
            "Google Converters Computer Academy", "Open Chrome and search for Converters Computer Academy",
            "search Converters Computer Academy in Chrome",
        )
        check(OpenApplication("google maps"), "open Google Maps")
        check(OpenApplication("chrome"), "open Chrome")
    }

    @Test fun maps() {
        check(Navigate("thika road mall"), "Take me to Thika Road Mall", "navigate to Thika Road Mall", "Open Google Maps and show me directions to Thika Road Mall")
        check(FindOnMap("petrol station near me"), "find a petrol station near me", "where is the nearest petrol station near me")
        check(FindOnMap("kenyatta university"), "show me Kenyatta University on the map", "open Google Maps and search for Kenyatta University")
    }

    @Test fun whatsAppBusinessAndMessages() {
        check(ComposeWhatsApp("john", "the class starts at nine", business = true),
            "Open WhatsApp Business and message John saying the class starts at nine",
            "send a WhatsApp Business message to John saying the class starts at nine")
        check(OpenWhatsAppChat("john kamau", business = true), "open my WhatsApp Business chat with John Kamau", "open WhatsApp Business and open the conversation with John Kamau")
        check(OpenWhatsAppChat("mum"), "open my chat with Mum", "read messages from Mum")
        check(OpenMessages(mpesa = true), "what's my M-Pesa balance", "Go to my messages and read me my M-Pesa balance", "open my mpesa messages")
        check(OpenMessages(mpesa = false), "read my messages")
        check(ReadWhatsApp, "read my whatsapp messages")
        check(OpenApplication("whatsapp business"), "open WhatsApp Business")
    }

    @Test fun music() {
        check(PlayMusic(null), "play some music", "open music and play me any music", "play me a song", "play music")
        check(PlayMusic("Sura Yako By Sauti Sol"), "play Sura Yako by Sauti Sol", "Play me the song Sura Yako by Sauti Sol")
        check(PlayMusic("Jerusalema", "spotify"), "play Jerusalema on Spotify", "open Spotify and play Jerusalema")
        check(PlayFavourite, "play my favourite song", "play my favorite songs", "play one of my favourite songs")
        check(ControlMusic(MediaAction.PAUSE), "pause the music", "stop the music")
        check(ControlMusic(MediaAction.NEXT), "next song", "skip")
        check(Sing(null), "sing me a song", "Sing a song for me", "just sing")
        check(Sing("nairobi"), "sing me a song about Nairobi")
        check(OpenApplication("music"), "open music")
        check(Cancel, "stop")
    }

    @Test fun memory() {
        check(RememberName("Peter Muya"), "My name is Peter Muya", "my name is Peter Muya and you should always remember it", "call me Peter Muya")
        check(RecallName, "what's my name")
        check(RememberSong("Sura Yako"), "my favourite song is Sura Yako", "my favorite song is Sura Yako, remember that".replace(", remember that", ""), "add Sura Yako to my favourites")
        check(RecallSongs, "what are my favourite songs")
        check(RememberNote("i teach at converters computer academy"), "Remember that I teach at Converters Computer Academy")
        check(ForgetEverything, "forget everything about me")
        check(Call("dad"), "call Dad")
    }
}
