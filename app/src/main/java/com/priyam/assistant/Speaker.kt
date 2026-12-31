package com.priyam.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Priyam ki awaaz — Hindi TTS. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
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
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "priyam_${System.currentTimeMillis()}")
    }

    fun stop() { tts?.stop() }
}
