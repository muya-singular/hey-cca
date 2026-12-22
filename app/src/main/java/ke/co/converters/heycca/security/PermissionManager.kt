package ke.co.converters.heycca.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

object PermissionManager {
    private fun has(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun hasMicrophone(context: Context) = has(context, Manifest.permission.RECORD_AUDIO)
    fun hasContacts(context: Context) = has(context, Manifest.permission.READ_CONTACTS)
    fun hasCalls(context: Context) = has(context, Manifest.permission.CALL_PHONE)
    fun hasNotifications(context: Context) =
        Build.VERSION.SDK_INT < 33 || has(context, Manifest.permission.POST_NOTIFICATIONS)

    fun canOpenAppsInBackground(context: Context) = Settings.canDrawOverlays(context)

    fun ignoresBatteryOptimization(context: Context) =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
}
