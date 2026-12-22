package ke.co.converters.heycca.device

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import ke.co.converters.heycca.assistant.VolumeChange
import ke.co.converters.heycca.security.PermissionManager

class PhoneController(private val context: Context, private val contacts: ContactResolver) {

    fun call(target: String): ActionResult {
        if (!PermissionManager.hasCalls(context)) return ActionResult(false, "Allow phone calls for Hey P in Settings first.")
        val digits = target.filter { it.isDigit() || it == '+' }
        if (digits.length >= 3 && target.none { it.isLetter() }) return place(digits, target)
        return when (val found = contacts.find(target)) {
            is ContactLookup.Found -> place(found.contact.number, found.contact.name)
            is ContactLookup.Several -> ActionResult(
                false, "I found ${found.names.take(3).joinToString(" and ")}. Say the full name to call."
            )
            ContactLookup.None -> ActionResult(false, "I couldn't find $target in your contacts.")
            ContactLookup.NoPermission -> ActionResult(false, "Allow contacts for Hey P in Settings first.")
        }
    }

    // Placed through Telecom, so it also works while the app is in the background.
    @SuppressLint("MissingPermission")
    private fun place(number: String, name: String): ActionResult = try {
        context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), Bundle())
        ActionResult(true, "Calling $name.")
    } catch (_: Exception) {
        ActionResult(false, "The call to $name couldn't be started.")
    }

    fun changeVolume(change: VolumeChange): ActionResult {
        val audio = context.getSystemService(AudioManager::class.java)
        val stream = AudioManager.STREAM_MUSIC
        if (audio.isVolumeFixed) return ActionResult(false, "This phone doesn't allow volume changes.")
        val max = audio.getStreamMaxVolume(stream)
        val step = (max / 7).coerceAtLeast(1)
        val current = audio.getStreamVolume(stream)
        val target = when (change) {
            VolumeChange.Up -> current + step
            VolumeChange.Down -> current - step
            VolumeChange.Mute -> 0
            VolumeChange.Max -> max
            is VolumeChange.Percent -> Math.round(max * change.value / 100f)
        }.coerceIn(0, max)
        return try {
            audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
            ActionResult(true, if (target == 0) "Media volume muted." else "Media volume is at ${target * 100 / max} percent.")
        } catch (_: SecurityException) {
            ActionResult(false, "Do Not Disturb is blocking volume changes.")
        }
    }

    fun flashlight(on: Boolean): ActionResult {
        val cameras = context.getSystemService(CameraManager::class.java)
        return try {
            val id = cameras.cameraIdList.firstOrNull {
                cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionResult(false, "This phone has no flashlight.")
            cameras.setTorchMode(id, on)
            ActionResult(true, if (on) "Flashlight on." else "Flashlight off.")
        } catch (_: Exception) {
            ActionResult(false, "The flashlight is in use by another app.")
        }
    }
}
