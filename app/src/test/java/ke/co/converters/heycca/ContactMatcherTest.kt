package ke.co.converters.heycca

import ke.co.converters.heycca.device.ContactLookup
import ke.co.converters.heycca.device.ContactMatcher
import ke.co.converters.heycca.device.ContactNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherTest {
    private fun c(name: String) = ContactNumber(name, "0712345678", null)

    @Test fun neverGuessesBetweenPeople() {
        val contacts = listOf(c("John Kamau"), c("John Otieno"), c("Dad"), c("Dad Office"))
        assertEquals("Dad", (ContactMatcher.choose("dad", contacts) as ContactLookup.Found).contact.name)
        assertTrue(ContactMatcher.choose("john", contacts) is ContactLookup.Several)
        assertEquals("John Otieno", (ContactMatcher.choose("john otieno", contacts) as ContactLookup.Found).contact.name)
        assertEquals(ContactLookup.None, ContactMatcher.choose("mary", contacts))
    }
}
