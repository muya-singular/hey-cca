package ke.co.converters.heycca.integrations.whatsapp

import android.content.Context
import android.content.Intent
import android.net.Uri
import ke.co.converters.heycca.device.ActionResult
import ke.co.converters.heycca.device.AppLauncher
import ke.co.converters.heycca.device.ContactLookup
import ke.co.converters.heycca.device.ContactResolver

/** Prepares messages with WhatsApp's official wa.me link. The user always presses Send. */
class WhatsAppController(
    private val context: Context,
    private val contacts: ContactResolver,
    private val launcher: AppLauncher,
) {
    fun compose(contact: String, text: String, business: Boolean): ActionResult = open(contact, text, business)

    fun openChat(contact: String, business: Boolean): ActionResult = open(contact, null, business)

    private fun open(contact: String, text: String?, business: Boolean): ActionResult {
        val apps = listOf("com.whatsapp", "com.whatsapp.w4b")
        // Business was asked for by name, so never quietly use the other account.
        val app = (if (business) apps.drop(1) else apps)
            .firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }
            ?: return ActionResult(false, if (business) "WhatsApp Business isn't installed." else "WhatsApp isn't installed.")
        return when (val found = contacts.find(contact)) {
            is ContactLookup.Found -> {
                val number = found.contact.international?.filter(Char::isDigit)
                    ?: return ActionResult(false, "The number saved for ${found.contact.name} doesn't look complete.")
                val address = Uri.Builder().scheme("https").authority("wa.me").appendPath(number)
                if (text != null) address.appendQueryParameter("text", text.replaceFirstChar(Char::uppercase))
                val uri = address.build()
                launcher.start(
                    Intent(Intent.ACTION_VIEW, uri).setPackage(app),
                    if (text == null) "Opening your chat with ${found.contact.name}."
                    else "Your message to ${found.contact.name} is ready. Tap send in WhatsApp.",
                )
            }
            is ContactLookup.Several -> ActionResult(
                false, "I found ${found.names.take(3).joinToString(" and ")}. Say the full name."
            )
            ContactLookup.None -> ActionResult(false, "I couldn't find $contact in your contacts.")
            ContactLookup.NoPermission -> ActionResult(false, "Allow contacts for Hey P in Settings first.")
        }
    }
}
