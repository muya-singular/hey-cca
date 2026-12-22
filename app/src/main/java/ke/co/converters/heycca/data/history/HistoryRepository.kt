package ke.co.converters.heycca.data.history

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class HistoryEntry(val time: Long, val command: String, val response: String, val succeeded: Boolean)

private val Context.historyStore by preferencesDataStore("history")

/** The last 100 commands, kept only on this phone. */
class HistoryRepository(private val context: Context) {
    val entries: Flow<List<HistoryEntry>> = context.historyStore.data.map { decode(it[ENTRIES]) }

    suspend fun add(entry: HistoryEntry) {
        context.historyStore.edit { it[ENTRIES] = encode((listOf(entry) + decode(it[ENTRIES])).take(LIMIT)) }
    }

    suspend fun clear() {
        context.historyStore.edit { it.clear() }
    }

    companion object {
        private const val LIMIT = 100
        private val ENTRIES = stringPreferencesKey("entries")

        fun encode(entries: List<HistoryEntry>): String = JSONArray().apply {
            entries.forEach {
                put(JSONObject().put("t", it.time).put("c", it.command).put("r", it.response).put("ok", it.succeeded))
            }
        }.toString()

        fun decode(stored: String?): List<HistoryEntry> = try {
            val array = JSONArray(stored ?: "[]")
            List(array.length()) { i ->
                array.getJSONObject(i).run { HistoryEntry(getLong("t"), getString("c"), getString("r"), getBoolean("ok")) }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }
}
