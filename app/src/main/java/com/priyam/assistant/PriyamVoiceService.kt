package com.priyam.assistant

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat

/**
 * YE "EARS" HAI.
 * Loop: suno -> agar "Priyam" bola gaya -> "Ji sir" bolo -> agla jo bola
 * wo command hai -> AIBrain ko do -> TaskExecutor se chalwao -> wapas suno.
 *
 * NOTE: Android ka built-in SpeechRecognizer internet/continuous listening
 * ke liye best nahi hai. Production-grade "hey Priyam" ke liye Picovoice
 * Porcupine jaisi offline wake-word library lagani chahiye - abhi demo
 * ke liye hum simple always-listening loop use kar rahe hain.
 */
class PriyamVoiceService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private var brain: AIBrain? = null
    private var listening = false

    companion object {
        const val CHANNEL_ID = "priyam_voice_channel"
        const val WAKE_WORD = "priyam"
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification()
        Speaker.init(this)

        val key = getSharedPreferences("priyam", MODE_PRIVATE).getString("gemini_key", "") ?: ""
        if (key.isNotBlank()) brain = GeminiBrain(apiKey = key)

        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(listener)
        startListeningCycle()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startListeningCycle() {
        if (listening) return
        listening = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        }
        recognizer?.startListening(intent)
    }

    private var awaitingCommand = false

    private val listener = object : RecognitionListener {
        override fun onResults(results: android.os.Bundle?) {
            listening = false
            val heard = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.lowercase() ?: ""

            if (!awaitingCommand) {
                if (heard.contains(WAKE_WORD)) {
                    Speaker.speak(this@PriyamVoiceService, "Ji sir")
                    awaitingCommand = true
                }
                restartSoon()
            } else {
                awaitingCommand = false
                handleCommand(heard)
                restartSoon()
            }
        }

        override fun onError(error: Int) {
            listening = false
            restartSoon()
        }

        override fun onReadyForSpeech(params: android.os.Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: android.os.Bundle?) {}
        override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
    }

    private fun restartSoon() {
        android.os.Handler(mainLooper).postDelayed({ startListeningCycle() }, 300)
    }

    private fun handleCommand(command: String) {
        val b = brain
        if (b == null) {
            Speaker.speak(this, "Sir, abhi mera AI dimaag connect nahi hua hai.")
            return
        }
        b.think(command) { plan ->
            if (plan == null) {
                Speaker.speak(this, "Sorry sir, samajh nahi paaya.")
            } else {
                TaskExecutor.run(this, plan) { success, log ->
                    Speaker.speak(this, if (success) "Ho gaya sir." else "Sir, ye step nahi ho paya.")
                }
            }
        }
    }

    /** Baad me baahar se (MainActivity se) apna AI yaha jod sakte ho */
    fun setBrain(newBrain: AIBrain) {
        brain = newBrain
    }

    private fun startForegroundWithNotification() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Priyam", NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Priyam is listening")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, notification)
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        super.onDestroy()
    }
}
