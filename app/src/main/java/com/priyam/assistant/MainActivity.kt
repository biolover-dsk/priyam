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
import androidx.compose.animation.core.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Bg = PriyamColors.Bg
private val Card = PriyamColors.Card
private val Cyan = PriyamColors.Cyan
private val CyanDim = Color(0xFF7C3AED)
private val TextMain = PriyamColors.TextMain
private val TextDim = PriyamColors.TextDim
private val Green = PriyamColors.Green
private val Red = PriyamColors.Red
private val Amber = PriyamColors.Amber

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Speaker.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, background = Bg, surface = Card,
                onBackground = TextMain, onSurface = TextMain)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
                    var splash by remember { mutableStateOf(true) }
                    LaunchedEffect(Unit) { delay(1750); splash = false }
                    if (splash) SplashScreen() else AppShell()
                }
            }
        }
    }
}

fun isAccessibilityOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return enabled.contains(ctx.packageName)
}
fun isNotifAccessOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
    return enabled.contains(ctx.packageName)
}
fun hasPerm(ctx: Context, perm: String) =
    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

@Composable
fun SectionCard(
    title: String, icon: String = "✦",
    colorA: Color = PriyamColors.Violet, colorB: Color = PriyamColors.Cyan,
    subtitle: String = "",
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Card, colorA.copy(alpha = 0.16f))))
            .border(1.dp, colorA.copy(alpha = 0.50f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(13.dp))
                    .background(PriyamColors.gradient(colorA, colorB)),
                contentAlignment = Alignment.Center
            ) {
                Text(icon, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text(title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (subtitle.isNotBlank())
                    Text(subtitle, color = TextDim, fontSize = 11.sp)
            }
        }
        content()
    }
}

/** Section anchor — tile tap par smooth scroll ke liye position yaad rakhta hai. */
@Composable
fun Anchor(key: String, positions: MutableMap<String, Int>, content: @Composable () -> Unit) {
    Box(Modifier.onGloballyPositioned { positions[key] = it.positionInParent().y.toInt() }) {
        content()
    }
}

@Composable
fun SplashScreen() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(700), label = "splashA")
    val scale by animateFloatAsState(if (shown) 1f else 0.72f,
        tween(800, easing = FastOutSlowInEasing), label = "splashS")
    val slide by animateFloatAsState(if (shown) 0f else 46f, tween(800), label = "splashY")
    Box(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(PriyamColors.Bg2, Bg, Color(0xFF1B1140)))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale; translationY = slide }
        ) {
            PriyamLogo(size = 118.dp, animated = true)
            Spacer(Modifier.height(22.dp))
            Text("Priyam AI", color = TextMain, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            Text("Ji sir, main haazir hoon", color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Voice • Agent • Seekhna • Coding • Image",
                color = TextDim, fontSize = 12.sp)
            Spacer(Modifier.height(26.dp))
            PriyamOrb(status = "Listening", kill = false, size = 120.dp)
        }
    }
}

@Composable
fun HudButton(text: String, modifier: Modifier = Modifier, color: Color = CyanDim, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = { SoundFx.tap(); onClick() },
        modifier = modifier.pressScale(interaction),
        interactionSource = interaction,
        shape = RoundedCornerShape(14.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp, pressedElevation = 1.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PermRow(label: String, ok: Boolean, risk: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        val checkScale by animateFloatAsState(if (ok) 1f else 0.7f,
            tween(450, easing = FastOutSlowInEasing), label = "permCheck")
        Box(
            modifier = Modifier.size(28.dp).graphicsLayer { scaleX = checkScale; scaleY = checkScale }
                .clip(CircleShape)
                .background(if (ok) Green.copy(alpha = 0.18f) else Red.copy(alpha = 0.14f))
                .border(1.dp, if (ok) Green else Red, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(if (ok) "✓" else "!", color = if (ok) Green else Red,
                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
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
fun ModelManagerSection() {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") refresh
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ModelDownloader.importFromUri(ctx, uri) { _, m -> msg = m; refresh++ }
    }
    SectionCard("Brain / Model Manager", "◉", PriyamColors.Cyan, PriyamColors.Blue, "Ultra Pack • Phone storage wala dimaag") {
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
            val dlProgress by animateFloatAsState(
                (ModelDownloader.progressPercent.coerceAtLeast(0)) / 100f,
                tween(500), label = "dlProgress")
            LinearProgressIndicator(
                progress = { dlProgress },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                color = PriyamColors.Pink, trackColor = PriyamColors.Violet.copy(alpha = 0.25f))
            Text(ModelDownloader.statusText, color = TextMain, fontSize = 12.sp)
            HudButton("Download cancel karo", Modifier.fillMaxWidth(), Red) { ModelDownloader.cancel() }
        }
        ModelCatalog.options.forEach { option ->
            val dir = ModelManager.modelsDir(ctx)
            val ready = ModelDownloader.isReady(dir, option)
            val partial = ModelDownloader.partialBytes(dir, option)
            val file = java.io.File(dir, option.fileName)
            val isActive = ModelManager.activeModelFile(ctx)?.name == option.fileName
            Column {
                Text(option.title, color = TextMain, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(option.note, color = TextDim, fontSize = 11.sp)
                when {
                    ready -> {
                        Text("Download ho gaya ✓ (${ModelManager.fmt(file.length())})" +
                            if (isActive) " • Yehi chal raha hai" else "",
                            color = Green, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isActive) HudButton("Use karo",
                                Modifier.weight(1f), Green) {
                                ModelManager.setActive(ctx, option.fileName)
                                msg = "Sir, ab yehi model chalega: ${option.title}"
                                refresh++
                            }
                            HudButton("Delete", Modifier.weight(1f), Red) {
                                ModelManager.deleteModel(ctx, file)
                                msg = "Model delete ho gaya sir, storage free."
                                refresh++
                            }
                        }
                    }
                    partial > 0 -> {
                        Text("Adhoora download: ${ModelManager.fmt(partial)} / " +
                            ModelManager.fmt(option.approxBytes),
                            color = Amber, fontSize = 12.sp)
                        HudButton("Resume karo (wahi se aage badhega)",
                            Modifier.fillMaxWidth(), Green) {
                            ModelDownloader.download(ctx, option) { ok, m ->
                                msg = m; if (ok) msg = ""; refresh++
                            }
                        }
                    }
                    else -> {
                        HudButton("Download karo (${ModelManager.fmt(option.approxBytes)})",
                            Modifier.fillMaxWidth()) {
                            val free = ModelManager.freeSpaceBytes(ctx)
                            if (free in 0 until 4_000_000_000L) {
                                msg = "Warning sir: phone me sirf " +
                                    "${ModelManager.fmt(free)} free hai. Kam se kam " +
                                    "4 GB free rakho, pehle kuch delete karo."
                            } else {
                                ModelDownloader.download(ctx, option) { ok, m ->
                                    msg = if (ok) "" else m; refresh++
                                }
                            }
                        }
                    }
                }
            }
        }
        HudButton("Phone storage se .gguf model import karo",
            Modifier.fillMaxWidth(), Color(0xFF334155)) {
            importLauncher.launch(arrayOf("*/*"))
        }
        // Sirf import kiye hue extra model (catalog wale upar dikh rahe hain)
        ModelManager.installedModels(ctx)
            .filter { f -> ModelCatalog.options.none { it.fileName == f.name } }
            .forEach { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${file.name} (${ModelManager.fmt(file.length())})",
                        color = TextMain, fontSize = 12.sp,
                        modifier = Modifier.weight(1f))
                    HudButton("Use") { ModelManager.setActive(ctx, file.name); refresh++ }
                    Spacer(Modifier.width(6.dp))
                    HudButton("Delete", color = Red) {
                        ModelManager.deleteModel(ctx, file); refresh++
                    }
                }
            }
        if (msg.isNotBlank()) {
            Text(msg, color = if (msg.contains("nahi") || msg.contains("Warning"))
                Amber else Cyan, fontSize = 12.sp)
            if (msg.contains("internet", true) || msg.contains("slow", true) ||
                msg.contains("ruk gaya", true)) {
                HudButton("Phir try karo (Retry)", Modifier.fillMaxWidth(), Green) {
                    msg = ""
                    val target = ModelCatalog.options.firstOrNull {
                        !ModelDownloader.isReady(ModelManager.modelsDir(ctx), it)
                    }
                    if (target != null) ModelDownloader.download(ctx, target) { ok, m ->
                        msg = if (ok) "" else m; refresh++
                    }
                }
            }
        }
        // ---- Voice (offline kaan) + Image model status ----
        Text("Offline Kaan + Image Model", color = Cyan,
            fontWeight = FontWeight.Bold, fontSize = 14.sp)
        val voiceReady = VoiceModel.isInstalled(ctx)
        Text(if (voiceReady) "Offline kaan ready hai — Priyam bina beep, bina internet sunegi."
             else "Offline kaan model nahi hai (44 MB). Download karo, phir mic beep " +
                 "band ho jayegi aur Priyam lagataar sunegi, awaaz phone se bahar nahi jayegi.",
            color = if (voiceReady) Green else Amber, fontSize = 12.sp)
        if (VoiceModel.downloading.value) {
            val vp by animateFloatAsState(
                (VoiceModel.progress.value.coerceAtLeast(0)) / 100f,
                tween(500), label = "voiceDl")
            LinearProgressIndicator(progress = { vp },
                modifier = Modifier.fillMaxWidth().height(10.dp)
                    .clip(RoundedCornerShape(50)),
                color = PriyamColors.Pink,
                trackColor = PriyamColors.Violet.copy(alpha = 0.25f))
            Text(VoiceModel.status.value, color = TextMain, fontSize = 12.sp)
        } else if (!voiceReady) {
            HudButton("Offline kaan download karo (44 MB)",
                Modifier.fillMaxWidth(), Green) {
                VoiceModel.download(ctx) { _, m -> msg = m; refresh++ }
            }
        } else {
            HudButton("Voice model delete karo", Modifier.fillMaxWidth(),
                Color(0xFF334155)) {
                VoiceModel.delete(ctx); msg = VoiceModel.status.value; refresh++
            }
        }
        val imgModel = ImageEngine.modelFile(ctx)
        Text(if (imgModel != null)
                "Image model ready: ${imgModel.name} (${ModelManager.fmt(imgModel.length())}) — Studio screen se image banao."
             else "Image model nahi hai — Studio screen se 1.63 GB download karo (Wi-Fi).",
            color = if (imgModel != null) Green else Amber, fontSize = 12.sp)

        Text("ULTRA PACK (total ~10 GB tak phone storage, modular)", color = Cyan,
            fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("Ek bada 10 GB model nahi hoga — phone me 8 GB RAM hai, wo fit hi nahi hoga. " +
            "Isliye alag-alag modules hain, aur ek time par sirf EK heavy model RAM me chalega. " +
            "Sizes estimates hain jab tak file verify na ho.", color = Amber, fontSize = 12.sp)
        val modules = listOf(
            Triple("Smart Brain 3B", "Chat, planning, smart reply — ~2.1 GB", "Part 1: download ready (upar)"),
            Triple("Fast Brain 1.5B", "Quick/background reply, fallback — ~1.1 GB", "Part 1: download ready (upar)"),
            Triple("Offline Kaan (Vosk Hindi)", "Bina beep, bina internet Priyam sunna — ~44 MB", "Part 1: download ready (neeche)"),
            Triple("Wake-word + Voice Assets", "Priyam/Shree sunna, local awaaz — chhota", "Part 1/2"),
            Triple("Image Model (DreamShaper LCM)", "Realistic image phone ke andar — 1.63 GB", "Part 1: Studio se download"),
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

    SectionCard("WhatsApp / App Auto-Reply", "✉", PriyamColors.Teal, PriyamColors.Green, "Background reply, tumhare style me") {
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
    SectionCard("Image Studio", "▣", PriyamColors.Orange, PriyamColors.Pink, "Local edit — face safe") {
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
    SectionCard("Video Studio", "🎬", PriyamColors.Red, PriyamColors.Orange, "Trim, frame, local edit") {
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
    SectionCard("Seekhna / Memory", "♥", PriyamColors.Pink, PriyamColors.Orange, "Yaadein phone storage me") {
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
    SectionCard("Code Studio", "</>", PriyamColors.Green, PriyamColors.Teal, "Coding banao, save karo, chalao") {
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
    var negative by remember { mutableStateOf("blurry, low quality, distorted, deformed, ugly") }
    var style by remember { mutableStateOf("Realistic Photo") }
    var size by remember { mutableStateOf("Square 512") }
    var quality by remember { mutableStateOf("Balanced") }
    var seed by remember { mutableStateOf("") }
    var facePreserve by remember { mutableStateOf(true) }
    var strength by remember { mutableStateOf(0.45f) }
    var msg by remember { mutableStateOf("") }
    var enhanced by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var initPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var refresh by remember { mutableStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") refresh
    var elapsedSec by remember { mutableStateOf(0) }
    val generating = ImageEngine.generating.value
    LaunchedEffect(generating) {
        if (generating) {
            elapsedSec = 0
            while (ImageEngine.generating.value) { delay(1000); elapsedSec++ }
        }
    }
    val pickInit = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            initPhoto = MediaStudio.loadBitmap(ctx, uri, 1024)
            msg = if (initPhoto != null)
                "Photo mil gayi. Face Preserve ON rakho to chehra kam badlega."
                else "Photo load nahi hui."
        }
    }
    val importImageModel = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            ModelDownloader.importFromUri(ctx, uri,
                ImageEngine.imageModelsDir(ctx), makeActive = false) { _, m ->
                msg = m; refresh++
            }
        }
    }

    SectionCard("AI Image Generation", "✦", PriyamColors.Pink, PriyamColors.Violet,
        "Realistic image • Phone ke andar • Koi cloud nahi") {
        val modelReady = ImageEngine.modelFile(ctx) != null
        Text("Realistic photo, portrait, anime, poster, product, nature, architecture, " +
            "logo, wallpaper — sab styles. Image phone ke andar banti hai, " +
            "internet par kuch nahi jaata.",
            color = TextDim, fontSize = 12.sp)
        if (!modelReady) {
            Text("Pehle image model download karo sir: DreamShaper realistic model, " +
                "1.63 GB, Wi-Fi par download karna. Ek baar download, phir bina " +
                "internet image banegi.",
                color = Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (ModelDownloader.downloading) {
                val dlProgress by animateFloatAsState(
                    (ModelDownloader.progressPercent.coerceAtLeast(0)) / 100f,
                    tween(500), label = "imgDl")
                LinearProgressIndicator(progress = { dlProgress },
                    modifier = Modifier.fillMaxWidth().height(10.dp)
                        .clip(RoundedCornerShape(50)),
                    color = PriyamColors.Pink,
                    trackColor = PriyamColors.Violet.copy(alpha = 0.25f))
                Text(ModelDownloader.statusText, color = TextMain, fontSize = 12.sp)
                HudButton("Download cancel karo", Modifier.fillMaxWidth(), Red) {
                    ModelDownloader.cancel()
                }
            } else {
                val imgPartial = ModelDownloader.partialBytes(
                    ImageEngine.imageModelsDir(ctx), ImageModelCatalog.option)
                if (imgPartial > 0) Text(
                    "Adhoora download: ${ModelManager.fmt(imgPartial)} / 1.63 GB",
                    color = Amber, fontSize = 12.sp)
                HudButton(if (imgPartial > 0)
                        "Resume karo (wahi se aage badhega)"
                    else "Image model download karo (1.63 GB)",
                    Modifier.fillMaxWidth(), Green) {
                    val free = ModelManager.freeSpaceBytes(ctx)
                    if (free in 0 until 3_000_000_000L) {
                        msg = "Warning sir: phone me sirf ${ModelManager.fmt(free)} " +
                            "free hai. Kam se kam 3 GB free rakho."
                    } else {
                        ModelDownloader.download(ctx, ImageModelCatalog.option,
                            ImageEngine.imageModelsDir(ctx), makeActive = false) { ok, m ->
                            msg = if (ok) "Image model ready hai sir. Ab image banao."
                                  else m
                            refresh++
                        }
                    }
                }
                HudButton("Phone storage se image model import karo",
                    Modifier.fillMaxWidth(), Color(0xFF334155)) {
                    importImageModel.launch(arrayOf("*/*"))
                }
            }
        } else {
            Text("Image model ready hai sir. Pehli image Fast mode par banao — " +
                "andaaz hai kuch minute lagega aur phone garam hoga, charger lagakar rakho. " +
                "Image banate time brain model band ho jaayega taaki taakat image par lage.",
                color = Green, fontSize = 12.sp)
            HudButton("Image model delete karo", Modifier.fillMaxWidth(), Red) {
                ImageEngine.modelFile(ctx)?.delete()
                msg = "Image model delete ho gaya. Storage free ho gaya sir."
                refresh++
            }
        }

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
            label = { Text("Image prompt (English me best banegi)") },
            modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = negative, onValueChange = { negative = it },
            label = { Text("Negative prompt (kya nahi chahiye)") },
            modifier = Modifier.fillMaxWidth())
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
        Text(when (quality) {
            "Fast" -> "Fast: 4 chakkar, sabse jaldi, halki quality kam."
            "Quality" -> "Quality: 8 chakkar, sabse saaf, sabse slow + garam."
            else -> "Balanced: 6 chakkar, speed aur quality dono theek."
        }, color = TextDim, fontSize = 11.sp)
        OutlinedTextField(value = seed, onValueChange = { seed = it },
            label = { Text("Seed (khaali = random)") }, modifier = Modifier.fillMaxWidth())

        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = facePreserve, onCheckedChange = { facePreserve = it })
            Spacer(Modifier.width(8.dp))
            Text("Face Preserve (apni photo par chehra kam badle)",
                color = TextMain, fontSize = 13.sp)
        }
        if (facePreserve) {
            HudButton(if (initPhoto == null) "Apni photo chuno (usi par image banegi)"
                      else "Photo badlo", Modifier.fillMaxWidth(),
                Color(0xFF334155)) { pickInit.launch("image/*") }
            initPhoto?.let { bmp ->
                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Meri photo",
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                        .clip(RoundedCornerShape(12.dp)))
            }
            Text("Edit strength: ${"%.2f".format(strength)} " +
                "(kam = chehra zyada bachega, zyada = zyada badlav)",
                color = TextDim, fontSize = 12.sp)
            Slider(value = strength, onValueChange = { strength = it },
                valueRange = 0.1f..0.9f)
        }

        if (generating) {
            val total = ImageEngine.progressTotal.value.coerceAtLeast(1)
            val step = ImageEngine.progressStep.value
            val genProgress by animateFloatAsState(step.toFloat() / total,
                tween(600), label = "genProgress")
            LinearProgressIndicator(progress = { genProgress },
                modifier = Modifier.fillMaxWidth().height(12.dp)
                    .clip(RoundedCornerShape(50)),
                color = PriyamColors.Pink,
                trackColor = PriyamColors.Violet.copy(alpha = 0.25f))
            Text("${ImageEngine.statusText.value} • ${elapsedSec} sec ho gaye. " +
                "App khula rakho sir, phone garam hona normal hai.",
                color = Cyan, fontSize = 12.sp)
            HudButton("Roko (cancel)", Modifier.fillMaxWidth(), Red) {
                ImageEngine.cancel()
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Prompt behtar banao", Modifier.weight(1f)) {
                val guard = ImagePromptGuard.blockedReason(prompt)
                if (guard != null) { msg = guard }
                else if (LocalLLM.isReady(ctx) && prompt.isNotBlank()) {
                    msg = "Prompt bana rahi hoon sir..."
                    LocalLLM.chat(ctx, "Is image prompt ko English me detail ke saath " +
                        "behtar banao, style $style. Sirf prompt likho: $prompt") { out ->
                        enhanced = out ?: ""
                        msg = if (out != null) "Behtar prompt ready hai."
                              else "Prompt nahi ban paya."
                    }
                } else {
                    enhanced = "$prompt, ${styleSuffix(style)}"
                    msg = "Template se prompt taiyaar hai sir."
                }
            }
            HudButton(if (generating) "Ban rahi hai..." else "Image banao",
                Modifier.weight(1f), Green) {
                val guard = ImagePromptGuard.blockedReason(prompt)
                when {
                    guard != null -> msg = guard
                    generating -> msg = "Ek image pehle se ban rahi hai sir."
                    prompt.isBlank() && enhanced.isBlank() ->
                        msg = "Sir, pehle likho kya banana hai. Example: " +
                            "\"a village at sunset, river, mountains\""
                    !modelReady ->
                        msg = "Sir, pehle upar se image model download karo (1.63 GB)."
                    else -> {
                        val finalPrompt = enhanced.ifBlank {
                            "$prompt, ${styleSuffix(style)}"
                        }
                        val (w, h) = when (size) {
                            "Portrait" -> 512 to 768
                            "Landscape" -> 768 to 512
                            else -> 512 to 512
                        }
                        val (steps, cfg) = when (quality) {
                            "Fast" -> 4 to 1.0f
                            "Quality" -> 8 to 1.5f
                            else -> 6 to 1.5f
                        }
                        val seedVal = seed.toLongOrNull() ?: -1L
                        val history = Prefs.sp(ctx).getString("image_prompts", "") ?: ""
                        Prefs.sp(ctx).edit().putString("image_prompts",
                            (prompt + " | " + style + "\n" + history).take(4000)).apply()
                        msg = "Image bana rahi hoon sir..."
                        ImageEngine.generate(ctx, finalPrompt, negative, w, h,
                            steps, cfg, seedVal,
                            if (facePreserve) initPhoto else null, strength) { bmp, err ->
                            if (bmp != null) {
                                result = bmp
                                SoundFx.success()
                                msg = "Ho gaya sir! Image ready hai. " +
                                    "Gallery me save karna ho to neeche button hai."
                            } else {
                                SoundFx.error()
                                msg = err ?: "Sir, image nahi ban payi."
                            }
                        }
                    }
                }
            }
        }
        if (enhanced.isNotBlank()) {
            Text("Enhanced prompt:", color = Cyan, fontSize = 12.sp,
                fontWeight = FontWeight.Bold)
            Text(enhanced, color = TextMain, fontSize = 12.sp)
        }
        result?.let { bmp ->
            Image(bitmap = bmp.asImageBitmap(), contentDescription = "Bani hui image",
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp)))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("Gallery me save karo", Modifier.weight(1f), Green) {
                    val name = MediaStudio.saveImage(ctx, bmp)
                    msg = if (name != null) "Save ho gayi sir: Pictures/Priyam/$name"
                          else "Save nahi hui sir."
                }
                HudButton("Share karo", Modifier.weight(1f)) {
                    try {
                        val file = java.io.File(ctx.cacheDir, "priyam_image.jpg")
                        file.outputStream().use {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
                        }
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            ctx, ctx.packageName + ".files", file)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/jpeg"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(intent, "Image share karo"))
                    } catch (e: Exception) {
                        msg = "Share nahi hua sir: ${e.message}"
                    }
                }
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Cyan, fontSize = 12.sp)
    }
}

fun styleSuffix(style: String): String = when (style) {
    "Realistic Photo" -> "realistic photo, photorealistic, highly detailed, sharp focus, professional lighting, 8k"
    "Portrait" -> "portrait photo, detailed face, soft studio lighting, photorealistic, sharp focus"
    "Anime" -> "anime style, vibrant colors, clean line art, detailed"
    "Poster" -> "movie poster style, dramatic composition, bold colors, highly detailed"
    "Product" -> "product photography, studio lighting, clean background, commercial photo, sharp"
    "Nature" -> "nature photography, golden hour, vivid colors, highly detailed landscape"
    "Architecture" -> "architecture photography, modern building, dramatic sky, highly detailed"
    "Logo/Icon" -> "minimal logo design, flat vector, clean, centered, plain background"
    "Wallpaper" -> "phone wallpaper, stunning, vibrant, highly detailed, vertical composition"
    else -> "highly detailed, sharp focus, professional lighting"
}


@Composable
fun AgentSection() {
    val ctx = LocalContext.current
    SectionCard("Agent Mode", "▶", PriyamColors.Violet, PriyamColors.Pink, "Plan • Execute • Verify • Retry") {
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
    SectionCard("Cloud API (Optional)", "☁", PriyamColors.Blue, PriyamColors.Teal, "Hybrid brain — phone + cloud") {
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
