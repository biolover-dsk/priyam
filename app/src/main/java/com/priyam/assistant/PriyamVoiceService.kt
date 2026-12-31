package com.priyam.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.media.AudioManager
import android.os.PowerManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskListener
import org.vosk.android.SpeechService

/**
 * "EARS" v3 — Shree jaisi lagataar sunne wali Priyam, bina mic beep ke.
 *
 * 1) WAKE (lagataar, offline, beep-free): Vosk small Hindi model phone ke
 *    andar sunta hai. "Priyam" sunte hi overlay + "Ji sir". Awaaz phone se
 *    bahar nahi jaati. Model na ho to fixed SpeechRecognizer loop (beep
 *    suppression + backoff) fallback hai — purana beep-loop kabhi nahi.
 * 2) COMMAND: wake ke baad SpeechRecognizer hi-IN partial results ke saath,
 *    beep muted. Fail ho to Vosk se hi command.
 * 3) Priyam khud bol rahi ho to mic pause — apni awaaz par trigger nahi.
 */
class PriyamVoiceService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var audioManager: AudioManager? = null
    private var mutedStreams = false

    private var voskModel: Model? = null
    private var voskService: SpeechService? = null
    @Volatile private var awaitingCommand = false
    @Volatile private var commandViaVosk = false
    private var lastWakeAt = 0L
    private var commandDeadline = 0L

    private var recognizer: SpeechRecognizer? = null
    @Volatile private var srActive = false
    @Volatile private var srMode = SR_NONE
    private var srErrorStreak = 0
    private var srOfflineFails = 0
    private var srUseOffline = true
    private var srPartialHandled = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var unlockReceiver: BroadcastReceiver? = null

    companion object {
        const val CHANNEL_ID = "priyam_voice_channel"
        val WAKE_WORDS = listOf(
            "priyam", "priya", "shree", "shri", "jarvis",
            "प्रियम", "प्रिया", "प्रियाम", "श्री", "जार्विस", "जारविस"
        )
        @Volatile var running = false
        private const val SR_NONE = 0
        private const val SR_WAKE = 1
        private const val SR_COMMAND = 2
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        startForegroundWithNotification()
        Speaker.init(this)
        running = true
        AppState.status.value = if (Prefs.killSwitch) "Paused" else "Listening"
        acquireWakeLockIfNeeded()
        registerUnlockReceiver()
        startEars()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    private fun startEars() {
        if (Prefs.killSwitch) {
            AppState.voiceState.value = "Ruki hui hai (kill switch ON)"
            return
        }
        if (VoiceModel.isInstalled(this)) startVosk()
        else {
            AppState.voiceState.value =
                "Sun rahi hoon (Google voice) — offline kaan ke liye Settings se voice model download karo"
            startSrWake()
        }
    }

    private fun startVosk() {
        Thread {
            try {
                val model = Model(VoiceModel.modelDir(this).absolutePath)
                val rec = Recognizer(model, 16000.0f)
                val service = SpeechService(rec, 16000.0f)
                handler.post {
                    if (!running) { service.shutdown(); return@post }
                    voskModel = model
                    voskService = service
                    service.startListening(voskListener)
                    AppState.voiceState.value = "Sun rahi hoon (offline, bina beep)"
                    AppState.status.value = "Listening"
                    Prefs.audit(this, "Voice", "Vosk wake ON", "offline continuous")
                }
            } catch (e: Throwable) {
                handler.post {
                    AppState.voiceState.value =
                        "Offline kaan load nahi hua, Google voice se sun rahi hoon"
                    Prefs.audit(this, "Voice", "Vosk fail -> SR fallback", e.message ?: "")
                    startSrWake()
                }
            }
        }.start()
    }

    private fun pauseVosk(pause: Boolean) {
        try { voskService?.setPause(pause) } catch (e: Throwable) {}
    }

    private val voskListener = object : VoskListener {
        override fun onPartialResult(hypothesis: String?) {
            val text = parseVosk(hypothesis, "partial")
            if (text.isNotBlank()) onHeardText(text, isFinal = false)
        }
        override fun onResult(hypothesis: String?) {
            val text = parseVosk(hypothesis, "text")
            if (text.isNotBlank()) onHeardText(text, isFinal = true)
        }
        override fun onFinalResult(hypothesis: String?) {
            val text = parseVosk(hypothesis, "text")
            if (text.isNotBlank()) onHeardText(text, isFinal = true)
        }
        override fun onError(exception: Exception?) {
            AppState.voiceState.value = "Mic me gadbad, dobara jod rahi hoon..."
            handler.postDelayed({
                if (running && !Prefs.killSwitch) {
                    try { voskService?.shutdown() } catch (e: Throwable) {}
                    voskService = null
                    startVosk()
                }
            }, 3000)
        }
        override fun onTimeout() {}
    }

    private fun parseVosk(json: String?, key: String): String = try {
        if (json.isNullOrBlank()) "" else JSONObject(json).optString(key, "").trim()
    } catch (e: Exception) { "" }

    private fun onHeardText(raw: String, isFinal: Boolean) {
        if (!running || Prefs.killSwitch) return
        if (Speaker.isSpeaking ||
            System.currentTimeMillis() - Speaker.lastSpokeAt < 450) return
        val heard = raw.lowercase().trim()
        if (heard.isBlank()) return
        AppState.heardLive.value = heard
        AppState.micLevel.value = 0.7f
        handler.postDelayed({ AppState.micLevel.value = 0.15f }, 350)

        if (awaitingCommand && commandViaVosk) {
            if (System.currentTimeMillis() > commandDeadline) {
                awaitingCommand = false; commandViaVosk = false
                AppState.voiceState.value = "Sun rahi hoon (offline, bina beep)"
                return
            }
            if (isFinal && heard.length > 2) {
                awaitingCommand = false; commandViaVosk = false
                runCommand(transliterate(heard))
            }
            return
        }

        if (PendingConfirm.label != null && isFinal &&
            heard in listOf("haan", "ha", "yes", "confirm", "nahi", "no", "cancel",
                "kar do", "bhej do", "हाँ", "हां", "नहीं", "नही")) {
            runCommand(transliterate(heard))
            return
        }

        for (wake in WAKE_WORDS) {
            val idx = heard.indexOf(wake)
            if (idx >= 0) {
                val now = System.currentTimeMillis()
                if (now - lastWakeAt < 3000) return
                lastWakeAt = now
                val rest = heard.substring(idx + wake.length).trim()
                    .removePrefix(",").removePrefix("।").trim()
                onWake(transliterate(rest))
                return
            }
        }
        // Door mode: aadha suna wake word bhi pakdo (door se awaaz dhundhli aati hai)
        if (Prefs.distanceMode == 2) {
            val fuzzy = listOf("priya", "priyam", "priyama", "preeyam", "priyan",
                "प्रिया", "प्रियम", "shree", "shri")
            val token = heard.split(" ").firstOrNull() ?: ""
            if (fuzzy.any { token.startsWith(it.take(4)) && token.length >= 4 } ||
                heard.contains("priya")) {
                val now = System.currentTimeMillis()
                if (now - lastWakeAt >= 3000) {
                    lastWakeAt = now
                    onWake("")
                    return
                }
            }
        }
        if (isFinal) AppState.lastHeard.value = heard
    }

    private fun isLocked(): Boolean = try {
        (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager)
            .isKeyguardLocked
    } catch (e: Throwable) { false }

    private fun acquireWakeLockIfNeeded() {
        if (!Prefs.screenOffListen || Prefs.killSwitch) return
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                "PriyamAI::ScreenOffListen").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Throwable) {}
    }

    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (e: Throwable) {}
        wakeLock = null
    }

    /** Lock me diya screen-wala kaam unlock hote hi chalao. */
    private fun registerUnlockReceiver() {
        unlockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                val task = Prefs.pendingUnlockTask
                if (task.isNotBlank()) {
                    Prefs.pendingUnlockTask = ""
                    Speaker.speak(context, "Ji sir, unlock ho gaya, ab wo kaam kar rahi hoon.")
                    handler.postDelayed({ CommandEngine.handle(context, task) }, 900)
                }
            }
        }
        try {
            registerReceiver(unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT))
        } catch (e: Throwable) {}
    }

    private fun onWake(restOfSentence: String) {
        AppState.wakePulse.value++
        AppState.status.value = "Listening"
        AppState.voiceState.value = "Ji sir, sun rahi hoon..."
        SoundFx.wake()
        PriyamOverlay.show(this, "Ji sir", "Sun rahi hoon...")
        pauseVosk(true)
        Speaker.speak(this, "Ji sir")
        if (restOfSentence.length > 2) {
            waitForTtsThen { runCommand(restOfSentence); resumeWake() }
        } else {
            awaitingCommand = true
            commandDeadline = System.currentTimeMillis() + 12000
            waitForTtsThen { captureCommand() }
        }
    }

    private fun waitForTtsThen(block: () -> Unit) {
        handler.postDelayed({
            if (!running) return@postDelayed
            if (Speaker.isSpeaking) waitForTtsThen(block) else block()
        }, 350)
    }

    private fun resumeWake() {
        awaitingCommand = false
        commandViaVosk = false
        srMode = SR_NONE
        if (voskService != null) {
            pauseVosk(false)
            AppState.voiceState.value = "Sun rahi hoon (offline, bina beep)"
            AppState.status.value = "Listening"
        } else if (running && !Prefs.killSwitch) {
            startSrWake()
        }
    }

    private fun runCommand(command: String) {
        // Lock/screen-off: call, torch, alarm, time jaise kaam seedha honge.
        // Screen wala kaam unlock maangega — lock bypass kabhi nahi.
        if (isLocked()) {
            val c = command.lowercase()
            val needsScreen = listOf("kholo", "khol do", "whatsapp", "instagram",
                "youtube", "scroll", "click", "type", "screenshot", "screen padho",
                "search karo", "camera", "gallery", "settings kholo")
                .any { c.contains(it) } && !c.contains("call")
            if (needsScreen) {
                Prefs.pendingUnlockTask = command
                Speaker.speak(this, "Sir, is kaam ke liye phone unlock karna hoga. " +
                    "Unlock karte hi main ye kaam kar dungi, yaad rakh liya hai.")
                Prefs.audit(this, command, "LOCKED QUEUE", "unlock par chalega")
                AppState.voiceState.value = "Unlock ka intezaar — kaam yaad rakha hai"
                handler.postDelayed({ resumeWake() }, 1200)
                return
            }
        }
        AppState.lastHeard.value = command
        AppState.status.value = "Working"
        AppState.voiceState.value = "Kaam kar rahi hoon..."
        PriyamOverlay.show(this, "Ji sir", "Kaam kar rahi hoon...")
        CommandEngine.handle(this, command)
        handler.postDelayed({ if (running && !awaitingCommand) resumeWake() }, 1500)
    }

    private fun captureCommand() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            captureCommandViaVosk("Google voice service nahi mila")
            return
        }
        AppState.voiceState.value = "Bolo sir, sun rahi hoon..."
        startSr(SR_COMMAND)
    }

    private fun captureCommandViaVosk(reason: String) {
        if (voskService != null) {
            commandViaVosk = true
            commandDeadline = System.currentTimeMillis() + 10000
            AppState.voiceState.value = "Bolo sir, offline sun rahi hoon... ($reason)"
            pauseVosk(false)
            handler.postDelayed({
                if (awaitingCommand && commandViaVosk) {
                    awaitingCommand = false; commandViaVosk = false
                    AppState.voiceState.value = "Kuch suna nahi sir, phir Priyam bolo"
                    resumeWake()
                }
            }, 10500)
        } else {
            awaitingCommand = false
            AppState.voiceState.value = "Mic band hai — $reason"
            Speaker.speak(this, "Sir, mic se sun nahi payi. Phir Priyam bolo.")
            resumeWake()
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (recognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return null
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(srListener)
        }
        return recognizer
    }

    private fun recreateRecognizer() {
        try { recognizer?.cancel(); recognizer?.destroy() } catch (e: Throwable) {}
        recognizer = null
        ensureRecognizer()
    }

    private fun startSrWake() {
        if (!running || Prefs.killSwitch || voskService != null) return
        if (Speaker.isSpeaking) {
            handler.postDelayed({ startSrWake() }, 600)
            return
        }
        startSr(SR_WAKE)
    }

    private fun startSr(mode: Int) {
        if (srActive) return
        val rec = ensureRecognizer()
        if (rec == null) {
            AppState.voiceState.value =
                "Mic band hai — phone me Google speech service nahi mila"
            if (mode == SR_COMMAND) captureCommandViaVosk("speech service nahi hai")
            return
        }
        srMode = mode
        srPartialHandled = false
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, srUseOffline)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
        }
        muteBeeps()
        try {
            rec.startListening(intent)
            srActive = true
            handler.postDelayed({ unmuteBeeps() }, 700)
        } catch (e: Throwable) {
            srActive = false
            unmuteBeeps()
            scheduleSrRestart(mode, backoffMs())
        }
    }

    private fun backoffMs(): Long =
        minOf(15000L, 1000L shl minOf(srErrorStreak, 4))

    private fun scheduleSrRestart(mode: Int, delay: Long) {
        handler.postDelayed({
            if (!running || Prefs.killSwitch) return@postDelayed
            if (mode == SR_COMMAND) {
                if (awaitingCommand) captureCommandViaVosk("Google voice fail")
            } else if (voskService == null) startSrWake()
        }, delay)
    }

    private val srListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            srErrorStreak = 0
            AppState.voiceState.value = when (srMode) {
                SR_COMMAND -> "Bolo sir, sun rahi hoon..."
                else -> if (srUseOffline) "Sun rahi hoon (offline try)"
                        else "Sun rahi hoon (online voice — awaaz Google ko jaati hai)"
            }
        }
        override fun onBeginningOfSpeech() { AppState.micLevel.value = 0.8f }
        override fun onRmsChanged(rmsdB: Float) {
            AppState.micLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { AppState.micLevel.value = 0.1f }
        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.lowercase()?.trim().orEmpty()
            if (text.isBlank() || Speaker.isSpeaking) return
            AppState.heardLive.value = text
            if (srMode == SR_WAKE && !srPartialHandled) {
                for (wake in WAKE_WORDS) {
                    val idx = text.indexOf(wake)
                    if (idx >= 0) {
                        srPartialHandled = true
                        val rest = text.substring(idx + wake.length).trim()
                            .removePrefix(",").trim()
                        try { recognizer?.cancel() } catch (e: Throwable) {}
                        srActive = false
                        onWake(rest)
                        return
                    }
                }
            }
        }
        override fun onResults(results: Bundle?) {
            srActive = false
            unmuteBeeps()
            srErrorStreak = 0
            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.lowercase()?.trim().orEmpty()
            when (srMode) {
                SR_COMMAND -> {
                    srMode = SR_NONE
                    if (heard.length > 1) {
                        awaitingCommand = false
                        runCommand(heard)
                    } else captureCommandViaVosk("kuch suna nahi")
                }
                SR_WAKE -> {
                    if (heard.isNotBlank()) onHeardText(heard, isFinal = true)
                    if (!awaitingCommand && voskService == null)
                        handler.postDelayed({ startSrWake() }, 500)
                }
                else -> {}
            }
        }
        override fun onError(error: Int) {
            srActive = false
            unmuteBeeps()
            AppState.micLevel.value = 0f
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (srUseOffline) {
                        srOfflineFails++
                        if (srOfflineFails >= 3) {
                            srUseOffline = false
                            AppState.voiceState.value =
                                "Offline Hindi pack nahi mila, online voice use kar rahi hoon"
                            Prefs.audit(this@PriyamVoiceService, "Voice",
                                "Offline fail -> online SR", "3 baar no-match")
                        }
                    }
                    if (srMode == SR_COMMAND) captureCommandViaVosk("kuch suna nahi")
                    else handler.postDelayed({ startSrWake() }, 900)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> {
                    srErrorStreak++
                    recreateRecognizer()
                    AppState.voiceState.value = "Mic dobara jod rahi hoon..."
                    scheduleSrRestart(srMode, backoffMs())
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    AppState.voiceState.value =
                        "Mic band hai — Microphone permission do (Settings screen)"
                    Prefs.audit(this@PriyamVoiceService, "Voice", "Mic permission nahi", "")
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    srErrorStreak++
                    if (!srUseOffline) srUseOffline = true
                    AppState.voiceState.value = "Network gadbad, dobara try kar rahi hoon..."
                    scheduleSrRestart(srMode, backoffMs())
                }
                else -> {
                    srErrorStreak++
                    AppState.voiceState.value = "Mic me gadbad, dobara jod rahi hoon..."
                    scheduleSrRestart(srMode, backoffMs())
                }
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun muteBeeps() {
        val am = audioManager ?: return
        if (mutedStreams) return
        try {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_MUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION,
                AudioManager.ADJUST_MUTE, 0)
            mutedStreams = true
        } catch (e: Throwable) {}
    }

    private fun unmuteBeeps() {
        val am = audioManager ?: return
        if (!mutedStreams) return
        try {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_UNMUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION,
                AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: Throwable) {}
        mutedStreams = false
    }

    /** Vosk Hindi (Devanagari) command ke aam shabdon ko Hinglish me badlo. */
    private fun transliterate(text: String): String {
        var t = text
        val map = listOf(
            "व्हाट्सएप" to "whatsapp", "व्हाट्स अप" to "whatsapp",
            "यूट्यूब" to "youtube", "इंस्टाग्राम" to "instagram",
            "कैमरा" to "camera", "टॉर्च" to "torch", "अलार्म" to "alarm",
            "खोलो" to "kholo", "खोल" to "khol", "बंद" to "band",
            "चालू" to "chalu", "करो" to "karo", "कर" to "kar",
            "दिखाओ" to "dikhao", "बताओ" to "batao", "सुनाओ" to "sunao",
            "पढ़ो" to "padho", "स्क्रीन" to "screen", "बैटरी" to "battery",
            "समय" to "time", "टाइम" to "time", "फोटो" to "photo",
            "वीडियो" to "video", "गाना" to "gana", "चलाओ" to "chalao",
            "लगाओ" to "lagao", "भेजो" to "bhejo", "कॉल" to "call",
            "मैसेज" to "message", "इमेज" to "image", "तस्वीर" to "image",
            "बनाओ" to "banao", "हाँ" to "haan", "हां" to "haan",
            "नहीं" to "nahi", "नही" to "nahi", "ऊपर" to "upar",
            "नीचे" to "neeche", "स्क्रॉल" to "scroll", "सर्च" to "search",
            "ढूंढो" to "dhundho", "कितनी" to "kitni", "कितना" to "kitna",
            "है" to "hai", "मेरा" to "mera", "मेरी" to "meri",
            "नाम" to "naam", "याद" to "yaad", "रखो" to "rakho",
            "भूल" to "bhool", "जाओ" to "jao", "क्या" to "kya"
        )
        for ((hi, roman) in map) t = t.replace(hi, roman)
        return t.trim()
    }

    private fun startForegroundWithNotification() {
        val channel = NotificationChannel(CHANNEL_ID, "Priyam AI",
            NotificationManager.IMPORTANCE_LOW)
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
        awaitingCommand = false
        AppState.status.value = "Idle"
        AppState.voiceState.value = "Band hai"
        AppState.micLevel.value = 0f
        unmuteBeeps()
        releaseWakeLock()
        try { unlockReceiver?.let { unregisterReceiver(it) } } catch (e: Throwable) {}
        try { voskService?.stop(); voskService?.shutdown() } catch (e: Throwable) {}
        voskService = null
        try { recognizer?.cancel(); recognizer?.destroy() } catch (e: Throwable) {}
        recognizer = null
        super.onDestroy()
    }
}
