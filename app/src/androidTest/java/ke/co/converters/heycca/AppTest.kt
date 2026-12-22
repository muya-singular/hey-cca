package ke.co.converters.heycca

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ke.co.converters.heycca.security.SecretVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun say(text: String, expected: String) {
        // P ignores a new command while it is still finishing the previous one.
        rule.waitUntil(45_000) { rule.onAllNodesWithText("Tap to speak").fetchSemanticsNodes().isNotEmpty() || failed() }
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput(text)
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitUntil(15_000) { rule.onAllNodesWithText(expected, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun failed() = rule.onAllNodesWithText("That didn't work").fetchSemanticsNodes().isNotEmpty()

    @Test fun answersLocallyAndReportsMissingShizuku() {
        rule.onNodeWithText("Hey P").assertIsDisplayed()
        say("what's my battery level", "Your battery is at")
        say("restart my phone", "Shizuku isn't installed")
        say("my name is Peter", "Nice to meet you, Peter")
        say("what is my name", "Your name is Peter")
        say("open an app that does not exist", "couldn't find an app called")
        rule.onNodeWithContentDescription("Command history").performScrollTo().performClick()
        // History is read from storage, so give the list a moment to arrive.
        rule.waitUntil(10_000) { rule.onAllNodesWithText("restart my phone").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("restart my phone").assertIsDisplayed()
    }

    @Test fun keysAreEncrypted() {
        val stored = SecretVault.encrypt("sk-test")
        assertNotEquals("sk-test", stored)
        assertEquals("sk-test", SecretVault.decrypt(stored))
    }

    @Test fun brandingAndPackage() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("ke.co.converters.heycca", app.packageName)
        assertEquals("Hey P", app.applicationInfo.loadLabel(app.packageManager).toString())
    }
}
