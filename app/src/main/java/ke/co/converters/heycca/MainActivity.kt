package ke.co.converters.heycca

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import java.util.concurrent.Executors

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var status by mutableStateOf("Ready when you are")
    private var transcript by mutableStateOf("Tap the microphone and speak a command.")
    private var listening by mutableStateOf(false)
    private var shizukuState by mutableStateOf("Checking Shizuku…")
    private val worker = Executors.newSingleThreadExecutor()
    private var rebootPending = false

    private val rebootServiceArgs by lazy(LazyThreadSafetyMode.NONE) {
        Shizuku.UserServiceArgs(
            ComponentName(packageName, PrivilegedCommandUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("reboot")
            .tag("heycca-privileged-reboot")
            .version(1)
    }

    private val rebootServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) {
                runOnUiThread {
                    rebootPending = false
                    status = "Privileged service returned no binder"
                    speak("I could not connect to the privileged reboot service.")
                }
                return
            }
            try {
                val result = IPrivilegedCommandService.Stub.asInterface(service).reboot()
                runOnUiThread {
                    rebootPending = false
                    if (result == "REBOOT_DISPATCHED") {
                        status = "Restart command dispatched"
                        speak("Restarting your phone now.")
                    } else {
                        status = "Restart was not dispatched"
                        speak("The restart command was not dispatched.")
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    rebootPending = false
                    status = "Restart failed: ${error.message ?: "Shizuku service error"}"
                    speak("I could not restart the phone. ${error.message ?: "The privileged service failed."}")
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            rebootPending = false
            runOnUiThread { shizukuState = "Shizuku user service disconnected" }
        }
    }

    private val binderListener = Shizuku.OnBinderReceivedListener { refreshShizukuState() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { runOnUiThread { shizukuState = "Shizuku disconnected" } }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQUEST) {
            runOnUiThread {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    shizukuState = "Shizuku permission granted"
                    speak("Hey CCA is ready to restart your phone when you ask.")
                } else {
                    shizukuState = "Shizuku permission denied"
                    speak("Shizuku permission was not granted.")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        refreshShizukuState()

        setContent {
            val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) startListening() else {
                    status = "Microphone permission required"
                    transcript = "Allow microphone access in Android settings to use voice commands."
                }
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF4F8CFF), background = Color(0xFF0B1020))) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF0B1020)) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("HEY CCA", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                            Text("Your personal voice assistant", color = Color(0xFF9AA8C4), fontSize = 14.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(190.dp).background(Color(0xFF172746), CircleShape), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(148.dp).background(if (listening) Color(0xFF2563EB) else Color(0xFF1D4ED8), CircleShape), contentAlignment = Alignment.Center) {
                                    Text(if (listening) "•••" else "CCA", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                            Text(status, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            Text(transcript, color = Color(0xFFB8C4D9), fontSize = 15.sp, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(18.dp))
                            Text("Shizuku: $shizukuState", color = if (shizukuState.contains("ready", true) || shizukuState.contains("granted", true)) Color(0xFF86EFAC) else Color(0xFFFBBF24), fontSize = 13.sp, textAlign = TextAlign.Center)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Button(
                                onClick = {
                                    if (listening) stopListening()
                                    else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
                                    else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier.fillMaxWidth().height(58.dp),
                                shape = RoundedCornerShape(18.dp)
                            ) { Text(if (listening) "STOP LISTENING" else "TAP TO SPEAK", fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = { requestShizukuPermission() }, modifier = Modifier.fillMaxWidth()) {
                                Text("CONNECT SHIZUKU")
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Say: ‘restart my phone’ or ‘open WhatsApp’", color = Color(0xFF71809D), fontSize = 11.sp, textAlign = TextAlign.Center)
                            Text("Manual voice mode • Wake phrase not included yet", color = Color(0xFF71809D), fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }

    private fun refreshShizukuState() {
        runOnUiThread {
            shizukuState = when {
                !Shizuku.pingBinder() -> "Not running — start Shizuku"
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> "Connected and authorized"
                else -> "Connected — permission needed"
            }
        }
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            shizukuState = "Shizuku is not running. Start it first."
            speak("Shizuku is not running. Please start Shizuku first.")
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            shizukuState = "Connected and authorized"
            speak("Shizuku is already authorized.")
        } else {
            Shizuku.requestPermission(SHIZUKU_REQUEST)
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "Speech recognition unavailable"
            speak("Speech recognition is not available on this phone.")
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { listening = true; status = "Listening…" }
                    override fun onBeginningOfSpeech() { status = "I can hear you" }
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() { listening = false; status = "Processing…" }
                    override fun onError(error: Int) { listening = false; status = speechError(error) }
                    override fun onResults(results: Bundle?) {
                        listening = false
                        val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (words.isNullOrBlank()) { status = "No speech recognised"; speak("I did not catch that. Please try again.") }
                        else { transcript = words; status = "Command received"; handleCommand(words) }
                    }
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Hey CCA")
            }
            status = "Starting microphone…"
            recognizer?.startListening(intent)
        } catch (e: Exception) { listening = false; status = "Speech recognition failed"; transcript = e.localizedMessage ?: "Try again." }
    }

    private fun handleCommand(raw: String) {
        val command = raw.lowercase(Locale.ROOT).trim()
        when {
            listOf("restart my phone", "reboot my phone", "restart phone", "reboot phone", "restart the phone").any { command.contains(it) } -> rebootPhone()
            command.startsWith("open ") -> openApp(command.removePrefix("open ").trim())
            else -> { status = "Command not configured yet"; speak("I heard you say $raw. That command is not configured yet.") }
        }
    }

    private fun rebootPhone() {
        if (rebootPending) {
            status = "Restart request already in progress"
            return
        }
        if (!Shizuku.pingBinder()) {
            status = "Cannot restart: Shizuku is unavailable"
            speak("I cannot restart the phone because Shizuku is not running. Start Shizuku and try again.")
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            status = "Shizuku authorization required"
            speak("Please connect and authorize Hey CCA with Shizuku first.")
            requestShizukuPermission()
            return
        }

        rebootPending = true
        status = "Connecting to privileged reboot service…"
        try {
            Shizuku.bindUserService(rebootServiceArgs, rebootServiceConnection)
        } catch (error: Exception) {
            rebootPending = false
            status = "Could not start reboot service: ${error.message ?: "Shizuku error"}"
            speak("I could not start the privileged reboot service.")
        }
    }

    private fun openApp(name: String) {
        val packages = mapOf(
            "whatsapp" to "com.whatsapp", "facebook" to "com.facebook.katana",
            "youtube" to "com.google.android.youtube", "instagram" to "com.instagram.android",
            "gmail" to "com.google.android.gm", "chrome" to "com.android.chrome",
            "settings" to "com.android.settings", "camera" to "com.android.camera"
        )
        val pkg = packages[name]
        if (pkg == null) { status = "App shortcut not configured"; speak("I do not have an app shortcut for $name yet."); return }
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch == null) { status = "$name is not installed"; speak("$name is not installed."); return }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
        status = "Opening $name"
        speak("Opening $name.")
    }

    private fun stopListening() { recognizer?.stopListening(); listening = false; status = "Stopped listening" }
    private fun speak(message: String) { if (ttsReady) tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "heycca-response") }
    override fun onInit(result: Int) {
        ttsReady = result == TextToSpeech.SUCCESS
        if (ttsReady) {
            val r = tts?.setLanguage(Locale.US)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) { ttsReady = false; status = "English TTS voice unavailable" }
        }
    }
    private fun speechError(error: Int) = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error"
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I did not hear a command"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service busy"
        else -> "Speech recognition error ($error)"
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        try {
            Shizuku.unbindUserService(rebootServiceArgs, rebootServiceConnection, true)
        } catch (_: Exception) { }
        recognizer?.destroy(); tts?.stop(); tts?.shutdown(); worker.shutdownNow()
        super.onDestroy()
    }

    companion object { private const val SHIZUKU_REQUEST = 7301 }
}
