package com.priyam.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat

/**
 * "EARS" — wake word (Priyam / Shree / Jarvis) -> "Ji sir" -> command -> CommandEngine.
 * Ek saath bola gaya command bhi chalta hai: "Priyam WhatsApp kholo".
 * NOTE: SpeechRecognizer loop demo-grade hai; offline reliable wake-word (Porcupine) Part 2 hai.
 */
class PriyamVoiceService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var awaitingCommand = false
    private val handler = Handler(Looper.getMainLooper())

    companion object {
        const val CHANNEL_ID = "priyam_voice_channel"
        val WAKE_WORDS = listOf("priyam", "priya", "shree", "shri", "jarvis")
        @Volatile var running = false
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        startForegroundWithNotification()
        Speaker.init(this)
        running = true
        AppState.status.value = if (Prefs.killSwitch) "Paused" else "Listening"
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(listener)
        startListeningCycle()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    private fun startListeningCycle() {
        if (listening) return
        listening = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try { recognizer?.startListening(intent) } catch (e: Exception) { listening = false; restartSoon(1000) }
    }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            listening = false
            val options = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
            val heard = options.firstOrNull()?.lowercase()?.trim() ?: ""
            if (heard.isNotBlank()) handleHeard(heard)
            restartSoon(350)
        }
        override fun onError(error: Int) {
            listening = false
            // ERROR_NO_MATCH / SPEECH_TIMEOUT normal hain loop me
            restartSoon(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200 else 400)
        }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun handleHeard(heard: String) {
        AppState.lastHeard.value = heard
        if (awaitingCommand) {
            awaitingCommand = false
            AppState.status.value = "Working"
            PriyamOverlay.show(this, "Ji sir", "Kaam kar rahi hoon...")
            CommandEngine.handle(this, heard)
            return
        }
        // Confirmation pending ho to haan/nahi bina wake word ke bhi suno
        if (PendingConfirm.label != null &&
            heard in listOf("haan", "ha", "yes", "confirm", "nahi", "no", "cancel", "kar do", "bhej do")) {
            CommandEngine.handle(this, heard)
            return
        }
        for (wake in WAKE_WORDS) {
            val idx = heard.indexOf(wake)
            if (idx >= 0) {
                val rest = heard.substring(idx + wake.length).trim()
                    .removePrefix(",").trim()
                // Wake appearance: Priyam screen par stylish tareeke se aati hai
                AppState.wakePulse.value++
                AppState.status.value = "Listening"
                SoundFx.wake()
                PriyamOverlay.show(this, "Ji sir", "Sun rahi hoon...")
                Speaker.speak(this, "Ji sir")
                if (rest.length > 2) {
                    handler.postDelayed({ CommandEngine.handle(this, rest) }, 700)
                } else {
                    awaitingCommand = true
                    AppState.status.value = "Listening"
                }
                return
            }
        }
    }

    private fun restartSoon(delay: Long) {
        handler.postDelayed({ if (running) startListeningCycle() }, delay)
    }

    private fun startForegroundWithNotification() {
        val channel = NotificationChannel(CHANNEL_ID, "Priyam AI", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Priyam AI sun rahi hai")
            .setContentText("\"Priyam\" bolo, main haazir ho jaungi")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(1, notification)
    }

    override fun onDestroy() {
        PriyamOverlay.hide()
        running = false
        AppState.status.value = "Idle"
        try { recognizer?.stopListening(); recognizer?.destroy() } catch (e: Exception) {}
        super.onDestroy()
    }
}
