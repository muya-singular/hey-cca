package ke.co.converters.heycca.voice

import android.app.Activity
import android.os.Bundle
import ke.co.converters.heycca.HeyPApplication

/** Opened by the assistant button or gesture on earbuds and headsets. Wakes P without showing a screen. */
class VoiceCommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as HeyPApplication).graph.engine.onWakeWord()
        finish()
    }
}
