package com.example.jarvisai

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}.launch(
            arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_SMS,
                Manifest.permission.READ_CALENDAR
            )
        )

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setPitch(0.92f)
                tts?.setSpeechRate(1.05f)
            }
        }

        setContent {
            var statusText by remember { mutableStateOf("INITIALIZING CORE...") }
            var replyText by remember { mutableStateOf("Tap the core to speak.") }
            var isListening by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                val modelFile = File(filesDir, "model.litertlm")
                if (!modelFile.exists()) {
                    statusText = "MODEL FILE MISSING"
                    replyText = "Place your .litertlm model at:\n${modelFile.absolutePath}"
                } else {
                    withContext(Dispatchers.IO) {
                        engine = Engine(EngineConfig(modelPath = modelFile.absolutePath)).apply {
                            initialize()
                        }
                        conversation = engine?.createConversation()
                    }
                    statusText = "JARVIS ONLINE (OFFLINE MODE)"
                }
            }

            fun handleCommand(query: String) {
                val lower = query.lowercase()
                if ("play music" in lower || "pause music" in lower) {
                    DeviceBridge.toggleMusic(this@MainActivity)
                }
                val deviceContext = buildString {
                    if ("call" in lower) appendLine(DeviceBridge.getRecentCalls(this@MainActivity))
                    if ("message" in lower || "sms" in lower || "text" in lower) appendLine(DeviceBridge.getRecentSms(this@MainActivity))
                    if ("calendar" in lower || "schedule" in lower) appendLine(DeviceBridge.getUpcomingEvents(this@MainActivity))
                    if ("messenger" in lower || "facebook" in lower) {
                        appendLine(DeviceBridge.recentSocialMessages.take(5).joinToString(" | "))
                    }
                }
                val activeConv = conversation
                if (activeConv == null) {
                    replyText = "Offline model not loaded yet. $deviceContext"
                    tts?.speak(replyText, TextToSpeech.QUEUE_FLUSH, null, "jarvis_out")
                    return
                }
                val fullPrompt = """
                    System: You are Jarvis, a concise personal AI assistant. Answer in under 3 spoken sentences.
                    Device Data: $deviceContext
                    User: $query
                """.trimIndent()

                scope.launch(Dispatchers.IO) {
                    val responseBuilder = StringBuilder()
                    activeConv.sendMessageAsync(fullPrompt).collect { msg ->
                        responseBuilder.append(msg.toString())
                        withContext(Dispatchers.Main) { replyText = responseBuilder.toString() }
                    }
                    withContext(Dispatchers.Main) {
                        statusText = "JARVIS ONLINE (OFFLINE MODE)"
                        tts?.speak(responseBuilder.toString(), TextToSpeech.QUEUE_FLUSH, null, "jarvis_out")
                    }
                }
            }

            fun startListening() {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this@MainActivity).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) { isListening = true; statusText = "LISTENING..." }
                        override fun onResults(results: Bundle?) {
                            isListening = false
                            statusText = "PROCESSING..."
                            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                            handleCommand(spoken)
                        }
                        override fun onError(error: Int) { isListening = false; statusText = "READY" }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                speechRecognizer?.startListening(intent)
            }

            JarvisHudScreen(statusText, replyText, isListening) { startListening() }
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        speechRecognizer?.destroy()
        conversation?.close()
        engine?.close()
        super.onDestroy()
    }
}

@Composable
fun JarvisHudScreen(status: String, response: String, active: Boolean, onTapCore: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "hud").animateFloat(
        initialValue = 0.85f,
        targetValue = if (active) 1.15f else 1.0f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse"
    )
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF050B14)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(status, color = Color(0xFF00E5FF), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp).clickable { onTapCore() }) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(Color(0xFF00E5FF).copy(alpha = 0.25f), radius = (size.minDimension / 2.2f) * pulse)
                drawCircle(Color(0xFF00E5FF), radius = size.minDimension / 3.2f, style = Stroke(width = 6f))
            }
            Text(if (active) "SPEAK" else "TAP", color = Color.White, fontFamily = FontFamily.Monospace)
        }
        Text(response, color = Color(0xFFE0F7FA), fontSize = 16.sp, modifier = Modifier.padding(bottom = 24.dp))
    }
}
