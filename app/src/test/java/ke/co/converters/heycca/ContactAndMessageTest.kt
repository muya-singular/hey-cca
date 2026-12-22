package ke.co.converters.heycca

import ke.co.converters.heycca.device.ContactLookup
import ke.co.converters.heycca.device.ContactMatcher
import ke.co.converters.heycca.device.ContactNumber
import ke.co.converters.heycca.integrations.notifications.MessageSource
import ke.co.converters.heycca.integrations.notifications.MessageStore
import ke.co.converters.heycca.integrations.notifications.NotificationMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactAndMessageTest {
    private fun c(name: String) = ContactNumber(name, "0712345678", null)

    @Test fun neverGuessesBetweenPeople() {
        val contacts = listOf(c("John Kamau"), c("John Otieno"), c("Dad"), c("Dad Office"))
        assertEquals("Dad", (ContactMatcher.choose("dad", contacts) as ContactLookup.Found).contact.name)
        assertTrue(ContactMatcher.choose("john", contacts) is ContactLookup.Several)
        assertEquals("John Otieno", (ContactMatcher.choose("john otieno", contacts) as ContactLookup.Found).contact.name)
        assertEquals(ContactLookup.None, ContactMatcher.choose("mary", contacts))
    }

    @Test fun removedNotificationsAreForgotten() {
        val store = MessageStore()
        store.put(NotificationMessage("1", MessageSource.WHATSAPP, "Ann", "Hi", 1))
        store.put(NotificationMessage("2", MessageSource.WHATSAPP, "Ben", "Yo", 2))
        assertEquals("From Ben: Yo.", store.describe(MessageSource.WHATSAPP, 1))
        store.remove("2")
        assertEquals("From Ann: Hi.", store.describe(MessageSource.WHATSAPP, 1))
        assertEquals("You have no email notifications right now.", store.describe(MessageSource.GMAIL, 1))
    }
}
