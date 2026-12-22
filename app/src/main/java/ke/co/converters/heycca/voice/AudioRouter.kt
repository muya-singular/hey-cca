package ke.co.converters.heycca.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pauses music while P is talking and, if the user wants it, listens through Bluetooth earbuds.
 *
 * An earbud microphone forces call-quality sound, so it is used only while nothing is playing, and
 * is released before P speaks.
 */
class AudioRouter(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var routed = false

    /** Changes when a headset connects or disconnects, so listening can move to the right microphone. */
    @Volatile var deviceChanges = 0
        private set

    init {
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = note(added)
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = note(removed)
            private fun note(devices: Array<out AudioDeviceInfo>) {
                if (devices.any { it.type in EARBUDS }) deviceChanges++
            }
        }, Handler(Looper.getMainLooper()))
    }

    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    ).setOnAudioFocusChangeListener { }.build()

    fun pauseMusic() {
        audio.requestAudioFocus(focus)
    }

    fun letMusicPlay() {
        audio.abandonAudioFocusRequest(focus)
    }

    val musicIsPlaying: Boolean get() = audio.isMusicActive

    private fun earbuds(): AudioDeviceInfo? =
        if (Build.VERSION.SDK_INT < 31) null else audio.availableCommunicationDevices.firstOrNull { it.type in EARBUDS }

    fun canUseEarbuds() = earbuds() != null && !musicIsPlaying

    /** Returns true once the earbud microphone is live. Falls back to the phone's microphone otherwise. */
    suspend fun useEarbuds(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val device = earbuds() ?: return false
        return try {
            if (!audio.setCommunicationDevice(device)) return false
            routed = true
            val ready = withTimeoutOrNull(2_500) {
                while (audio.communicationDevice?.id != device.id) delay(100)
                delay(400)
                true
            } ?: false
            Log.i("HeyP", "Earbud microphone ready: $ready")
            if (!ready) usePhone()
            ready
        } catch (e: Exception) {
            Log.w("HeyP", "Earbud microphone unavailable", e)
            usePhone()
            false
        }
    }

    fun usePhone() {
        if (!routed || Build.VERSION.SDK_INT < 31) return
        routed = false
        audio.clearCommunicationDevice()
    }

    private companion object {
        val EARBUDS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* TYPE_BLE_HEADSET, API 31 */)
    }
}
