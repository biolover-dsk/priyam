package com.priyam.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Priyam ki awaaz — Hindi TTS. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    /** Priyam bol rahi hai ya nahi — voice engine is time mic pause rakhta hai. */
    @Volatile var isSpeaking = false
        private set
    @Volatile var lastSpokeAt = 0L
        private set
    private val pending = mutableListOf<String>()

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("hi", "IN"))
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.ENGLISH
                }
                tts?.setSpeechRate(1.05f)
                tts?.setOnUtteranceProgressListener(
                    object : android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(id: String?) { isSpeaking = true }
                        override fun onDone(id: String?) {
                            isSpeaking = false; lastSpokeAt = System.currentTimeMillis()
                        }
                        @Deprecated("deprecated")
                        override fun onError(id: String?) {
                            isSpeaking = false; lastSpokeAt = System.currentTimeMillis()
                        }
                    })
                ready = true
                pending.forEach { speakNow(it) }
                pending.clear()
            }
        }
    }

    fun speak(context: Context, text: String) {
        if (text.isBlank()) return
        AppState.lastReply.value = text
        init(context)
        if (ready) speakNow(text) else pending.add(text)
    }

    private fun speakNow(text: String) {
        isSpeaking = true
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "priyam_${System.currentTimeMillis()}")
    }

    fun stop() { tts?.stop(); isSpeaking = false; lastSpokeAt = System.currentTimeMillis() }
}
