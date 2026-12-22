package ke.co.converters.heycca.device

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** Wakes the screen, shows Android's own unlock prompt, and opens the requested app once unlocked. */
class UnlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<Intent>(TARGET) ?: return finish()
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    try {
                        startActivity(target)
                    } catch (_: Exception) {
                    }
                    finish()
                }

                override fun onDismissCancelled() = finish()
                override fun onDismissError() = finish()
            },
        )
    }

    companion object {
        private const val TARGET = "target"
        fun intent(context: Context, target: Intent): Intent = Intent(context, UnlockActivity::class.java)
            .putExtra(TARGET, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
