package ke.co.converters.heycca.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony

/** Hands searches and places to the browser, Google Maps and the messages app. */
class WebAndMaps(private val context: Context, private val launcher: AppLauncher) {

    private fun installed(packageName: String) = context.packageManager.getLaunchIntentForPackage(packageName) != null

    fun searchInBrowser(query: String): ActionResult {
        val uri = Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", query).build()
        val intent = Intent(Intent.ACTION_VIEW, uri)
        if (installed(CHROME)) intent.setPackage(CHROME)
        return launcher.start(intent, "Here are the Google results for $query.")
    }

    fun navigate(place: String): ActionResult {
        if (!installed(MAPS)) return ActionResult(false, "Google Maps isn't installed.")
        return launcher.start(
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(place)}")).setPackage(MAPS),
            "Getting directions to $place.",
        )
    }

    fun findOnMap(query: String): ActionResult {
        if (!installed(MAPS)) return ActionResult(false, "Google Maps isn't installed.")
        return launcher.start(
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}")).setPackage(MAPS),
            "Here's $query on the map.",
        )
    }

    /** P has no access to SMS, so it can open the app but not read from it. */
    fun openMessages(mpesa: Boolean): ActionResult {
        val app = Telephony.Sms.getDefaultSmsPackage(context)
            ?: return ActionResult(false, "I couldn't find your messages app.")
        val intent = context.packageManager.getLaunchIntentForPackage(app)
            ?: return ActionResult(false, "Your messages app can't be opened.")
        return launcher.start(
            intent,
            if (mpesa) "I can't read messages myself, so I've opened them for you. Your balance is in the latest one from M-Pesa."
            else "I can't read messages aloud, so I've opened them for you.",
        )
    }

    private companion object {
        const val CHROME = "com.android.chrome"
        const val MAPS = "com.google.android.apps.maps"
    }
}
