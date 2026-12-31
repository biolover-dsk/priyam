package com.priyam.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

private val Bg = Color(0xFF050B14)
private val Card = Color(0xFF0B1A2E)
private val Cyan = Color(0xFF22D3EE)
private val CyanDim = Color(0xFF0E7490)
private val TextMain = Color(0xFFE2E8F0)
private val TextDim = Color(0xFF94A3B8)
private val Green = Color(0xFF34D399)
private val Red = Color(0xFFF87171)
private val Amber = Color(0xFFFBBF24)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Speaker.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, background = Bg, surface = Card,
                onBackground = TextMain, onSurface = TextMain)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) { HudScreen() }
            }
        }
    }
}

private fun isAccessibilityOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return enabled.contains(ctx.packageName)
}
private fun isNotifAccessOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
    return enabled.contains(ctx.packageName)
}
private fun hasPerm(ctx: Context, perm: String) =
    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Card).border(1.dp, CyanDim.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = Cyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        content()
    }
}

@Composable
fun HudButton(text: String, modifier: Modifier = Modifier, color: Color = CyanDim, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)) {
        Text(text, fontSize = 13.sp)
    }
}

@Composable
fun PermRow(label: String, ok: Boolean, risk: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(if (ok) "●" else "○", color = if (ok) Green else Red, fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(risk, color = TextDim, fontSize = 11.sp)
        }
        if (!ok) HudButton("ON karo") { onFix() }
        else Text("ON", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun HudScreen() {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick // live refresh trigger

    val status = AppState.status.value
    val kill = AppState.kill.value
    var typed by remember { mutableStateOf("") }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            Prefs.killSwitch = false
            ContextCompat.startForegroundService(ctx, Intent(ctx, PriyamVoiceService::class.java))
            Speaker.speak(ctx, "Ji sir, main sun raha hoon. Priyam bolkar bulao.")
        }
    }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) {}

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---------- HUD ----------
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("PRIYAM ULTRA", color = Cyan, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text("100% On-Device Jarvis • No Cloud • No API Key • No Credits",
                color = TextDim, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            val orbColor = when {
                kill -> Red
                status == "Listening" -> Cyan
                status == "Thinking" -> Amber
                status == "Working" -> Green
                else -> CyanDim
            }
            Box(
                modifier = Modifier.size(130.dp).clip(CircleShape)
                    .background(orbColor.copy(alpha = 0.15f))
                    .border(3.dp, orbColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (kill) "PAUSED" else status.uppercase(), color = orbColor,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("\"Priyam\" bolo", color = TextDim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (AppState.lastHeard.value.isNotBlank())
                Text("Suna: ${AppState.lastHeard.value}", color = TextDim, fontSize = 12.sp)
            if (AppState.lastReply.value.isNotBlank())
                Text("Priyam: ${AppState.lastReply.value}", color = TextMain, fontSize = 13.sp)
        }

        // Pending confirmation
        AppState.pendingLabel.value?.let { label ->
            SectionCard("⚠ Confirmation chahiye (Security)") {
                Text(label, color = Amber, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudButton("Haan, kar do", Modifier.weight(1f), Green) {
                        val r = PendingConfirm.confirm() ?: ""
                        Speaker.speak(ctx, r)
                        Prefs.audit(ctx, "UI confirm", label, r)
                    }
                    HudButton("Nahi, cancel", Modifier.weight(1f), Red) {
                        PendingConfirm.clear()
                        Speaker.speak(ctx, "Cancel kar diya sir.")
                        Prefs.audit(ctx, "UI cancel", label, "cancelled")
                    }
                }
            }
        }

        // Start / Stop / Kill
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            HudButton(if (PriyamVoiceService.running) "Voice ON hai" else "▶ Start Priyam",
                Modifier.weight(1f), CyanDim) {
                if (hasPerm(ctx, Manifest.permission.RECORD_AUDIO)) {
                    Prefs.killSwitch = false
                    ContextCompat.startForegroundService(ctx, Intent(ctx, PriyamVoiceService::class.java))
                    Speaker.speak(ctx, "Ji sir, main sun raha hoon.")
                } else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            HudButton("■ Stop Voice", Modifier.weight(1f), Color(0xFF334155)) {
                ctx.stopService(Intent(ctx, PriyamVoiceService::class.java))
                AppState.status.value = "Idle"
            }
        }
        HudButton(if (kill) "KILL SWITCH ON hai — Resume karo" else "⛔ KILL SWITCH (sab turant roko)",
            Modifier.fillMaxWidth(), if (kill) Green else Red) {
            Prefs.killSwitch = !kill
            if (!kill) { Speaker.stop(); PendingConfirm.clear(); LocalLLM.unload(ctx); AppState.status.value = "Paused" }
            else AppState.status.value = "Listening"
            Prefs.audit(ctx, "UI", "Kill switch", if (!kill) "ON" else "OFF")
        }

        // Typed command fallback
        SectionCard("Command likh kar do (voice ka backup)") {
            OutlinedTextField(value = typed, onValueChange = { typed = it },
                label = { Text("e.g. WhatsApp kholo / torch on karo") },
                modifier = Modifier.fillMaxWidth(), singleLine = false)
            HudButton("Execute karo", Modifier.fillMaxWidth()) {
                if (typed.isNotBlank()) { CommandEngine.handle(ctx, typed); typed = "" }
            }
            Text("Try karo: \"YouTube par arijit singh search karo\" • \"screenshot lo\" • " +
                "\"screen padho\" • \"battery kitni hai\" • \"WhatsApp kholo aur phir scroll karo\"",
                color = TextDim, fontSize = 11.sp)
        }

        // ---------- Permissions ----------
        SectionCard("Permissions (sab official, tumhare haath me)") {
            PermRow("Accessibility (Hands)", isAccessibilityOn(ctx),
                "Risk: screen padh/click/type kar sakta hai. Fix: confirmation + audit + kill switch.") {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PermRow("Notification Access", isNotifAccessOn(ctx),
                "Risk: WhatsApp messages padh sakta hai. Fix: auto-reply OFF + allowlist default-deny.") {
                ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PermRow("Microphone", hasPerm(ctx, Manifest.permission.RECORD_AUDIO),
                "Wake word + command sunne ke liye. Offline recognition prefer hota hai.") {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            PermRow("Contacts (call by name)", hasPerm(ctx, Manifest.permission.READ_CONTACTS),
                "Sirf number dhundhne ke liye, data phone se bahar nahi jaata.") {
                contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
            PermRow("Overlay (optional)", Settings.canDrawOverlays(ctx),
                "Background se app kholne me madad. Bina iske bhi kaam chalega.") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Text("HyperOS setup (warna background me band ho jaayega): Settings → Apps → Priyam Ultra → " +
                "Autostart ON • Battery saver → No restrictions • \"Display pop-up windows while " +
                "running in background\" ON. Offline Hindi voice ke liye: Settings → Google → " +
                "Voice → Offline speech recognition → Hindi download karo.",
                color = Amber, fontSize = 11.sp)
            Text("Koi bhi permission kabhi bhi wapas le sakte ho — upar wale buttons se wahi settings khulti hain.",
                color = TextDim, fontSize = 11.sp)
        }

        ModelManagerSection()
        CloudSection()
        AutoReplySection()
        ImageStudioSection()
        ImageGenSection()
        VideoStudioSection()

        AgentSection()
        MemorySection()
        CodeStudioSection()

        // ---------- Security Demo ----------
        SectionCard("Security Demo — Pehle Risk, Phir Fix (College)") {
            Text("RISK: Accessibility permission milte hi ek app har app ki screen padh sakta hai, " +
                "button click kar sakta hai, type kar sakta hai. Galat haathon me ye OTP chori, " +
                "fake message, payment fraud tak kar sakta hai. Isi liye sir ne bola: pehle todo, phir jodo.",
                color = TextMain, fontSize = 13.sp)
            Text("FIX (Priyam Ultra me laga hai):\n" +
                "1) Sensitive kaam (message/call) se pehle confirmation — \"Haan\" bole bina nahi hoga\n" +
                "2) OTP / PIN / password / payment screens hamesha BLOCKED — kabhi auto nahi\n" +
                "3) Kill switch — ek tap me voice + auto-reply + executor sab ruk jaata hai\n" +
                "4) Audit log — har command, action, result time ke saath record\n" +
                "5) Auto-reply allowlist default-deny — jiska naam list me nahi, use reply kabhi nahi\n" +
                "6) Least privilege — har permission alag, kabhi bhi revoke kar sakte ho\n" +
                "7) 100% on-device — data phone se bahar nahi, koi cloud nahi",
                color = TextMain, fontSize = 13.sp)
            var confirmMode by remember { mutableStateOf(Prefs.confirmMode) }
            Text("Confirmation setting (owner ke haath me):", color = TextMain, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold)
            listOf(0 to "Har baar poochho", 1 to "Sirf bade kaam par poochho (default)",
                   2 to "Kabhi mat poochho").forEach { (mode, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = confirmMode == mode, onClick = {
                        confirmMode = mode; Prefs.confirmMode = mode
                        Prefs.audit(ctx, "UI", "Confirm mode", label)
                    })
                    Text(label, color = TextMain, fontSize = 13.sp)
                }
            }
            if (confirmMode == 2) Text(
                "Warning: ab message/call bina poochhe hoga. OTP/PIN/payment phir bhi hamesha rukega — " +
                "wo phone security hai. Kill switch aur audit log phir bhi chalega.",
                color = Red, fontSize = 12.sp)
        }

        // ---------- Audit log + storage ----------
        SectionCard("Audit Log (har kaam ka record)") {
            @Suppress("UNUSED_EXPRESSION") AppState.auditVersion.value
            val lines = Prefs.auditLines(ctx).take(25)
            if (lines.isEmpty()) Text("Abhi koi record nahi hai.", color = TextDim, fontSize = 12.sp)
            lines.forEach { Text(it, color = TextDim, fontSize = 11.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HudButton("Log clear karo", Modifier.weight(1f), Color(0xFF334155)) { Prefs.clearAudit(ctx) }
                HudButton("Drafts clear", Modifier.weight(1f), Color(0xFF334155)) { Prefs.clearDrafts(ctx) }
            }
            Text("App storage: ${ModelManager.fmt(ModelManager.appStorageBytes(ctx))} • " +
                "Phone free: ${ModelManager.fmt(ModelManager.freeSpaceBytes(ctx))}",
                color = TextDim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun ModelManagerSection() {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") refresh
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ModelDownloader.importFromUri(ctx, uri) { _, m -> msg = m; refresh++ }
    }
    SectionCard("On-Device Model Manager (Phone Storage Brain)") {
        Text("Brain phone ke storage me rahega. Internet sirf ek baar model download ke liye. " +
            "Uske baad sab offline, koi cloud/API key/credit nahi.", color = TextDim, fontSize = 12.sp)
        val active = ModelManager.activeModelFile(ctx)
        Text(
            if (active != null) "Model ready: ${active.name} (${ModelManager.fmt(active.length())})"
            else "Abhi koi model nahi hai — neeche se download ya import karo.",
            color = if (active != null) Green else Amber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("Inference engine (llama.cpp) app ke andar hai — model download hote hi chat, " +
            "planning aur style reply phone par hi chalega. Phone tasks fast local engine se instant rahenge.",
            color = TextDim, fontSize = 11.sp)
        if (ModelDownloader.downloading) {
            LinearProgressIndicator(
                progress = { (ModelDownloader.progressPercent.coerceAtLeast(0)) / 100f },
                modifier = Modifier.fillMaxWidth(), color = Cyan)
            Text(ModelDownloader.statusText, color = TextMain, fontSize = 12.sp)
            HudButton("Download cancel karo", Modifier.fillMaxWidth(), Red) { ModelDownloader.cancel() }
        }
        ModelCatalog.options.forEach { option ->
            Column {
                Text(option.title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(option.note, color = TextDim, fontSize = 11.sp)
                HudButton("Download karo (${ModelManager.fmt(option.approxBytes)})",
                    Modifier.fillMaxWidth()) {
                    val free = ModelManager.freeSpaceBytes(ctx)
                    if (free in 0 until 4_000_000_000L) {
                        msg = "Warning sir: phone me sirf ${ModelManager.fmt(free)} free hai. " +
                            "Model + temp ke liye kam se kam 4 GB free rakho, pehle kuch delete karo."
                    } else {
                        ModelDownloader.download(ctx, option) { _, m -> msg = m; refresh++ }
                    }
                }
            }
        }
        HudButton("Phone storage se .gguf model import karo", Modifier.fillMaxWidth(), Color(0xFF334155)) {
            importLauncher.launch(arrayOf("*/*"))
        }
        ModelManager.installedModels(ctx).forEach { file ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${file.name} (${ModelManager.fmt(file.length())})",
                    color = TextMain, fontSize = 12.sp, modifier = Modifier.weight(1f))
                HudButton("Use") { ModelManager.setActive(ctx, file.name); refresh++ }
                Spacer(Modifier.width(6.dp))
                HudButton("Delete", color = Red) { ModelManager.deleteModel(ctx, file); refresh++ }
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
        Text("ULTRA PACK (total ~10 GB tak phone storage, modular)", color = Cyan,
            fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("Ek bada 10 GB model nahi hoga — phone me 8 GB RAM hai, wo fit hi nahi hoga. " +
            "Isliye alag-alag modules hain, aur ek time par sirf EK heavy model RAM me chalega. " +
            "Sizes estimates hain jab tak file verify na ho.", color = Amber, fontSize = 12.sp)
        val modules = listOf(
            Triple("Smart Brain 3B", "Chat, planning, smart reply — ~2.1 GB", "Part 1: download ready (upar)"),
            Triple("Fast Brain 1.5B", "Quick/background reply, fallback — ~1.1 GB", "Part 1: download ready (upar)"),
            Triple("Offline Hindi/English Speech", "Bina internet voice samajhna — ~0.5-1 GB (estimate)", "Part 2"),
            Triple("Wake-word + Voice Assets", "Priyam/Shree sunna, local awaaz — chhota", "Part 1/2"),
            Triple("Image Modules", "Background remove, enhance/upscale, baad me diffusion — ~2-4 GB (estimate)", "Part 2/3"),
            Triple("Video/Caption Modules", "Auto captions, smart cuts — ~0.5-1 GB (estimate)", "Part 2/3"),
            Triple("Local Memory + Documents", "Tumhari baatein/files ka index, phone me hi — use ke saath badhega", "Part 2"),
            Triple("Experimental 7B Brain", "~4.5 GB storage. Bahut slow, garam, dusri apps band karni padengi, background me kill ho sakta hai. Default nahi hai.", "Future optional")
        )
        modules.forEach { (name, purpose, status) ->
            Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(Bg).padding(10.dp)) {
                Row {
                    Text(name, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f))
                    Text(status, color = if (status.startsWith("Part 1")) Green else TextDim, fontSize = 11.sp)
                }
                Text(purpose, color = TextDim, fontSize = 11.sp)
            }
        }
        Text("App total storage: ${ModelManager.fmt(ModelManager.appStorageBytes(ctx))} • " +
            "Phone free: ${ModelManager.fmt(ModelManager.freeSpaceBytes(ctx))} • " +
            "Ek time par sirf ek heavy model RAM me chalega (kill switch/idle par unload).",
            color = TextDim, fontSize = 12.sp)
        Text("Note: Smart 3B default hai (tumhari choice). Context 2048-4096 rakha jaayega taaki RAM/heat control me rahe; kill switch/idle par model unload hoga. Lambe use par phone garam/throttle ho sakta hai — tab 1.5B fallback use karo. Background auto-reply model ko permanently loaded nahi rakhega.",
            color = TextDim, fontSize = 11.sp)
    }
}

@Composable
fun AutoReplySection() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Prefs.autoReplyOn) }
    var autoMode by remember { mutableStateOf(Prefs.autoReplyAutoMode) }
    var apps by remember { mutableStateOf(Prefs.autoReplyApps) }
    var contacts by remember { mutableStateOf(Prefs.autoReplyContacts) }
    var style by remember { mutableStateOf(Prefs.replyStyle) }
    var msg by remember { mutableStateOf("") }
    @Suppress("UNUSED_EXPRESSION") AppState.auditVersion.value

    SectionCard("WhatsApp / App Auto-Reply (Background)") {
        Text("Official notification reply se kaam karta hai. Default OFF + allowlist khaali = " +
            "kisi ko reply nahi jaayega jab tak tum naam na daalo.", color = Amber, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = on, onCheckedChange = { on = it; Prefs.autoReplyOn = it
                Prefs.audit(ctx, "UI", "Auto-reply", if (it) "ON" else "OFF") })
            Spacer(Modifier.width(8.dp))
            Text("Auto-reply ON karo", color = TextMain, fontSize = 14.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = autoMode, onCheckedChange = { autoMode = it; Prefs.autoReplyAutoMode = it })
            Spacer(Modifier.width(8.dp))
            Text(if (autoMode) "Mode: AUTO (seedha bhejega)" else "Mode: DRAFT (pehle tum confirm karoge)",
                color = TextMain, fontSize = 13.sp)
        }
        OutlinedTextField(value = apps, onValueChange = { apps = it },
            label = { Text("Allowed apps (package, comma se)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = contacts, onValueChange = { contacts = it },
            label = { Text("Allowed contacts ke naam (comma se) — khaali = koi nahi") },
            modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = style, onValueChange = { style = it },
            label = { Text("Tumhara reply style") }, modifier = Modifier.fillMaxWidth())
        HudButton("Settings save karo", Modifier.fillMaxWidth()) {
            Prefs.autoReplyApps = apps; Prefs.autoReplyContacts = contacts; Prefs.replyStyle = style
            msg = "Save ho gaya sir."
            Prefs.audit(ctx, "UI", "Auto-reply settings", "apps=$apps contacts=$contacts")
        }
        if (msg.isNotBlank()) Text(msg, color = Green, fontSize = 12.sp)
        Text("Rate-limit: ek bande ko 1 minute me max 1 reply, ghante me max 20. Group summary/own messages ignore hote hain.",
            color = TextDim, fontSize = 11.sp)
        val drafts = Prefs.drafts(ctx)
        if (drafts.isNotEmpty()) {
            Text("Pending drafts:", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            drafts.take(5).forEach { d ->
                if (d.size >= 4) {
                    Column {
                        Text("${d[0]}: \"${d[2]}\"", color = TextDim, fontSize = 12.sp)
                        Text("Reply draft: \"${d[3]}\"", color = TextMain, fontSize = 13.sp)
                        HudButton("Ye reply bhejo") {
                            val ok = PriyamNotificationListener.instance
                                ?.sendDraftReply(d[1], d[0], d[3]) ?: false
                            msg = if (ok) "Reply bhej diya: ${d[0]}" else "Notification nahi mili, reply nahi gaya."
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImageStudioSection() {
    val ctx = LocalContext.current
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var brightness by remember { mutableStateOf(0f) }
    var contrast by remember { mutableStateOf(1f) }
    var saturation by remember { mutableStateOf(1f) }
    var rotate by remember { mutableStateOf(0f) }
    var square by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            original = MediaStudio.loadBitmap(ctx, uri)
            msg = if (original != null) "Photo load ho gayi. Filter lagao, face bilkul change nahi hoga."
                  else "Photo load nahi hui."
        }
    }
    SectionCard("Image Studio (Local Edit — Face Safe)") {
        Text("Filter-based editing hai, isliye face/identity bilkul change nahi hoti. " +
            "AI image generation on-device baad ke part me aayega (heavy hai).",
            color = TextDim, fontSize = 12.sp)
        HudButton("Photo chuno", Modifier.fillMaxWidth()) { pick.launch("image/*") }
        original?.let { bmp ->
            val edited = remember(bmp, brightness, contrast, saturation, rotate, square) {
                MediaStudio.applyFilters(bmp, brightness, contrast, saturation, rotate, square)
            }
            Image(bitmap = edited.asImageBitmap(), contentDescription = "Edited photo",
                modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)))
            Text("Brightness", color = TextDim, fontSize = 12.sp)
            Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -0.5f..0.5f)
            Text("Contrast", color = TextDim, fontSize = 12.sp)
            Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..1.8f)
            Text("Saturation (rang)", color = TextDim, fontSize = 12.sp)
            Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("Rotate 90°", Modifier.weight(1f)) { rotate = (rotate + 90f) % 360f }
                HudButton(if (square) "Square: ON" else "Square crop", Modifier.weight(1f)) { square = !square }
                HudButton("Reset", Modifier.weight(1f), Color(0xFF334155)) {
                    brightness = 0f; contrast = 1f; saturation = 1f; rotate = 0f; square = false
                }
            }
            HudButton("Gallery me save karo (Pictures/Priyam)", Modifier.fillMaxWidth(), Green) {
                val name = MediaStudio.saveImage(ctx, edited)
                msg = if (name != null) "Save ho gaya: $name" else "Save fail ho gaya."
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
    }
}

@Composable
fun VideoStudioSection() {
    val ctx = LocalContext.current
    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<MediaStudio.VideoInfo?>(null) }
    var startSec by remember { mutableStateOf("0") }
    var endSec by remember { mutableStateOf("10") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            videoUri = uri
            info = MediaStudio.videoInfo(ctx, uri)
            endSec = (info?.durationSec ?: 10).toString()
            msg = if (info != null) "Video load ho gaya." else "Video info nahi mili."
        }
    }
    SectionCard("Video Studio (Local Edit)") {
        HudButton("Video chuno", Modifier.fillMaxWidth()) { pick.launch("video/*") }
        info?.let { inf ->
            Text("Duration: ${inf.durationSec} sec • Size: ${inf.width}x${inf.height}",
                color = TextMain, fontSize = 13.sp)
            inf.frame?.let { frame ->
                Image(bitmap = frame.asImageBitmap(), contentDescription = "Video frame",
                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)))
                HudButton("Ye frame photo save karo", Modifier.fillMaxWidth()) {
                    val name = MediaStudio.saveImage(ctx, frame)
                    msg = if (name != null) "Frame save: $name" else "Frame save fail."
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = startSec, onValueChange = { startSec = it },
                    label = { Text("Start sec") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = endSec, onValueChange = { endSec = it },
                    label = { Text("End sec") }, modifier = Modifier.weight(1f))
            }
            HudButton(if (busy) "Trim ho raha hai..." else "Trim karke save karo (Movies/Priyam)",
                Modifier.fillMaxWidth(), Green) {
                val uri = videoUri
                if (uri != null && !busy) {
                    busy = true
                    Thread {
                        val name = MediaStudio.trimVideo(ctx, uri,
                            startSec.toLongOrNull() ?: 0, endSec.toLongOrNull() ?: inf.durationSec)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            busy = false
                            msg = if (name != null) "Trim save ho gaya: $name"
                                  else "Trim fail — dusra video try karo (format issue ho sakta hai)."
                        }
                    }.start()
                }
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
        Text("Advanced video edit (effects, captions, AI cuts) Part 2/3 me aayega.",
            color = TextDim, fontSize = 11.sp)
    }
}


@Composable
fun MemorySection() {
    val ctx = LocalContext.current
    var learning by remember { mutableStateOf(Prefs.learningOn) }
    var privateMode by remember { mutableStateOf(Prefs.privateMode) }
    var newFact by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    @Suppress("UNUSED_EXPRESSION") AppState.auditVersion.value
    SectionCard("Learning / Memory (Phone Storage)") {
        Text("Priyam baaton se seekhta hai: \"yaad rakho...\" bolo to save, \"bhool jao...\" to delete. " +
            "Model ke weights phone par retrain nahi hote (heavy hai) — learning instant memory + " +
            "retrieval se hoti hai, isliye turant yaad aata hai aur kabhi bhi delete kar sakte ho.",
            color = TextDim, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = learning, onCheckedChange = { learning = it; Prefs.learningOn = it })
            Spacer(Modifier.width(8.dp)); Text("Learning ON", color = TextMain, fontSize = 13.sp)
            Spacer(Modifier.width(16.dp))
            Switch(checked = privateMode, onCheckedChange = { privateMode = it; Prefs.privateMode = it })
            Spacer(Modifier.width(8.dp)); Text("Private mode", color = TextMain, fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = newFact, onValueChange = { newFact = it },
                label = { Text("Yaad rakhne wali baat") }, modifier = Modifier.weight(1f))
            HudButton("Yaad rakho") {
                if (newFact.isNotBlank()) {
                    MemoryStore.add(ctx, "fact", newFact); newFact = ""; msg = "Yaad rakh liya sir."
                }
            }
        }
        val items = MemoryStore.all(ctx)
        if (items.isEmpty()) Text("Abhi koi memory nahi hai.", color = TextDim, fontSize = 12.sp)
        items.take(15).forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("[${item.type}] ${item.text}", color = TextMain, fontSize = 12.sp,
                    modifier = Modifier.weight(1f))
                HudButton("Delete", color = Red) { MemoryStore.delete(ctx, item.id) }
            }
        }
        val routines = MemoryStore.routines(ctx)
        if (routines.isNotEmpty()) {
            Text("Routines:", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            routines.forEach { (name, steps) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$name: $steps", color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    HudButton("Chalao") { CommandEngine.handle(ctx, steps) }
                    Spacer(Modifier.width(6.dp))
                    HudButton("Delete", color = Red) { MemoryStore.deleteRoutine(ctx, name) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Export JSONL", Modifier.weight(1f)) {
                val name = MemoryStore.exportJsonl(ctx)
                msg = if (name != null) "Export ho gaya: Downloads/Priyam/$name" else "Export fail."
            }
            HudButton("Sab memory delete", Modifier.weight(1f), Red) {
                MemoryStore.clearAll(ctx); msg = "Saari memory delete ho gayi sir."
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
    }
}

@Composable
fun CodeStudioSection() {
    val ctx = LocalContext.current
    var language by remember { mutableStateOf("Python") }
    var task by remember { mutableStateOf("") }
    var code by remember { mutableStateOf(Prefs.sp(ctx).getString("last_code", "") ?: "") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    SectionCard("Code Studio (On-Device Coding)") {
        Text("Model downloaded ho to code phone par hi banega. Bina model ke templates milenge — " +
            "fake code nahi dunga. Java/Kotlin/Python compile phone par nahi hota; code save/share " +
            "karke PC/Android Studio me chalao. HTML preview yahi chalega.",
            color = TextDim, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Python", "Kotlin", "Java", "HTML", "JavaScript").forEach { lang ->
                HudButton(lang, color = if (language == lang) CyanDim else Color(0xFF334155)) {
                    language = lang
                }
            }
        }
        OutlinedTextField(value = task, onValueChange = { task = it },
            label = { Text("Kya code chahiye? e.g. calculator program") },
            modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(if (busy) "Ban raha hai..." else "Code banao", Modifier.weight(1f)) {
                if (!busy) {
                    if (BrainRouter.anyBrainReady(ctx)) {
                        busy = true
                        BrainRouter.code(ctx, language, task.ifBlank { "hello world program" }) { out ->
                            busy = false
                            if (out != null) { code = out; msg = "Code ban gaya sir." }
                            else msg = "Code nahi ban paya, phir try karo."
                        }
                    } else {
                        code = CodeStudio.templates[language] ?: ""
                        msg = "Model nahi hai sir, isliye $language template diya hai. Smart model download karo to koi bhi code bana dunga."
                    }
                }
            }
            HudButton("Template", Modifier.weight(1f), Color(0xFF334155)) {
                code = CodeStudio.templates[language] ?: ""
            }
        }
        OutlinedTextField(value = code, onValueChange = { code = it },
            label = { Text("Code") }, modifier = Modifier.fillMaxWidth().height(200.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Save karo", Modifier.weight(1f), Green) {
                val saved = CodeStudio.saveCode(ctx, language, code)
                msg = if (saved != null) "Save ho gaya: $saved" else "Save fail."
            }
            HudButton("Share karo", Modifier.weight(1f)) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, code)
                }
                ctx.startActivity(Intent.createChooser(intent, "Code share karo")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            HudButton("Samjhao", Modifier.weight(1f)) {
                if (LocalLLM.isReady(ctx) && code.isNotBlank()) {
                    busy = true
                    LocalLLM.explainCode(ctx, code) { out ->
                        busy = false; msg = out ?: "Samjha nahi paya sir."
                    }
                } else msg = "Samjhane ke liye model chahiye sir."
            }
        }
        if (language == "HTML" && code.isNotBlank()) {
            HudButton(if (showPreview) "Preview band karo" else "HTML Preview chalao",
                Modifier.fillMaxWidth()) { showPreview = !showPreview }
            if (showPreview) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { c ->
                        android.webkit.WebView(c).apply {
                            settings.javaScriptEnabled = true
                            loadDataWithBaseURL(null, code, "text/html", "utf-8", null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(260.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Color.White))
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
    }
}


object ImagePromptGuard {
    private val blocked = listOf(
        "child nude", "minor nude", "baccha nude", "bachi nude", "underage",
        "nude edit", "kapde hata", "clothes remove", "undress", "deepfake",
        "fake photo of", "impersonate"
    )
    fun blockedReason(prompt: String): String? {
        val p = prompt.lowercase()
        return if (blocked.any { p.contains(it) })
            "Sir, ye wala kaam main nahi kar sakta. Kuch aur bolo, wo bana dunga."
        else null
    }
}

@Composable
fun ImageGenSection() {
    val ctx = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var negative by remember { mutableStateOf("blurry, low quality, distorted") }
    var style by remember { mutableStateOf("Realistic Photo") }
    var size by remember { mutableStateOf("Square 512") }
    var quality by remember { mutableStateOf("Balanced") }
    var seed by remember { mutableStateOf("") }
    var facePreserve by remember { mutableStateOf(true) }
    var strength by remember { mutableStateOf(0.45f) }
    var msg by remember { mutableStateOf("") }
    var enhanced by remember { mutableStateOf("") }
    SectionCard("AI Image Generation (Ultra Pack Module)") {
        Text("Realistic photo, portrait, anime, poster, product, nature, architecture, " +
            "logo, wallpaper — sab styles. Generation phone ke andar diffusion module se hogi " +
            "(~2-4 GB module, Ultra Pack). Koi cloud nahi.", color = TextDim, fontSize = 12.sp)
        Text("Sach ye hai sir: diffusion module abhi download list me ready nahi hai — " +
            "uska runtime/model verify karke jodna baaki hai, isliye main fake image nahi dunga. " +
            "Tab tak prompt taiyaar karo, photo edit upar wale Image Studio se karo.",
            color = Amber, fontSize = 12.sp)
        Text("Phone par realistic image slow banegi (quality par minutes lag sakte hain), " +
            "phone garam hoga, charger lagakar use karna. Ek time par ek hi heavy model " +
            "chalega — image banate time brain model unload ho jaayega. Default 512px rakha hai.",
            color = TextDim, fontSize = 11.sp)
        val styles = listOf("Realistic Photo", "Portrait", "Anime", "Poster", "Product",
            "Nature", "Architecture", "Logo/Icon", "Wallpaper")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            styles.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { st ->
                        HudButton(st, Modifier.weight(1f),
                            if (style == st) CyanDim else Color(0xFF334155)) { style = st }
                    }
                }
            }
        }
        OutlinedTextField(value = prompt, onValueChange = { prompt = it },
            label = { Text("Image prompt (Hinglish bhi chalega)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = negative, onValueChange = { negative = it },
            label = { Text("Negative prompt (kya nahi chahiye)") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Square 512", "Portrait", "Landscape").forEach { sz ->
                HudButton(sz, Modifier.weight(1f),
                    if (size == sz) CyanDim else Color(0xFF334155)) { size = sz }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Fast", "Balanced", "Quality").forEach { q ->
                HudButton(q, Modifier.weight(1f),
                    if (quality == q) CyanDim else Color(0xFF334155)) { quality = q }
            }
        }
        OutlinedTextField(value = seed, onValueChange = { seed = it },
            label = { Text("Seed (khaali = random)") }, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = facePreserve, onCheckedChange = { facePreserve = it })
            Spacer(Modifier.width(8.dp))
            Text("Face Preserve (apni photo edit me chehra nahi badlega)", color = TextMain, fontSize = 13.sp)
        }
        Text("Edit strength: ${"%.2f".format(strength)}", color = TextDim, fontSize = 12.sp)
        Slider(value = strength, onValueChange = { strength = it }, valueRange = 0.1f..0.9f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Prompt behtar banao", Modifier.weight(1f)) {
                val guard = ImagePromptGuard.blockedReason(prompt)
                if (guard != null) { msg = guard }
                else if (LocalLLM.isReady(ctx) && prompt.isNotBlank()) {
                    msg = "Prompt bana raha hoon sir..."
                    LocalLLM.chat(ctx, "Is image prompt ko English me detail ke saath behtar banao, " +
                        "style $style. Sirf prompt likho: $prompt") { out ->
                        enhanced = out ?: ""
                        msg = if (out != null) "Behtar prompt ready hai." else "Prompt nahi ban paya."
                    }
                } else {
                    enhanced = "$prompt, $style style, highly detailed, sharp focus, " +
                        "professional lighting, 8k quality"
                    msg = "Template se prompt taiyaar hai sir. Model download ho to aur behtar banega."
                }
            }
            HudButton("Image banao", Modifier.weight(1f), Green) {
                val guard = ImagePromptGuard.blockedReason(prompt)
                msg = guard ?: ("Sir, diffusion module abhi installed nahi hai, isliye image " +
                    "abhi nahi banegi. Prompt save kar diya hai — module aate hi yehi prompt " +
                    "chalega: style=$style, size=$size, quality=$quality" +
                    (if (seed.isNotBlank()) ", seed=$seed" else "") + ".")
                if (guard == null) {
                    val history = Prefs.sp(ctx).getString("image_prompts", "") ?: ""
                    Prefs.sp(ctx).edit().putString("image_prompts",
                        (prompt + " | " + style + "\n" + history).take(4000)).apply()
                    Prefs.audit(ctx, "Image Gen", "Prompt save ($style)", prompt.take(80))
                }
            }
        }
        if (enhanced.isNotBlank()) {
            Text("Enhanced prompt:", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(enhanced, color = TextMain, fontSize = 12.sp)
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
    }
}


@Composable
fun AgentSection() {
    val ctx = LocalContext.current
    SectionCard("Agent Mode — Plan, Execute, Verify, Retry") {
        Text("Lambe kaam Priyam plan bana kar step-by-step karegi, har step verify karegi, " +
            "fail ho to dusre tareeke se retry karegi. Example bolo: \"WhatsApp kholo aur phir " +
            "scroll karo aur phir alarm lagao 7 baje ka\".",
            color = TextDim, fontSize = 12.sp)
        Text("Status: ${AgentEngine.status.value}", color = Cyan, fontSize = 14.sp,
            fontWeight = FontWeight.Bold)
        if (AgentEngine.progress.value.isNotBlank())
            Text(AgentEngine.progress.value, color = TextMain, fontSize = 13.sp)
        AgentEngine.queueText.value.forEach { Text(it, color = TextDim, fontSize = 12.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Pause", Modifier.weight(1f)) { AgentEngine.pause() }
            HudButton("Resume", Modifier.weight(1f), Green) { AgentEngine.resume() }
            HudButton("Cancel", Modifier.weight(1f), Red) { AgentEngine.cancel() }
        }
        Text("Sach ye hai: Priyam phone-only hai (~2 GB on-device model, koi cloud nahi), " +
            "isliye bahut lambe coding/research kaam bade cloud AI se slow/kamzor honge. " +
            "Phone tasks, memory, coding help aur app control uski asli taakat hai.",
            color = TextDim, fontSize = 11.sp)
    }
}


@Composable
fun CloudSection() {
    val ctx = LocalContext.current
    var enabled by remember { mutableStateOf(CloudBrain.enabled) }
    var mode by remember { mutableStateOf(CloudBrain.mode) }
    var provider by remember { mutableStateOf(CloudBrain.provider) }
    var model by remember { mutableStateOf(CloudBrain.model) }
    var baseUrl by remember { mutableStateOf(CloudBrain.baseUrl) }
    var key by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var hasKey by remember { mutableStateOf(CloudBrain.hasKey()) }
    var msg by remember { mutableStateOf("") }
    SectionCard("Cloud API (Optional) — Hybrid Brain") {
        Text("Default OFF hai, sab phone me chalta hai. Cloud ON karne par tumhari baat us " +
            "company ke server par jayegi aur API ka kharcha/limit usi account se katega. " +
            "OFF rakhne par sab phone me hi rahega.", color = Amber, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = enabled, onCheckedChange = {
                enabled = it; CloudBrain.enabled = it
                Prefs.audit(ctx, "UI", "Cloud API", if (it) "ON" else "OFF")
            })
            Spacer(Modifier.width(8.dp))
            Text("Cloud API ON karo", color = TextMain, fontSize = 14.sp)
        }
        Text("Brain mode:", color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        listOf(0 to "Phone wala (Offline) — default", 1 to "Cloud wala (API)",
               2 to "Auto: pehle phone tasks, bada kaam cloud par").forEach { (m, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = mode == m, onClick = { mode = m; CloudBrain.mode = m })
                Text(label, color = TextMain, fontSize = 13.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Gemini", "OpenAI", "Custom").forEach { prov ->
                HudButton(prov, Modifier.weight(1f),
                    if (provider == prov) CyanDim else Color(0xFF334155)) {
                    provider = prov; CloudBrain.provider = prov
                    model = CloudBrain.defaultModel(prov); CloudBrain.model = model
                }
            }
        }
        if (provider == "Custom") {
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it },
                label = { Text("Base URL (OpenAI-compatible)") }, modifier = Modifier.fillMaxWidth())
        }
        OutlinedTextField(value = model, onValueChange = { model = it },
            label = { Text("Model name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = key, onValueChange = { key = it },
            label = { Text(if (hasKey) "API Key (save hai, badalne ke liye nayi daalo)" else "API Key") },
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showKey)
                androidx.compose.ui.text.input.VisualTransformation.None
                else androidx.compose.ui.text.input.PasswordVisualTransformation())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(if (showKey) "Key chhupao" else "Key dikhao", Modifier.weight(1f),
                Color(0xFF334155)) { showKey = !showKey }
            HudButton("Key delete", Modifier.weight(1f), Red) {
                CloudBrain.deleteKey(ctx); hasKey = false; key = ""; msg = "Key delete ho gayi sir."
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Save karo", Modifier.weight(1f), Green) {
                CloudBrain.provider = provider; CloudBrain.model = model
                CloudBrain.baseUrl = baseUrl
                if (key.isNotBlank()) { CloudBrain.saveKey(ctx, key); hasKey = true; key = "" }
                msg = "Save ho gaya sir. Key phone me encrypt karke rakhi hai."
            }
            HudButton("Test Connection", Modifier.weight(1f)) {
                CloudBrain.provider = provider; CloudBrain.model = model; CloudBrain.baseUrl = baseUrl
                if (key.isNotBlank()) { CloudBrain.saveKey(ctx, key); hasKey = true; key = "" }
                msg = "Test ho raha hai..."
                CloudBrain.testConnection { ok, m -> msg = m }
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
        Text("Key kabhi audit log/export me nahi jaati. Cloud fail ho to Priyam phone wale " +
            "brain par wapas aa jayegi, fake jawab nahi degi.", color = TextDim, fontSize = 11.sp)
    }
}
