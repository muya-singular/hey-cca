package ke.co.converters.heycca.device

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import ke.co.converters.heycca.assistant.SettingsSection
import ke.co.converters.heycca.security.PermissionManager

data class Link(val title: String, val url: String)

/** [spoken] differs from [message] only when the screen shows more than should be read aloud. */
data class ActionResult(
    val succeeded: Boolean, val message: String, val links: List<Link> = emptyList(), val spoken: String = message,
)

class AppLauncher(private val context: Context, private val isAppVisible: () -> Boolean) {

    private fun installedApps(): List<LaunchableApp> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(launcher, 0)
            .map { LaunchableApp(it.loadLabel(context.packageManager).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
    }

    fun openApp(name: String): ActionResult {
        val app = AppMatcher.find(name, installedApps())
        if (app != null) {
            val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                ?: return ActionResult(false, "${app.label} can't be opened.")
            return start(intent, "Opening ${app.label}.")
        }
        // Brands name these differently, so fall back to the standard intents.
        return when (AppMatcher.key(name)) {
            "camera" -> start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Opening the camera.")
            "phone", "dialer", "dialler" -> start(Intent(Intent.ACTION_DIAL), "Opening the phone.")
            else -> ActionResult(false, "I couldn't find an app called $name on this phone.")
        }
    }

    fun openSettings(section: SettingsSection): ActionResult {
        val (action, label) = when (section) {
            SettingsSection.MAIN -> Settings.ACTION_SETTINGS to "settings"
            SettingsSection.WIFI -> Settings.ACTION_WIFI_SETTINGS to "Wi-Fi settings"
            SettingsSection.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth settings"
            SettingsSection.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS to "display settings"
            SettingsSection.SOUND -> Settings.ACTION_SOUND_SETTINGS to "sound settings"
            SettingsSection.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY to "battery settings"
            SettingsSection.APPS -> Settings.ACTION_APPLICATION_SETTINGS to "app settings"
        }
        return start(Intent(action), "Opening $label.")
    }

    fun start(intent: Intent, success: String): ActionResult {
        // Android silently drops background launches, so check first instead of claiming success.
        if (!isAppVisible() && !PermissionManager.canOpenAppsInBackground(context)) {
            return ActionResult(
                false, "To open apps while I'm in the background, allow Hey P to display over other apps in my settings."
            )
        }
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val keyguard = context.getSystemService(KeyguardManager::class.java)
            if (keyguard.isKeyguardLocked) {
                context.startActivity(UnlockActivity.intent(context, intent))
                ActionResult(true, if (keyguard.isDeviceSecure) "Unlock your phone. $success" else success)
            } else {
                context.startActivity(intent)
                ActionResult(true, success)
            }
        } catch (_: Exception) {
            ActionResult(false, "This phone couldn't open that.")
        }
    }
}
