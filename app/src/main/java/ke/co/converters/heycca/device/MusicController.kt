package ke.co.converters.heycca.device

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.view.KeyEvent
import ke.co.converters.heycca.assistant.MediaAction

/** Plays through whichever music app is installed, using Android's standard "play from search" request. */
class MusicController(private val context: Context, private val launcher: AppLauncher) {

    fun play(song: String?, app: String?): ActionResult {
        val query = song ?: "popular music"
        val request = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query)
        val players = context.packageManager.queryIntentActivities(request, 0).map { it.activityInfo.packageName }
        val wanted = when (app?.let(AppMatcher::key)) {
            "spotify" -> SPOTIFY
            "youtubemusic" -> YOUTUBE_MUSIC
            "youtube" -> YOUTUBE
            else -> null
        }
        val player = when {
            wanted == YOUTUBE -> null
            wanted != null && wanted in players -> wanted
            wanted != null -> return ActionResult(false, "$app isn't installed.")
            else -> listOf(SPOTIFY, YOUTUBE_MUSIC).firstOrNull { it in players } ?: players.firstOrNull { it != YOUTUBE }
        }
        val label = song ?: "some music"
        if (player != null) return launcher.start(request.setPackage(player), "Playing $label.")
        val video = Uri.parse("https://www.youtube.com/results").buildUpon().appendQueryParameter("search_query", query).build()
        return launcher.start(Intent(Intent.ACTION_VIEW, video), "I found $label on YouTube. Tap one to play it.")
    }

    fun control(action: MediaAction): ActionResult {
        val (key, message) = when (action) {
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE to "Paused."
            MediaAction.RESUME -> KeyEvent.KEYCODE_MEDIA_PLAY to "Playing."
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT to "Next song."
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Previous song."
        }
        val audio = context.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        return ActionResult(true, message)
    }

    private companion object {
        const val SPOTIFY = "com.spotify.music"
        const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
        const val YOUTUBE = "com.google.android.youtube"
    }
}
