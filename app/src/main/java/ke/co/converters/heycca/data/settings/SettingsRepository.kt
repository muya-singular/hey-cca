package ke.co.converters.heycca.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ke.co.converters.heycca.security.SecretVault
import ke.co.converters.heycca.voice.WakePhrase
import ke.co.converters.heycca.voice.WakeSensitivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

data class AssistantSettings(
    val language: String = "en-US",
    val speechRate: Float = 1f,
    val voice: String? = null,
    val wakeWordEnabled: Boolean = false,
    val wakePhrase: WakePhrase = WakePhrase.HI_PETER,
    val wakeSensitivity: WakeSensitivity = WakeSensitivity.BALANCED,
    val openAiModel: String = DEFAULT_MODEL,
    val hasOpenAiKey: Boolean = false,
    val saveHistory: Boolean = true,
    val keepTalking: Boolean = true,
    val useEarbuds: Boolean = false,
    val greeted: Boolean = false,
) {
    companion object {
        const val DEFAULT_MODEL = "gpt-5.6-luna"
    }
}

private val Context.settingsStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    val flow: Flow<AssistantSettings> = context.settingsStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)

    private fun read(p: Preferences): AssistantSettings {
        val d = AssistantSettings()
        return AssistantSettings(
            language = p[LANGUAGE] ?: d.language,
            speechRate = p[RATE] ?: d.speechRate,
            voice = p[VOICE],
            wakeWordEnabled = p[WAKE] ?: d.wakeWordEnabled,
            wakePhrase = WakePhrase.entries.firstOrNull { it.name == p[PHRASE] } ?: d.wakePhrase,
            wakeSensitivity = WakeSensitivity.entries.firstOrNull { it.name == p[SENSITIVITY] } ?: d.wakeSensitivity,
            openAiModel = p[MODEL] ?: d.openAiModel,
            hasOpenAiKey = p[API_KEY] != null,
            saveHistory = p[HISTORY] ?: d.saveHistory,
            useEarbuds = p[EARBUDS] ?: d.useEarbuds,
            keepTalking = p[KEEP_TALKING] ?: d.keepTalking,
            greeted = p[GREETED] ?: d.greeted,
        )
    }

    suspend fun update(change: (AssistantSettings) -> AssistantSettings) {
        context.settingsStore.edit { p ->
            val s = change(read(p))
            p[LANGUAGE] = s.language
            p[RATE] = s.speechRate
            if (s.voice == null) p.remove(VOICE) else p[VOICE] = s.voice
            p[WAKE] = s.wakeWordEnabled
            p[PHRASE] = s.wakePhrase.name
            p[SENSITIVITY] = s.wakeSensitivity.name
            p[MODEL] = s.openAiModel
            p[HISTORY] = s.saveHistory
            p[EARBUDS] = s.useEarbuds
            p[KEEP_TALKING] = s.keepTalking
            p[GREETED] = s.greeted
        }
    }

    /** The key is write-only for the interface: it is never shown again after saving. */
    suspend fun setOpenAiKey(key: String?) {
        val encrypted = key?.trim()?.takeIf { it.isNotEmpty() }?.let(SecretVault::encrypt)
        context.settingsStore.edit { if (encrypted == null) it.remove(API_KEY) else it[API_KEY] = encrypted }
    }

    suspend fun openAiKey(): String? =
        context.settingsStore.data.first()[API_KEY]?.let(SecretVault::decrypt)

    private companion object {
        val LANGUAGE = stringPreferencesKey("language")
        val RATE = floatPreferencesKey("speech_rate")
        val VOICE = stringPreferencesKey("voice")
        val WAKE = booleanPreferencesKey("wake_word")
        val PHRASE = stringPreferencesKey("wake_phrase_2")
        val SENSITIVITY = stringPreferencesKey("wake_sensitivity")
        val MODEL = stringPreferencesKey("openai_model")
        val API_KEY = stringPreferencesKey("openai_key_encrypted")
        val HISTORY = booleanPreferencesKey("save_history")
        val EARBUDS = booleanPreferencesKey("use_earbuds")
        val KEEP_TALKING = booleanPreferencesKey("keep_talking")
        val GREETED = booleanPreferencesKey("greeted")
    }
}
