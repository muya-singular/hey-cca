package ke.co.converters.heycca.device

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import ke.co.converters.heycca.security.PermissionManager
import java.util.Locale

data class ContactNumber(val name: String, val number: String, val international: String?)

sealed interface ContactLookup {
    data class Found(val contact: ContactNumber) : ContactLookup
    data class Several(val names: List<String>) : ContactLookup
    data object None : ContactLookup
    data object NoPermission : ContactLookup
}

/** Picks a contact only when the choice is clear, so P never calls or messages a guess. */
object ContactMatcher {
    fun choose(spoken: String, contacts: List<ContactNumber>): ContactLookup {
        val wanted = spoken.trim().lowercase()
        val ranked = listOf<(String) -> Boolean>(
            { it == wanted },
            { it.split(' ').first() == wanted || it.startsWith("$wanted ") },
            { wanted in it.split(' ') },
        )
        for (rule in ranked) {
            val matches = contacts.filter { rule(it.name.trim().lowercase()) }
            if (matches.isEmpty()) continue
            val names = matches.map { it.name }.distinct()
            return if (names.size == 1) ContactLookup.Found(matches.first()) else ContactLookup.Several(names)
        }
        return ContactLookup.None
    }
}

class ContactResolver(private val context: Context) {
    fun find(spoken: String): ContactLookup {
        if (!PermissionManager.hasContacts(context)) return ContactLookup.NoPermission
        val contacts = mutableListOf<ContactNumber>()
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(spoken))
        context.contentResolver.query(
            uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.NORMALIZED_NUMBER), null, null,
            "${Phone.IS_SUPER_PRIMARY} DESC, ${Phone.IS_PRIMARY} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val number = cursor.getString(1) ?: continue
                contacts += ContactNumber(name, number, cursor.getString(2) ?: international(number))
            }
        }
        return ContactMatcher.choose(spoken, contacts)
    }

    fun international(number: String): String? {
        return PhoneNumberUtils.formatNumberToE164(number, country())
    }

    fun country(): String {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val code = telephony?.simCountryIso?.ifBlank { null } ?: telephony?.networkCountryIso?.ifBlank { null } ?: "ke"
        return code.uppercase(Locale.ROOT)
    }
}
