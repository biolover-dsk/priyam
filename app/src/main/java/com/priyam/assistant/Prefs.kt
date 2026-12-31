package com.priyam.assistant

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App ki saari settings + audit log. Sab kuch app-private storage me, koi key hardcode nahi. */
object Prefs {
    private const val NAME = "priyam"

    fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    fun spHolder() = _ctx?.let { sp(it) }

    // Security layer
    var killSwitch: Boolean
        get() = _ctx?.let { sp(it).getBoolean("kill_switch", false) } ?: false
        set(v) { _ctx?.let { sp(it).edit().putBoolean("kill_switch", v).apply() }; AppState.kill.value = v }

    // Confirmation mode owner ke haath me: 0=har baar poochho, 1=sirf bade kaam par (default), 2=kabhi mat poochho
    var confirmMode: Int
        get() = _ctx?.let { sp(it).getInt("confirm_mode", 1) } ?: 1
        set(v) { _ctx?.let { sp(it).edit().putInt("confirm_mode", v).apply() } }
    val confirmSensitive: Boolean get() = confirmMode != 2

    var learningOn: Boolean
        get() = _ctx?.let { sp(it).getBoolean("learning_on", true) } ?: true
        set(v) { _ctx?.let { sp(it).edit().putBoolean("learning_on", v).apply() } }
    var privateMode: Boolean
        get() = _ctx?.let { sp(it).getBoolean("private_mode", false) } ?: false
        set(v) { _ctx?.let { sp(it).edit().putBoolean("private_mode", v).apply() } }

    // UI sounds (wake chime / success / tap) — default ON, halki awaaz
    var soundOn: Boolean
        get() = _ctx?.let { sp(it).getBoolean("sound_on", true) } ?: true
        set(v) { _ctx?.let { sp(it).edit().putBoolean("sound_on", v).apply() } }

    // Auto-reply (OFF by default, default-deny allowlist)
    var autoReplyOn: Boolean
        get() = _ctx?.let { sp(it).getBoolean("ar_on", false) } ?: false
        set(v) { _ctx?.let { sp(it).edit().putBoolean("ar_on", v).apply() } }
    var autoReplyAutoMode: Boolean // false = Draft/Confirm, true = Auto send
        get() = _ctx?.let { sp(it).getBoolean("ar_auto", false) } ?: false
        set(v) { _ctx?.let { sp(it).edit().putBoolean("ar_auto", v).apply() } }
    var autoReplyApps: String
        get() = _ctx?.let { sp(it).getString("ar_apps", "com.whatsapp") ?: "com.whatsapp" } ?: "com.whatsapp"
        set(v) { _ctx?.let { sp(it).edit().putString("ar_apps", v).apply() } }
    var autoReplyContacts: String // comma separated names, empty = nobody
        get() = _ctx?.let { sp(it).getString("ar_contacts", "") ?: "" } ?: ""
        set(v) { _ctx?.let { sp(it).edit().putString("ar_contacts", v).apply() } }
    var replyStyle: String
        get() = _ctx?.let { sp(it).getString("ar_style", "Hinglish, short, friendly, bhai wala tone. Example: haan bhai bol, main abhi busy hoon thodi der me reply karta hoon") ?: "" } ?: ""
        set(v) { _ctx?.let { sp(it).edit().putString("ar_style", v).apply() } }

    var userName: String
        get() = _ctx?.let { sp(it).getString("user_name", "Shubham") ?: "Shubham" } ?: "Shubham"
        set(v) { _ctx?.let { sp(it).edit().putString("user_name", v).apply() } }
    var chatSpeak: Boolean // chat ke jawab bol kar bhi sunaye
        get() = _ctx?.let { sp(it).getBoolean("chat_speak", false) } ?: false
        set(v) { _ctx?.let { sp(it).edit().putBoolean("chat_speak", v).apply() } }

    var screenOffListen: Boolean // screen band par bhi suno (battery lagegi)
        get() = _ctx?.let { sp(it).getBoolean("screen_off_listen", true) } ?: true
        set(v) { _ctx?.let { sp(it).edit().putBoolean("screen_off_listen", v).apply() } }
    var distanceMode: Int // 0=Paas, 1=Normal, 2=Door (default, user door se bulata hai)
        get() = _ctx?.let { sp(it).getInt("distance_mode", 2) } ?: 2
        set(v) { _ctx?.let { sp(it).edit().putInt("distance_mode", v).apply() } }
    var callSpeaker: Boolean // lock se call par speaker default ON
        get() = _ctx?.let { sp(it).getBoolean("call_speaker", true) } ?: true
        set(v) { _ctx?.let { sp(it).edit().putBoolean("call_speaker", v).apply() } }
    var autostartOnBoot: Boolean
        get() = _ctx?.let { sp(it).getBoolean("autostart_boot", true) } ?: true
        set(v) { _ctx?.let { sp(it).edit().putBoolean("autostart_boot", v).apply() } }
    var pendingUnlockTask: String // lock me diya kaam, unlock par chalega
        get() = _ctx?.let { sp(it).getString("pending_unlock_task", "") ?: "" } ?: ""
        set(v) { _ctx?.let { sp(it).edit().putString("pending_unlock_task", v).apply() } }

    private var _ctx: Context? = null
    fun init(ctx: Context) { _ctx = ctx.applicationContext; AppState.kill.value = killSwitch }

    // ---------- Audit log ----------
    fun audit(ctx: Context, command: String, action: String, result: String) {
        init(ctx)
        val ts = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        val line = "$ts | $command | $action | $result"
        val old = sp(ctx).getString("audit", "") ?: ""
        val lines = (listOf(line) + old.lines().filter { it.isNotBlank() }).take(200)
        sp(ctx).edit().putString("audit", lines.joinToString("\n")).apply()
        AppState.auditVersion.value++
    }
    fun auditLines(ctx: Context): List<String> =
        (sp(ctx).getString("audit", "") ?: "").lines().filter { it.isNotBlank() }
    fun clearAudit(ctx: Context) { sp(ctx).edit().remove("audit").apply(); AppState.auditVersion.value++ }

    // ---------- Pending auto-reply drafts ----------
    fun saveDraft(ctx: Context, sender: String, pkg: String, incoming: String, reply: String) {
        val old = sp(ctx).getString("drafts", "") ?: ""
        val line = listOf(sender, pkg, incoming.replace("\n", " "), reply.replace("\n", " ")).joinToString("\t")
        val lines = (listOf(line) + old.lines().filter { it.isNotBlank() }).take(20)
        sp(ctx).edit().putString("drafts", lines.joinToString("\n")).apply()
        AppState.auditVersion.value++
    }
    fun drafts(ctx: Context): List<List<String>> =
        (sp(ctx).getString("drafts", "") ?: "").lines().filter { it.isNotBlank() }.map { it.split("\t") }
    fun clearDrafts(ctx: Context) { sp(ctx).edit().remove("drafts").apply(); AppState.auditVersion.value++ }
}

/** UI live state (HUD orb, status, pending confirmation). */
object AppState {
    val status = mutableStateOf("Idle") // Idle / Listening / Thinking / Working / Paused
    val lastHeard = mutableStateOf("")
    val lastReply = mutableStateOf("")
    val kill = mutableStateOf(false)
    val auditVersion = mutableStateOf(0)
    val pendingLabel = mutableStateOf<String?>(null)
    val wakePulse = mutableStateOf(0) // wake word par badhta hai — in-app orb entrance trigger
    val heardLive = mutableStateOf("") // jo abhi sunai de raha hai (partial text)
    val voiceState = mutableStateOf("Band hai") // Sun rahi hoon / Mic band hai / Dobara jod rahi hoon
    val micLevel = mutableStateOf(0f) // 0..1 waveform ke liye
    val chatDraft = mutableStateOf("") // chat se voice command aaye to yahan
}

/** Sensitive action confirmation queue — voice "haan" ya UI button se confirm hota hai. */
object PendingConfirm {
    var label: String? = null
    var action: (() -> String)? = null
    fun set(label: String, action: () -> String) {
        this.label = label; this.action = action; AppState.pendingLabel.value = label
    }
    fun confirm(): String? {
        val a = action ?: return null
        clear(); return try { a() } catch (e: Exception) { "Error: ${e.message}" }
    }
    fun clear() { label = null; action = null; AppState.pendingLabel.value = null }
}

/** Security-fix layer ke rules: blocked screens/actions kabhi auto nahi honge. */
object Safety {
    private val blocked = listOf("otp", "pin", "password", "passcode", "cvv", "upi pin",
        "payment", "pay now", "confirm payment", "transaction pin", "mpin")
    private val sensitive = listOf("send", "bhej", "call", "delete", "hata do", "pay", "payment", "transfer")

    fun isBlockedText(text: String): Boolean {
        val t = text.lowercase()
        return blocked.any { t.contains(it) }
    }
    fun isSensitiveCommand(command: String): Boolean {
        val t = command.lowercase()
        return sensitive.any { t.contains(it) }
    }
}
