package ke.co.converters.heycca

import ke.co.converters.heycca.assistant.AiInterpreter
import ke.co.converters.heycca.assistant.AiResult
import ke.co.converters.heycca.assistant.AssistantCommand
import ke.co.converters.heycca.assistant.Exchange
import ke.co.converters.heycca.data.history.HistoryEntry
import ke.co.converters.heycca.data.history.HistoryRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiInterpreterTest {
    private fun answer(intent: String, target: String = "", text: String = "", value: Int = 0): String {
        val content = JSONObject().put("intent", intent).put("target", target).put("text", text).put("value", value)
        return JSONObject().put(
            "output", JSONArray()
                .put(JSONObject().put("type", "reasoning"))
                .put(
                    JSONObject().put("type", "message").put(
                        "content", JSONArray().put(JSONObject().put("type", "output_text").put("text", content.toString()))
                    )
                )
        ).toString()
    }

    private fun command(body: String, said: String = "") = (AiInterpreter.parse(body, said) as AiResult.Understood).command

    @Test fun mapsIntentsToAllowlistedCommands() {
        assertEquals(AssistantCommand.OpenApplication("Spotify"), command(answer("OPEN_APPLICATION", "Spotify")))
        assertEquals(AssistantCommand.Cancel, command(answer("END_CONVERSATION")))
        assertEquals(AssistantCommand.Reply("Nairobi."), command(answer("REPLY", text = "Nairobi.")))
    }

    @Test fun aiCannotRestartUnlessTheUserAsked() {
        assertEquals(AssistantCommand.RestartDevice, command(answer("RESTART_DEVICE"), "give the phone a quick restart"))
        assertTrue(command(answer("RESTART_DEVICE"), "how do I restart my phone") is AssistantCommand.Reply)
        assertTrue(command(answer("RESTART_DEVICE"), "my phone is slow") is AssistantCommand.Reply)
    }

    @Test fun unknownOrBrokenAnswersFail() {
        assertTrue(AiInterpreter.parse(answer("RUN_SHELL", "rm -rf /"), "") is AiResult.Failed)
        assertTrue(AiInterpreter.parse("not json", "") is AiResult.Failed)
        assertTrue(AiInterpreter.parse(answer("CALL"), "") is AiResult.Failed)
    }

    @Test fun requestUsesStrictSchemaAndIsNotStored() {
        val json = JSONObject(AiInterpreter.request("hi", listOf(Exchange("a", "b")), "m"))
        assertEquals(3, json.getJSONArray("input").length())
        assertFalse(json.getBoolean("store"))
        assertTrue(json.getJSONObject("text").getJSONObject("format").getBoolean("strict"))
    }

    @Test fun historySurvivesEncoding() {
        val entries = listOf(HistoryEntry(1, "open \"x\"", "Okay.", true))
        assertEquals(entries, HistoryRepository.decode(HistoryRepository.encode(entries)))
        assertTrue(HistoryRepository.decode("broken").isEmpty())
    }

    @Test fun searchAnswersAreOrganizedWithSources() {
        val text = "It is a computer school ([Example](https://example.com/a)).\n- **Phone:** see site [Two](https://two.example/b)"
        val note = JSONObject().put("type", "url_citation").put("url", "https://example.com/a").put("title", "Example School")
        val body = JSONObject().put(
            "output", JSONArray().put(JSONObject().put("type", "web_search_call")).put(
                JSONObject().put("type", "message").put(
                    "content", JSONArray().put(JSONObject().put("type", "output_text").put("text", text).put("annotations", JSONArray().put(note)))
                )
            )
        ).toString()
        val result = AiInterpreter.parseSearch(body)
        assertEquals("It is a computer school [1].\n- Phone: see site [2]", result.message)
        assertEquals("It is a computer school.\nPhone: see site", result.spoken)
        assertEquals(listOf("Example School" to "https://example.com/a", "Two" to "https://two.example/b"), result.links.map { it.title to it.url })
        assertFalse(AiInterpreter.parseSearch("{}").succeeded)
    }

    @Test fun searchRequestUsesWebSearchForTheUsersCountry() {
        val tool = JSONObject(AiInterpreter.searchRequest("x", emptyList(), "m", "KE")).getJSONArray("tools").getJSONObject(0)
        assertEquals("web_search", tool.getString("type"))
        assertEquals("KE", tool.getJSONObject("user_location").getString("country"))
    }
}
