package com.priyam.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Priyam ki awaaz. Hinglish ke liye Hindi locale best result deta hai. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("hi", "IN")
                ready = true
            }
        }
    }

    fun speak(context: Context, text: String) {
        init(context)
        if (ready) {
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, null)
        }
    }
}
