package ke.co.converters.heycca.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Exchange(val user: String, val assistant: String)

sealed interface AiResult {
    data class Understood(val command: AssistantCommand) : AiResult
    data class Failed(val message: String) : AiResult
}

/**
 * Turns free speech into one allowlisted command, or a spoken reply, with the OpenAI Responses
 * API. Only text is sent: never audio, contacts, messages or notifications.
 */
class AiInterpreter(private val endpoint: String = "https://api.openai.com/v1/responses") {

    suspend fun interpret(text: String, recent: List<Exchange>, apiKey: String, model: String): AiResult =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 30_000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(request(text, recent, model).toByteArray()) }
                when (val status = connection.responseCode) {
                    in 200..299 -> parse(connection.inputStream.bufferedReader().use { it.readText() }, text)
                    401 -> AiResult.Failed("OpenAI rejected the API key. Check it in Settings.")
                    404 -> AiResult.Failed("OpenAI doesn't offer the model $model to this key. Change it in Settings.")
                    429 -> AiResult.Failed("Your OpenAI account has reached its limit.")
                    else -> AiResult.Failed("OpenAI returned an error, code $status.")
                }
            } catch (_: IOException) {
                AiResult.Failed("I couldn't reach OpenAI. Check your internet connection.")
            } catch (_: IllegalArgumentException) {
                AiResult.Failed("The saved OpenAI key isn't valid. Enter it again in Settings.")
            } finally {
                connection?.disconnect()
            }
        }

    companion object {
        private val INTENTS = listOf(
            "RESTART_DEVICE", "OPEN_APPLICATION", "OPEN_SETTINGS", "CALL", "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MUTE",
            "VOLUME_SET", "FLASHLIGHT_ON", "FLASHLIGHT_OFF", "BATTERY", "NETWORK", "TIME", "DATE",
            "WHATSAPP_MESSAGE", "READ_WHATSAPP", "READ_EMAIL", "END_CONVERSATION", "REPLY",
        )

        private const val INSTRUCTIONS =
            "You are P, a personal phone assistant inside the Android app Hey P. Choose exactly one intent for " +
                "the user's spoken request. Use REPLY for questions, conversation, or anything the other intents " +
                "cannot do, and never claim an action you cannot perform. Use RESTART_DEVICE only for a direct " +
                "request to restart the phone now. Use END_CONVERSATION when the user clearly wants to stop talking. " +
                "This is a spoken, ongoing conversation: use the earlier messages, answer naturally, and ask a short " +
                "follow-up question only when it helps. target: the app name, contact name or phone number. " +
                "text: the message body for WHATSAPP_MESSAGE, or your spoken answer for REPLY, in one to four " +
                "short plain sentences without markdown. value: 0 to 100 for VOLUME_SET, otherwise 0. " +
                "Leave unused text fields empty."

        fun request(text: String, recent: List<Exchange>, model: String): String {
            val input = JSONArray()
            recent.forEach {
                input.put(JSONObject().put("role", "user").put("content", it.user))
                input.put(JSONObject().put("role", "assistant").put("content", it.assistant))
            }
            input.put(JSONObject().put("role", "user").put("content", text))
            val string = JSONObject().put("type", "string")
            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties", JSONObject()
                        .put("intent", JSONObject().put("type", "string").put("enum", JSONArray(INTENTS)))
                        .put("target", string).put("text", string)
                        .put("value", JSONObject().put("type", "integer"))
                )
                .put("required", JSONArray(listOf("intent", "target", "text", "value")))
                .put("additionalProperties", false)
            val format = JSONObject().put("type", "json_schema").put("name", "phone_command")
                .put("strict", true).put("schema", schema)
            return JSONObject().put("model", model).put("instructions", INSTRUCTIONS).put("input", input)
                .put("text", JSONObject().put("format", format)).put("store", false).toString()
        }

        fun parse(body: String, userText: String): AiResult = try {
            val output = JSONObject(body).getJSONArray("output")
            val answer = (0 until output.length()).map(output::getJSONObject)
                .filter { it.optString("type") == "message" }
                .flatMap { item -> item.getJSONArray("content").let { c -> (0 until c.length()).map(c::getJSONObject) } }
                .firstOrNull { it.optString("type") == "output_text" }?.getString("text")
            val command = answer?.let { toCommand(JSONObject(it), userText) }
            if (command == null) AiResult.Failed("I couldn't work out what to do with that.") else AiResult.Understood(command)
        } catch (_: JSONException) {
            AiResult.Failed("OpenAI sent an answer I couldn't read.")
        }

        private fun toCommand(json: JSONObject, userText: String): AssistantCommand? {
            val target = json.optString("target").trim()
            val text = json.optString("text").trim()
            return when (json.getString("intent")) {
                "RESTART_DEVICE" -> if (IntentParser.plausiblyRequestsRestart(userText)) AssistantCommand.RestartDevice
                else AssistantCommand.Reply("If you want me to restart the phone, say: restart my phone.")
                "OPEN_APPLICATION" -> target.ifEmpty { null }?.let { AssistantCommand.OpenApplication(it) }
                "OPEN_SETTINGS" -> AssistantCommand.OpenSettings(SettingsSection.MAIN)
                "CALL" -> target.ifEmpty { null }?.let { AssistantCommand.Call(it) }
                "VOLUME_UP" -> AssistantCommand.ChangeVolume(VolumeChange.Up)
                "VOLUME_DOWN" -> AssistantCommand.ChangeVolume(VolumeChange.Down)
                "VOLUME_MUTE" -> AssistantCommand.ChangeVolume(VolumeChange.Mute)
                "VOLUME_SET" -> AssistantCommand.ChangeVolume(VolumeChange.Percent(json.optInt("value").coerceIn(0, 100)))
                "FLASHLIGHT_ON" -> AssistantCommand.Flashlight(true)
                "FLASHLIGHT_OFF" -> AssistantCommand.Flashlight(false)
                "BATTERY" -> AssistantCommand.BatteryLevel
                "NETWORK" -> AssistantCommand.NetworkStatus
                "TIME" -> AssistantCommand.CurrentTime
                "DATE" -> AssistantCommand.CurrentDate
                "WHATSAPP_MESSAGE" -> if (target.isEmpty() || text.isEmpty()) null else AssistantCommand.ComposeWhatsApp(target, text)
                "READ_WHATSAPP" -> AssistantCommand.ReadWhatsApp
                "READ_EMAIL" -> AssistantCommand.ReadEmail
                "END_CONVERSATION" -> AssistantCommand.Cancel
                "REPLY" -> text.ifEmpty { null }?.let { AssistantCommand.Reply(it) }
                else -> null
            }
        }
    }
}
