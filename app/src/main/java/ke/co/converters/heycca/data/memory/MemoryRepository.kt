package ke.co.converters.heycca.data.memory

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What the user has told P to remember. Kept on this phone until they ask P to forget it. */
data class UserMemory(val name: String? = null, val songs: List<String> = emptyList(), val notes: List<String> = emptyList()) {
    val isEmpty get() = name == null && songs.isEmpty() && notes.isEmpty()

    fun withSong(song: String) = copy(songs = (songs.filterNot { it.equals(song, ignoreCase = true) } + song).takeLast(LIMIT))
    fun withNote(note: String) = copy(notes = (notes.filterNot { it.equals(note, ignoreCase = true) } + note).takeLast(LIMIT))

    fun describe(): String {
        val parts = mutableListOf<String>()
        name?.let { parts += "Your name is $it." }
        if (songs.isNotEmpty()) parts += "Your favourite songs are ${songs.joinToString(", ")}."
        if (notes.isNotEmpty()) parts += "You also told me: ${notes.joinToString("; ")}."
        return if (parts.isEmpty()) "You haven't told me anything to remember yet." else parts.joinToString(" ")
    }

    fun encode(): String = JSONObject().put("name", name ?: "").put("songs", JSONArray(songs)).put("notes", JSONArray(notes)).toString()

    companion object {
        private const val LIMIT = 30

        fun decode(stored: String?): UserMemory = try {
            val json = JSONObject(stored ?: "{}")
            fun list(key: String) = json.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
            UserMemory(json.optString("name").ifBlank { null }, list("songs"), list("notes"))
        } catch (_: JSONException) {
            UserMemory()
        }
    }
}

private val Context.memoryStore by preferencesDataStore("memory")

class MemoryRepository(private val context: Context) {
    val memory: Flow<UserMemory> = context.memoryStore.data.map { UserMemory.decode(it[KEY]) }

    suspend fun update(change: (UserMemory) -> UserMemory) {
        context.memoryStore.edit { it[KEY] = change(UserMemory.decode(it[KEY])).encode() }
    }

    suspend fun clear() {
        context.memoryStore.edit { it.clear() }
    }

    private companion object {
        val KEY = stringPreferencesKey("memory")
    }
}
