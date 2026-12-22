package ke.co.converters.heycca

import ke.co.converters.heycca.device.AppMatcher
import ke.co.converters.heycca.device.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppMatcherTest {
    private val installed = listOf(
        LaunchableApp("WA Business", "com.whatsapp.w4b"),
        LaunchableApp("WhatsApp", "com.whatsapp"),
        LaunchableApp("Facebook", "com.facebook.katana"),
        LaunchableApp("M-PESA", "com.safaricom.mpesa.lifestyle"),
        LaunchableApp("Google Play Store", "com.android.vending"),
    )

    private fun find(name: String) = AppMatcher.find(name, installed)?.packageName

    @Test fun findsInstalledApps() {
        assertEquals("com.whatsapp", find("whatsapp"))
        assertEquals("com.whatsapp.w4b", find("whatsapp business"))
        assertEquals("com.safaricom.mpesa.lifestyle", find("m pesa"))
        assertEquals("com.android.vending", find("play store"))
        assertEquals("com.facebook.katana", find("facebok"))
    }

    @Test fun missingAppsStayMissing() {
        assertNull(find("instagram"))
        assertNull(find("a"))
        assertNull(find(""))
    }
}
