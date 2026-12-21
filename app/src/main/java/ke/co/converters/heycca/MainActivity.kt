package ke.co.converters.heycca

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku
import ke.co.converters.heycca.shizuku.IPrivilegedCommandService
import ke.co.converters.heycca.shizuku.PrivilegedCommandUserService
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private var message by mutableStateOf("Tap the button and speak.")
    private var status by mutableStateOf("Ready")
    private var listening by mutableStateOf(false)
    private var handsFreeEnabled = false
    private var shizukuStatus by mutableStateOf("Checking Shizuku…")
    private var rebootBinding by mutableStateOf(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rebootTimeout: Runnable = Runnable {
        if (rebootBinding) {
            rebootBinding = false
            status = "Shizuku reboot service timed out. Check Shizuku authorization and try again."
            speak("The reboot service did not respond. Please check Shizuku and try again.")
            try { Shizuku.unbindUserService(userServiceArgs, rebootConnection, true) } catch (_: Exception) { }
        }
    }

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(packageName, PrivilegedCommandUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("reboot")
            .tag("hey-cca-reboot-v2")
            .version(2)
    }

    private val rebootConnection: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            mainHandler.removeCallbacks(rebootTimeout)
            rebootBinding = false
            if (binder == null) {
                status = "Reboot service did not connect"
                speak("The reboot service did not connect.")
                return
            }

            try {
                val service = IPrivilegedCommandService.Stub.asInterface(binder)
                val result = service.reboot()
                try { Shizuku.unbindUserService(userServiceArgs, this, true) } catch (_: Exception) { }
                status = if (result == "REBOOT_DISPATCHED") {
                    "Restart command sent"
                } else {
                    "Restart command was not sent"
                }
                speak(if (result == "REBOOT_DISPATCHED") "Restarting your phone." else "The restart command was not sent.")
            } catch (e: Exception) {
                status = "Restart failed: ${e.message ?: "service error"}"
                speak("I could not restart the phone.")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            mainHandler.removeCallbacks(rebootTimeout)
            rebootBinding = false
            shizukuStatus = "Shizuku service disconnected"
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        updateShizukuStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread { shizukuStatus = "Shizuku is disconnected" }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST) {
                runOnUiThread {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        shizukuStatus = "Connected and authorized"
                        speak("Hey CCA is authorized.")
                    } else {
                        shizukuStatus = "Permission denied"
                        speak("Shizuku permission was denied.")
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        textToSpeech = TextToSpeech(this, this)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        updateShizukuStatus()

        setContent {
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) enableHandsFreeMode() else {
                    status = "Notification permission is recommended for hands-free mode"
                    enableHandsFreeMode()
                }
            }

            val microphonePermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) beginListening() else {
                    status = "Microphone permission is required"
                    message = "Allow microphone access in Android settings."
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF4D8DFF),
                background = Color(0xFF0A1020),
                surface = Color(0xFF121D33)
            )) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A1020)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "HEY CCA",
                                color = Color.White,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 3.sp
                            )
                            Text(
                                text = "Your Android voice assistant",
                                color = Color(0xFF9BAAC5),
                                fontSize = 14.sp
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(176.dp)
                                    .background(Color(0xFF172B50), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(132.dp)
                                        .background(
                                            if (listening) Color(0xFF2563EB) else Color(0xFF1D4ED8),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (listening) "•••" else "CCA",
                                        color = Color.White,
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(Modifier.height(24.dp))
                            Text(status, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                message,
                                color = Color(0xFFB8C5DA),
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = "Shizuku: $shizukuStatus",
                                color = if (shizukuStatus.contains("authorized", true)) Color(0xFF86EFAC) else Color(0xFFFBBF24),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Button(
                                onClick = {
                                    if (listening) {
                                        stopListening()
                                    } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        // The offline wake-word service owns AudioRecord. Stop it
                                        // before starting Android SpeechRecognizer; Android does
                                        // not reliably allow both to capture the microphone.
                                        val resumeHandsFree = handsFreeEnabled
                                        stopWakeWordService()
                                        mainHandler.postDelayed({
                                            if (resumeHandsFree) handsFreeEnabled = true
                                            beginListening()
                                        }, 650L)
                                    } else {
                                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text(if (listening) "STOP LISTENING" else "TAP TO SPEAK", fontWeight = FontWeight.Bold)
                            }

                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = { requestShizukuAccess() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("CONNECT SHIZUKU")
                            }

                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else enableHandsFreeMode()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("ENABLE HEY CCA HANDS-FREE")
                            }

                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Try: “open WhatsApp” or “restart my phone”",
                                color = Color(0xFF8190AA),
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Hands-free mode listens for “Hey CCA” offline.",
                                color = Color(0xFF687995),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            status = "Hey CCA activated"
            message = "I heard you. What can I do?"
            mainHandler.postDelayed({ beginListening() }, 600L)
        }
    }

    private fun updateShizukuStatus() {
        runOnUiThread {
            shizukuStatus = when {
                !Shizuku.pingBinder() -> "Not running — start Shizuku"
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> "Connected and authorized"
                else -> "Connected — permission needed"
            }
        }
    }

    private fun enableHandsFreeMode() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MICROPHONE_PERMISSION_REQUEST)
            status = "Allow microphone access, then tap hands-free again"
            return
        }
        startWakeWordListener()
    }

    private fun stopWakeWordService() {
        try {
            stopService(Intent(this, WakeWordService::class.java))
        } catch (_: Exception) {
            // Service may already be stopped.
        }
    }

    private fun startWakeWordListener() {
        handsFreeEnabled = true
        try {
            val serviceIntent = Intent(this, WakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
            status = "Hands-free listening is starting"
            message = "Say “Hey CCA” when the listening notification appears."
        } catch (e: Exception) {
            status = "Could not start hands-free mode"
            message = e.localizedMessage ?: "Check microphone permission."
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false)) {
            message = "I heard you. What can I do?"
            status = "Hey CCA activated"
            beginListening()
        }
    }

    private fun requestShizukuAccess() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus = "Shizuku is not running"
            speak("Start Shizuku first, then connect again.")
            return
        }

        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            shizukuStatus = "Connected and authorized"
            speak("Shizuku is already authorized.")
        } else {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST)
        }
    }

    private fun beginListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "Speech recognition unavailable"
            speak("Speech recognition is not available on this phone.")
            return
        }

        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                        status = "Listening…"
                    }

                    override fun onBeginningOfSpeech() {
                        status = "I can hear you"
                    }

                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        listening = false
                        status = "Processing…"
                    }

                    override fun onError(error: Int) {
                        listening = false
                        status = speechErrorMessage(error)
                        if (handsFreeEnabled) {
                            mainHandler.postDelayed({
                                if (!isFinishing) startWakeWordListener()
                            }, 1200L)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false
                        val spokenText = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()

                        if (spokenText.isNullOrBlank()) {
                            status = "No speech detected"
                            speak("I did not catch that. Please try again.")
                        } else {
                            message = spokenText
                            status = "Command received"
                            handleVoiceCommand(spokenText)
                            if (handsFreeEnabled && !commandRestartsPhone(spokenText)) {
                                mainHandler.postDelayed({
                                    if (!isFinishing) startWakeWordListener()
                                }, 1200L)
                            }
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                // Use a widely supported English recognition locale instead of a
                // device-specific regional locale that may not have a recognizer model.
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Hey CCA")
            }

            status = "Starting microphone…"
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            listening = false
            status = "Could not start speech recognition"
            message = e.localizedMessage ?: "Please try again."
        }
    }

    private fun commandRestartsPhone(spokenText: String): Boolean {
        val command = spokenText.lowercase(Locale.ROOT).trim()
        return command.contains("restart my phone") ||
            command.contains("reboot my phone") ||
            command == "restart phone" ||
            command == "reboot phone" ||
            command == "restart the phone"
    }

    private fun handleVoiceCommand(spokenText: String) {
        val command = spokenText.lowercase(Locale.ROOT).trim()

        when {
            command.contains("restart my phone") ||
                command.contains("reboot my phone") ||
                command == "restart phone" ||
                command == "reboot phone" ||
                command == "restart the phone" -> restartPhone()

            command.startsWith("open ") -> openApplication(command.removePrefix("open ").trim())

            else -> {
                status = "Command not configured"
                speak("I heard $spokenText, but that command is not configured yet.")
            }
        }
    }

    private fun restartPhone() {
        if (rebootBinding) {
            status = "Restart request is already running"
            return
        }

        if (!Shizuku.pingBinder()) {
            status = "Shizuku is not running"
            speak("I cannot restart the phone. Start Shizuku first.")
            return
        }

        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            status = "Shizuku authorization required"
            speak("Please authorize Hey CCA in Shizuku first.")
            requestShizukuAccess()
            return
        }

        rebootBinding = true
        status = "Requesting restart…"
        try {
            Shizuku.bindUserService(userServiceArgs, rebootConnection)
            mainHandler.postDelayed(rebootTimeout, 15000L)
        } catch (e: Exception) {
            mainHandler.removeCallbacks(rebootTimeout)
            rebootBinding = false
            status = "Could not connect to Shizuku service: ${e.message ?: "unknown error"}"
            speak("The restart service could not be started.")
        }
    }

    private fun openApplication(appName: String) {
        if (appName == "settings") {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            status = "Opening Settings"
            speak("Opening Settings.")
            return
        }

        if (appName == "camera") {
            try {
                startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
                status = "Opening Camera"
                speak("Opening Camera.")
            } catch (e: Exception) {
                status = "Camera app unavailable"
                speak("I could not open the camera.")
            }
            return
        }

        val packages = mapOf(
            "whatsapp" to "com.whatsapp",
            "facebook" to "com.facebook.katana",
            "youtube" to "com.google.android.youtube",
            "instagram" to "com.instagram.android",
            "gmail" to "com.google.android.gm",
            "chrome" to "com.android.chrome"
        )

        val packageNameToOpen = packages[appName]
        if (packageNameToOpen == null) {
            status = "App shortcut not configured"
            speak("I do not have a shortcut for $appName.")
            return
        }

        val launchIntent = packageManager.getLaunchIntentForPackage(packageNameToOpen)
        if (launchIntent == null) {
            status = "$appName is not installed"
            speak("$appName is not installed.")
            return
        }

        startActivity(launchIntent)
        status = "Opening $appName"
        speak("Opening $appName.")
    }

    private fun stopListening() {
        handsFreeEnabled = false
        try { speechRecognizer?.cancel() } catch (_: Exception) { }
        try { speechRecognizer?.destroy() } catch (_: Exception) { }
        speechRecognizer = null
        stopWakeWordService()
        listening = false
        status = "Stopped listening"
    }

    private fun speak(text: String) {
        if (ttsReady) {
            textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hey-cca-response")
        }
    }

    override fun onInit(result: Int) {
        ttsReady = result == TextToSpeech.SUCCESS
        if (ttsReady) {
            val languageResult = textToSpeech?.setLanguage(Locale.getDefault())
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                ttsReady = false
                status = "Text-to-speech voice unavailable"
            }
        }
    }

    private fun speechErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error"
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I did not hear a command"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy"
        else -> "Speech recognition error ($error)"
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)

        mainHandler.removeCallbacks(rebootTimeout)
        try {
            Shizuku.unbindUserService(userServiceArgs, rebootConnection, true)
        } catch (_: Exception) {
            // The service may not have been bound.
        }

        speechRecognizer?.destroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST = 7301
        private const val MICROPHONE_PERMISSION_REQUEST = 7302
    }
}
