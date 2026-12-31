package com.priyam.assistant

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = PriyamColors.Bg
private val Card = PriyamColors.Card
private val Cyan = PriyamColors.Cyan
private val CyanDim = Color(0xFF7C3AED)
private val TextMain = PriyamColors.TextMain
private val TextDim = PriyamColors.TextDim
private val Green = PriyamColors.Green
private val Red = PriyamColors.Red
private val Amber = PriyamColors.Amber

enum class Tab(val label: String, val icon: String) {
    HOME("Home", "⌂"), CHAT("Chat", "💬"), STUDIO("Studio", "✦"),
    AGENT("Agent", "▶"), SETTINGS("Settings", "⚙")
}

/** Professional multi-screen shell — har cheez apni screen par, bottom navigation ke saath. */
@Composable
fun AppShell() {
    var tab by remember { mutableStateOf(Tab.HOME) }
    BackHandler(enabled = tab != Tab.HOME) { tab = Tab.HOME }
    Column(Modifier.fillMaxSize()
        .background(Brush.verticalGradient(listOf(PriyamColors.Bg2, Bg)))) {
        Box(Modifier.weight(1f)) {
            AnimatedContent(targetState = tab, label = "tab",
                transitionSpec = {
                    (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(320)))
                        .togetherWith(slideOutHorizontally(tween(320)) { -it / 4 } +
                            fadeOut(tween(220)))
                }) { current ->
                when (current) {
                    Tab.HOME -> HomeScreen { tab = it }
                    Tab.CHAT -> ChatScreen()
                    Tab.STUDIO -> StudioScreen()
                    Tab.AGENT -> AgentScreen()
                    Tab.SETTINGS -> SettingsScreen()
                }
            }
        }
        // Bottom navigation
        Row(
            Modifier.fillMaxWidth().background(Card.copy(alpha = 0.96f))
                .border(1.dp, PriyamColors.Violet.copy(alpha = 0.35f))
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Tab.values().forEach { t ->
                val selected = tab == t
                val scale by animateFloatAsState(if (selected) 1.12f else 1f,
                    tween(220), label = "navScale")
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected)
                            PriyamColors.Violet.copy(alpha = 0.28f) else Color.Transparent)
                        .clickable { SoundFx.tap(); tab = t }
                        .padding(vertical = 6.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                ) {
                    Text(t.icon, fontSize = 19.sp,
                        color = if (selected) Cyan else TextDim)
                    Text(t.label, fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Normal,
                        color = if (selected) TextMain else TextDim)
                }
            }
        }
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        PriyamLogo(size = 42.dp, animated = true)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = TextDim, fontSize = 11.sp)
        }
    }
}

@Composable
fun StartStopKill() {
    val ctx = LocalContext.current
    val kill = AppState.kill.value
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            Prefs.killSwitch = false
            ContextCompat.startForegroundService(ctx,
                Intent(ctx, PriyamVoiceService::class.java))
            Speaker.speak(ctx, "Ji sir, main sun rahi hoon. Priyam bolkar bulao.")
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()) {
        HudButton(if (PriyamVoiceService.running) "Voice ON hai" else "▶ Start Priyam",
            Modifier.weight(1f), CyanDim) {
            if (hasPerm(ctx, Manifest.permission.RECORD_AUDIO)) {
                Prefs.killSwitch = false
                ContextCompat.startForegroundService(ctx,
                    Intent(ctx, PriyamVoiceService::class.java))
                Speaker.speak(ctx, "Ji sir, main sun rahi hoon.")
            } else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        HudButton("■ Stop Voice", Modifier.weight(1f), Color(0xFF334155)) {
            PriyamOverlay.hide()
            ctx.stopService(Intent(ctx, PriyamVoiceService::class.java))
            AppState.status.value = "Idle"
            AppState.voiceState.value = "Band hai"
        }
    }
    HudButton(if (kill) "KILL SWITCH ON hai — Resume karo"
              else "⛔ KILL SWITCH (sab turant roko)",
        Modifier.fillMaxWidth(), if (kill) Green else Red) {
        Prefs.killSwitch = !kill
        if (!kill) {
            Speaker.stop(); PendingConfirm.clear(); LocalLLM.unload(ctx)
            ImageEngine.cancel(); PriyamOverlay.hide()
            AppState.status.value = "Paused"
            AppState.voiceState.value = "Ruki hui hai (kill switch ON)"
        } else AppState.status.value = "Listening"
        Prefs.audit(ctx, "UI", "Kill switch", if (!kill) "ON" else "OFF")
    }
}

@Composable
fun HomeScreen(go: (Tab) -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick
    val status = AppState.status.value
    val kill = AppState.kill.value

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Stagger(0) {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PriyamLogo(size = 54.dp, animated = true)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Priyam AI", color = TextMain, fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold)
                        Text("Namaste ${Prefs.userName} sir • Tumhari personal Jarvis",
                            color = TextDim, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                StatusPill(status, kill)
                Spacer(Modifier.height(4.dp))
                Text(AppState.voiceState.value, color = TextDim, fontSize = 12.sp)
                val wake = AppState.wakePulse.value
                var orbScale by remember { mutableStateOf(1f) }
                LaunchedEffect(wake) {
                    if (wake > 0) { orbScale = 1.18f; delay(650); orbScale = 1f }
                }
                val animatedOrbScale by animateFloatAsState(orbScale, tween(500),
                    label = "wakeOrb")
                Box(Modifier.graphicsLayer {
                    scaleX = animatedOrbScale; scaleY = animatedOrbScale
                }, contentAlignment = Alignment.Center) {
                    PriyamOrb(status = status, kill = kill, size = 185.dp)
                }
                Text(when {
                    kill -> "Ruki hui hoon sir"
                    status == "Listening" -> "Ji sir, sun rahi hoon..."
                    status == "Thinking" -> "Ji sir, soch rahi hoon..."
                    status == "Working" -> "Ji sir, kaam kar rahi hoon..."
                    else -> "\"Priyam\" bolo, main haazir ho jaungi"
                }, color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (AppState.heardLive.value.isNotBlank())
                    Text("Sun rahi hoon: ${AppState.heardLive.value}",
                        color = TextDim, fontSize = 12.sp)
                if (AppState.lastReply.value.isNotBlank())
                    Text("Priyam: ${AppState.lastReply.value}",
                        color = TextMain, fontSize = 13.sp)
                Text(if (PriyamOverlay.canShow(ctx)) "Screen par aana: ON"
                     else "Screen par aana: Overlay permission chahiye (Settings)",
                    color = if (PriyamOverlay.canShow(ctx)) Green else Amber,
                    fontSize = 11.sp)
            }
        }

        AppState.pendingLabel.value?.let { label ->
            SectionCard("Confirmation chahiye", "!", PriyamColors.Amber,
                PriyamColors.Orange, "Tumhari haan ke bina nahi hoga") {
                Text(label, color = Amber, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudButton("Haan, kar do", Modifier.weight(1f), Green) {
                        SoundFx.success()
                        val r = PendingConfirm.confirm() ?: ""
                        Speaker.speak(ctx, r)
                        Prefs.audit(ctx, "UI confirm", label, r)
                    }
                    HudButton("Nahi, cancel", Modifier.weight(1f), Red) {
                        SoundFx.error()
                        PendingConfirm.clear()
                        Speaker.speak(ctx, "Cancel kar diya sir.")
                        Prefs.audit(ctx, "UI cancel", label, "cancelled")
                    }
                }
            }
        }

        Stagger(1) { StartStopKill() }

        Stagger(2) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Actions", color = TextMain, fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTile("💬", "Chat karo", "Baat, photo, document",
                        PriyamColors.Violet, PriyamColors.Pink,
                        Modifier.weight(1f)) { go(Tab.CHAT) }
                    SectionTile("✦", "Image banao", "Realistic AI image",
                        PriyamColors.Pink, PriyamColors.Orange,
                        Modifier.weight(1f)) { go(Tab.STUDIO) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTile("▶", "Agent Mode", "Lambe kaam, auto-reply",
                        PriyamColors.Cyan, PriyamColors.Blue,
                        Modifier.weight(1f)) { go(Tab.AGENT) }
                    SectionTile("⚙", "Settings", "Model, account, security",
                        PriyamColors.Green, PriyamColors.Teal,
                        Modifier.weight(1f)) { go(Tab.SETTINGS) }
                }
            }
        }

        val recent = remember(tick) { ChatStore.load(ctx).firstOrNull() }
        if (recent != null && recent.messages.isNotEmpty()) {
            Stagger(3) {
                SectionCard("Recent Chat", "💬", PriyamColors.Violet, PriyamColors.Pink,
                    recent.title) {
                    Text(recent.messages.last().text.take(140),
                        color = TextDim, fontSize = 12.sp)
                    HudButton("Chat kholo", Modifier.fillMaxWidth()) { go(Tab.CHAT) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

// ---------------- CHAT ----------------

@Composable
fun ChatScreen() {
    val ctx = LocalContext.current
    val conversations = remember { mutableStateListOf<Conversation>().apply {
        addAll(ChatStore.load(ctx))
    } }
    var currentId by remember {
        mutableStateOf(conversations.firstOrNull()?.id ?: "")
    }
    var showHistory by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<Attachment?>(null) }
    var thinking by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    fun current(): Conversation {
        var conv = conversations.firstOrNull { it.id == currentId }
        if (conv == null) {
            conv = ChatStore.newConversation()
            conversations.add(0, conv)
            currentId = conv.id
        }
        return conv
    }
    fun persist() { ChatStore.save(ctx, conversations) }
    fun scrollToEnd() {
        scope.launch {
            val n = current().messages.size
            if (n > 0) listState.animateScrollToItem(n - 1)
        }
    }

    val attachLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            Thread {
                val att = AttachmentReader.read(ctx, uri)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    attachment = att
                }
            }.start()
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            attachment = Attachment(Uri.EMPTY, "camera-photo.jpg", 0, "image/jpeg",
                true, "", "Camera photo attach hai sir.", bmp)
        }
    }

    fun addReply(text: String) {
        val conv = current()
        conv.messages.add(ChatMessage(false, text, System.currentTimeMillis()))
        conv.updatedMs = System.currentTimeMillis()
        thinking = false
        persist()
        scrollToEnd()
        if (Prefs.chatSpeak) Speaker.speak(ctx, text.take(400))
    }

    fun send() {
        val text = input.trim()
        val att = attachment
        if (text.isBlank() && att == null) return
        val conv = current()
        conv.messages.add(ChatMessage(true,
            text.ifBlank { if (att?.isImage == true) "Is photo ke baare me batao"
                            else "Is file ke baare me batao" },
            System.currentTimeMillis(),
            att?.name ?: "", att?.note ?: ""))
        if (conv.title == "Nayi chat" && text.isNotBlank())
            conv.title = text.take(42)
        conv.updatedMs = System.currentTimeMillis()
        input = ""
        attachment = null
        thinking = true
        persist()
        scrollToEnd()
        SoundFx.tap()

        val question = text.ifBlank { "Iske baare me batao, summary do" }
        when {
            att != null && att.isImage -> {
                if (CloudBrain.isConfigured() && att.preview != null) {
                    val out = ByteArrayOutputStream()
                    att.preview.compress(Bitmap.CompressFormat.JPEG, 80, out)
                    CloudBrain.chatWithImage(
                        "Tum Priyam ho, sir ki personal Jarvis. Hinglish me jawab do. $question",
                        out.toByteArray()) { result, error ->
                        addReply(result ?: "Sir, photo cloud se nahi padh payi: $error. " +
                            "Photo edit karna ho to Studio screen me Image Studio hai.")
                    }
                } else {
                    addReply(att.note + " Studio screen me jaakar is photo ko edit bhi " +
                        "kar sakte ho, chehra bilkul nahi badlega.")
                }
            }
            att != null && att.extractedText.isNotBlank() -> {
                val prompt = "Sir ne ek file bheji hai: ${att.name}\n" +
                    "File ka content:\n${att.extractedText.take(6000)}\n\n" +
                    "Sir ka sawal: $question\nFile ke content ke hisaab se Hinglish me jawab do."
                if (BrainRouter.anyBrainReady(ctx)) {
                    BrainRouter.chat(ctx, prompt) { ans ->
                        addReply(ans ?: "Sir, file padh li hai par jawab ban nahi paya. " +
                            "Brain model download hai ya nahi, Settings me check karo.")
                    }
                } else addReply("Sir, file padh li hai (${att.extractedText.length} akshar), " +
                    "par jawab ke liye brain chahiye — Settings se model download karo " +
                    "ya Cloud API set karo.")
            }
            att != null -> addReply(att.note)
            looksLikeCommand(text) -> {
                CommandEngine.handle(ctx, text)
                handlerPost(600) {
                    addReply(AppState.lastReply.value.ifBlank { "Ji sir, kar rahi hoon." })
                }
            }
            BrainRouter.anyBrainReady(ctx) -> {
                BrainRouter.chat(ctx, text) { ans ->
                    addReply(ans ?: "Sir, jawab nahi ban paya. Model load ho raha hoga, " +
                        "thodi der me phir poochho.")
                }
            }
            else -> addReply("Ji sir. Abhi mera brain download nahi hai, isliye lambi baat " +
                "nahi kar sakti. Settings screen se Smart model download karo ya Cloud API " +
                "set karo, phir sab jawab dungi. Phone ke kaam abhi bhi bol sakte ho, " +
                "jaise \"WhatsApp kholo\".")
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            PriyamLogo(size = 38.dp, animated = true)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text("Priyam se Chat", color = TextMain, fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold)
                Text(if (Prefs.privateMode) "Private mode: chat save nahi hogi"
                     else AppState.voiceState.value,
                    color = TextDim, fontSize = 11.sp)
            }
            HudButton("History") { showHistory = true }
            Spacer(Modifier.width(6.dp))
            HudButton("+ Nayi", color = Green) {
                val conv = ChatStore.newConversation()
                conversations.add(0, conv)
                currentId = conv.id
                persist()
            }
        }

        if (showHistory) {
            Column(Modifier.weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Chat History", color = TextMain, fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    HudButton("Band karo", color = Color(0xFF334155)) { showHistory = false }
                }
                OutlinedTextField(value = search, onValueChange = { search = it },
                    label = { Text("History me dhundho") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                val filtered = conversations.filter {
                    search.isBlank() || it.title.contains(search, true) ||
                        it.messages.any { m -> m.text.contains(search, true) }
                }
                if (filtered.isEmpty()) {
                    Text("Abhi koi chat history nahi hai sir. Pehli chat shuru karo.",
                        color = TextDim, fontSize = 13.sp)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { conv ->
                        var renaming by remember(conv.id) { mutableStateOf(false) }
                        var newTitle by remember(conv.id) { mutableStateOf(conv.title) }
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Card)
                            .border(1.dp, PriyamColors.Violet.copy(alpha = 0.4f),
                                RoundedCornerShape(14.dp))
                            .clickable { currentId = conv.id; showHistory = false }
                            .padding(12.dp)) {
                            Text(conv.title, color = TextMain, fontSize = 14.sp,
                                fontWeight = FontWeight.Bold)
                            Text("${conv.messages.size} messages • " +
                                SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
                                    .format(Date(conv.updatedMs)),
                                color = TextDim, fontSize = 11.sp)
                            conv.messages.lastOrNull()?.let {
                                Text(it.text.take(90), color = TextDim, fontSize = 12.sp)
                            }
                            if (renaming) {
                                OutlinedTextField(value = newTitle,
                                    onValueChange = { newTitle = it },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                                HudButton("Naam save karo", Modifier.fillMaxWidth(), Green) {
                                    conv.title = newTitle.ifBlank { conv.title }
                                    renaming = false; persist()
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HudButton("Naam badlo") { renaming = true }
                                    HudButton("Delete", color = Red) {
                                        conversations.remove(conv)
                                        if (currentId == conv.id)
                                            currentId = conversations.firstOrNull()?.id ?: ""
                                        persist()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val conv = current()
            if (conv.messages.isEmpty()) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    PriyamOrb(status = AppState.status.value,
                        kill = AppState.kill.value, size = 130.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("Ji sir, kya baat karni hai?", color = TextMain,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Likh kar bhejo, mic se bolo, ya + dabakar photo/document bhejo. " +
                        "\"WhatsApp kholo\" jaisi command yahan se bhi chalegi.",
                        color = TextDim, fontSize = 12.sp)
                }
            } else {
                LazyColumn(state = listState,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(conv.messages) { msg -> ChatBubble(msg) {
                        clipboard.setText(AnnotatedString(msg.text))
                    } }
                    if (thinking) item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PriyamLogo(size = 28.dp, animated = true)
                            Spacer(Modifier.width(8.dp))
                            Text("Priyam soch rahi hai...", color = Cyan, fontSize = 13.sp)
                        }
                    }
                }
            }

            attachment?.let { att ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Card)
                        .border(1.dp, Cyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(8.dp)) {
                    att.preview?.let { bmp ->
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = att.name,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(att.name, color = TextMain, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold)
                        Text("${ModelManager.fmt(att.sizeBytes)} • ${att.note}",
                            color = TextDim, fontSize = 11.sp)
                    }
                    HudButton("✕", color = Red) { attachment = null }
                }
            }
            if (AppState.heardLive.value.isNotBlank() && PriyamVoiceService.running) {
                Text("🎙 Sun rahi hoon: ${AppState.heardLive.value}",
                    color = Cyan, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HudButton("+") { attachLauncher.launch("*/*") }
                HudButton("📷") { cameraLauncher.launch(null) }
                OutlinedTextField(value = input, onValueChange = { input = it },
                    placeholder = { Text("Priyam ko likho...") },
                    modifier = Modifier.weight(1f), maxLines = 4)
                HudButton("🎙", color = if (PriyamVoiceService.running) Green
                    else Color(0xFF334155)) {
                    if (!PriyamVoiceService.running) {
                        Prefs.killSwitch = false
                        ContextCompat.startForegroundService(ctx,
                            Intent(ctx, PriyamVoiceService::class.java))
                    }
                    if (AppState.heardLive.value.isNotBlank())
                        input = AppState.heardLive.value
                }
                HudButton("➤", color = Green) { send() }
            }
        }
    }
}

private fun handlerPost(delayMs: Long, block: () -> Unit) {
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(block, delayMs)
}

private fun looksLikeCommand(text: String): Boolean {
    val c = text.lowercase()
    val verbs = listOf("kholo", "khol do", "torch", "alarm", "scroll", "screenshot",
        "battery kitni", "time kya", "search karo", "call karo", "message bhejo",
        "image banao", "photo banao", "band karo", "chalu karo", "screen padho",
        "yaad rakho", "bhool jao", "kya yaad hai")
    return text.length < 90 && verbs.any { c.contains(it) }
}

@Composable
fun ChatBubble(msg: ChatMessage, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start) {
        if (!msg.fromUser) {
            PriyamLogo(size = 30.dp, animated = false)
            Spacer(Modifier.width(7.dp))
        }
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(
                topStart = 16.dp, topEnd = 16.dp,
                bottomStart = if (msg.fromUser) 16.dp else 4.dp,
                bottomEnd = if (msg.fromUser) 4.dp else 16.dp))
                .background(if (msg.fromUser)
                    Brush.linearGradient(listOf(PriyamColors.Violet, PriyamColors.Pink))
                    else Brush.linearGradient(listOf(Card, Card)))
                .border(1.dp, if (msg.fromUser) Color.Transparent
                    else PriyamColors.Violet.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .clickable { onCopy() }
                .padding(11.dp)
        ) {
            if (msg.attachmentName.isNotBlank()) {
                Text("📎 ${msg.attachmentName}", color = Amber, fontSize = 12.sp,
                    fontWeight = FontWeight.Bold)
                if (msg.attachmentInfo.isNotBlank())
                    Text(msg.attachmentInfo, color = TextDim, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
            }
            Text(msg.text, color = TextMain, fontSize = 14.sp)
            Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timeMs)) +
                " • tap = copy", color = TextDim, fontSize = 10.sp)
        }
    }
}

// ---------------- STUDIO / AGENT / SETTINGS ----------------

@Composable
fun StudioScreen() {
    var sub by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Studio", "Image • Video • Code — sab ek jagah")
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("✦ Image", "🎬 Video", "</> Code").forEachIndexed { i, label ->
                HudButton(label, Modifier.weight(1f),
                    if (sub == i) CyanDim else Color(0xFF334155)) { sub = i }
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (sub) {
                0 -> { Stagger(0) { ImageGenSection() }
                       Stagger(1) { ImageStudioSection() } }
                1 -> Stagger(0) { VideoStudioSection() }
                else -> Stagger(0) { CodeStudioSection() }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun AgentScreen() {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Agent", "Lambe kaam • Auto-reply • Audit log")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Stagger(0) { AgentSection() }
            Stagger(1) { AutoReplySection() }
            Stagger(2) { AuditSection() }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Prefs.userName) }
    var soundOn by remember { mutableStateOf(Prefs.soundOn) }
    var chatSpeak by remember { mutableStateOf(Prefs.chatSpeak) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Settings / Account", "Profile • Model • Cloud • Security")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Stagger(0) {
                SectionCard("Account", "👤", PriyamColors.Violet, PriyamColors.Pink,
                    "Priyam AI — tumhara personal assistant") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PriyamLogo(size = 52.dp, animated = true)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Priyam AI", color = TextMain, fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold)
                            Text("Version 3.0 • Phone + optional Cloud",
                                color = TextDim, fontSize = 11.sp)
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it },
                        label = { Text("Tumhara naam (Priyam aise bulayegi)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                    HudButton("Naam save karo", Modifier.fillMaxWidth(), Green) {
                        Prefs.userName = name.ifBlank { "Shubham" }
                        Prefs.audit(ctx, "Account", "Naam badla", Prefs.userName)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = soundOn, onCheckedChange = {
                            soundOn = it; Prefs.soundOn = it; if (it) SoundFx.wake()
                        })
                        Spacer(Modifier.width(8.dp))
                        Text("UI Sound", color = TextMain, fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = chatSpeak, onCheckedChange = {
                            chatSpeak = it; Prefs.chatSpeak = it
                        })
                        Spacer(Modifier.width(8.dp))
                        Text("Chat ke jawab bol kar bhi sunao",
                            color = TextMain, fontSize = 13.sp)
                    }
                    StartStopKill()
                }
            }
            Stagger(1) { ModelManagerSection() }
            Stagger(2) { CloudSection() }
            Stagger(3) { MemorySection() }
            Stagger(4) { ScreenOffSection() }
            Stagger(5) { PermissionsSection() }
            Stagger(6) { SecuritySection() }
            Stagger(7) {
                SectionCard("About Priyam AI", "✦", PriyamColors.Cyan, PriyamColors.Blue,
                    "College project — Pehle Risk, Phir Fix") {
                    Text("Priyam AI tumhare phone ke andar chalti hai: offline wake word, " +
                        "on-device brain, on-device image generation, seekhna, coding, " +
                        "agent mode. Cloud sirf tab jab tum khud API set karo. " +
                        "Har kaam audit log me, kill switch hamesha tumhare haath me.",
                        color = TextDim, fontSize = 12.sp)
                    Text("App storage: ${ModelManager.fmt(ModelManager.appStorageBytes(ctx))} • " +
                        "Phone free: ${ModelManager.fmt(ModelManager.freeSpaceBytes(ctx))}",
                        color = TextMain, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun PermissionsSection() {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2000); tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) {}
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) {}
    SectionCard("Permissions + Mic Test", "✓", PriyamColors.Green, PriyamColors.Teal,
        "Sab official, tumhare haath me") {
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
            "Wake word + command sunne ke liye. Offline kaan model se awaaz phone se bahar nahi jaati.") {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        PermRow("Contacts (call by name)", hasPerm(ctx, Manifest.permission.READ_CONTACTS),
            "Sirf number dhundhne ke liye, data phone se bahar nahi jaata.") {
            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
        val callLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()) {}
        PermRow("Phone / Call (lock se call lagana)",
            hasPerm(ctx, Manifest.permission.CALL_PHONE),
            "Lock/screen-off se seedhi call ke liye. Call system ke through lagti hai, lock bypass nahi hota. Har call audit log me jaati hai.") {
            callLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE,
                Manifest.permission.ANSWER_PHONE_CALLS))
        }
        PermRow("Display over other apps", Settings.canDrawOverlays(ctx),
            "\"Priyam\" bolte hi Priyam dusri app ke upar screen par aayegi.") {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        // Mic test: live suna hua text
        Text("Mic Test", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("State: ${AppState.voiceState.value}", color = Cyan, fontSize = 12.sp)
        val level by animateFloatAsState(AppState.micLevel.value, tween(150),
            label = "micLevel")
        LinearProgressIndicator(progress = { level },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
            color = Green, trackColor = PriyamColors.Violet.copy(alpha = 0.25f))
        Text(if (AppState.heardLive.value.isBlank())
                "Start karke kuch bolo — jo sunai dega yahan live dikhega."
             else "Suna: ${AppState.heardLive.value}",
            color = TextMain, fontSize = 13.sp)
        HudButton(if (PriyamVoiceService.running) "Mic chal raha hai — bolo"
                  else "Mic test shuru karo", Modifier.fillMaxWidth(), Green) {
            Prefs.killSwitch = false
            ContextCompat.startForegroundService(ctx,
                Intent(ctx, PriyamVoiceService::class.java))
        }
        Text("HyperOS setup: Settings → Apps → Priyam AI → Autostart ON • " +
            "Battery saver → No restrictions • \"Display pop-up windows while " +
            "running in background\" ON. Hamesha sunne se thodi battery lagegi — " +
            "notification hamesha dikhegi taaki pata rahe mic ON hai.",
            color = Amber, fontSize = 11.sp)
    }
}

@Composable
fun SecuritySection() {
    val ctx = LocalContext.current
    SectionCard("Security — Pehle Risk, Phir Fix", "⛨", PriyamColors.Amber,
        PriyamColors.Orange, "College demo section") {
        Text("RISK: Accessibility permission milte hi ek app har app ki screen padh " +
            "sakta hai, button click kar sakta hai, type kar sakta hai. Galat haathon " +
            "me ye OTP chori, fake message, payment fraud tak kar sakta hai. " +
            "Isi liye sir ne bola: pehle todo, phir jodo.",
            color = TextMain, fontSize = 13.sp)
        Text("FIX (Priyam AI me laga hai):\n" +
            "1) Sensitive kaam (message/call) se pehle confirmation\n" +
            "2) OTP / PIN / password / payment hamesha BLOCKED\n" +
            "3) Kill switch — ek tap me sab ruk jaata hai\n" +
            "4) Audit log — har command time ke saath record\n" +
            "5) Auto-reply allowlist default-deny\n" +
            "6) Least privilege — har permission alag, kabhi bhi revoke\n" +
            "7) Brain, image aur wake word phone ke andar — data bahar nahi",
            color = TextMain, fontSize = 13.sp)
        var confirmMode by remember { mutableStateOf(Prefs.confirmMode) }
        Text("Confirmation setting (owner ke haath me):", color = TextMain,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
            "Warning: ab message/call bina poochhe hoga. OTP/PIN/payment phir bhi " +
            "hamesha rukega. Kill switch aur audit log phir bhi chalega.",
            color = Red, fontSize = 12.sp)
    }
}

@Composable
fun AuditSection() {
    val ctx = LocalContext.current
    SectionCard("Audit Log + Storage", "⚙", PriyamColors.Violet, PriyamColors.Cyan,
        "Har kaam ka record") {
        @Suppress("UNUSED_EXPRESSION") AppState.auditVersion.value
        val lines = Prefs.auditLines(ctx).take(25)
        if (lines.isEmpty()) Text("Abhi koi record nahi hai.",
            color = TextDim, fontSize = 12.sp)
        lines.forEach { Text(it, color = TextDim, fontSize = 11.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HudButton("Log clear karo", Modifier.weight(1f), Color(0xFF334155)) {
                Prefs.clearAudit(ctx)
            }
            HudButton("Drafts clear", Modifier.weight(1f), Color(0xFF334155)) {
                Prefs.clearDrafts(ctx)
            }
        }
        Text("App storage: ${ModelManager.fmt(ModelManager.appStorageBytes(ctx))} • " +
            "Phone free: ${ModelManager.fmt(ModelManager.freeSpaceBytes(ctx))}",
            color = TextDim, fontSize = 12.sp)
    }
}

@Composable
fun ScreenOffSection() {
    val ctx = LocalContext.current
    var screenOff by remember { mutableStateOf(Prefs.screenOffListen) }
    var distance by remember { mutableStateOf(Prefs.distanceMode) }
    var speaker by remember { mutableStateOf(Prefs.callSpeaker) }
    var boot by remember { mutableStateOf(Prefs.autostartOnBoot) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2500); tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick
    val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE)
        as android.os.PowerManager
    val batteryFree = pm.isIgnoringBatteryOptimizations(ctx.packageName)
    SectionCard("Screen Band + Door Se Sunna + Lock Call", "🌙",
        PriyamColors.Violet, PriyamColors.Cyan,
        "Screen off, lock, door se awaaz — sab chalega") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = screenOff, onCheckedChange = {
                screenOff = it; Prefs.screenOffListen = it
                Prefs.audit(ctx, "UI", "Screen-off listen", if (it) "ON" else "OFF")
            })
            Spacer(Modifier.width(8.dp))
            Text("Screen band par bhi suno", color = TextMain, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold)
        }
        Text("Sach: screen band par lagataar sunne se battery zyada lagegi " +
            "(andaaz ghante me kuch percent, phone/room par nirbhar). " +
            "Kill switch dabate hi mic aur ye sab band ho jaata hai.",
            color = Amber, fontSize = 11.sp)
        Text("Door se sunna (sensitivity):", color = TextMain, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Paas", 1 to "Normal", 2 to "Door").forEach { (mode, label) ->
                HudButton(label, Modifier.weight(1f),
                    if (distance == mode) CyanDim else Color(0xFF334155)) {
                    distance = mode; Prefs.distanceMode = mode
                }
            }
        }
        Text("Door mode me dhundhli awaaz par bhi Priyam jaag jaati hai. " +
            "Kitni door se sunegi ye phone ke mic aur kamre ke shor par hai — " +
            "shaant kamre me 2-3 metre se try karo.",
            color = TextDim, fontSize = 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = speaker, onCheckedChange = {
                speaker = it; Prefs.callSpeaker = it
            })
            Spacer(Modifier.width(8.dp))
            Text("Lock se call par speaker ON (door se baat ke liye)",
                color = TextMain, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = boot, onCheckedChange = {
                boot = it; Prefs.autostartOnBoot = it
            })
            Spacer(Modifier.width(8.dp))
            Text("Phone restart ke baad khud chalu ho",
                color = TextMain, fontSize = 13.sp)
        }
        PermRow("Battery restriction hatao (screen-off ke liye zaroori)",
            batteryFree,
            "Ye ON na ho to HyperOS screen band hote hi Priyam ko sula sakta hai.") {
            try {
                ctx.startActivity(Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Text("HyperOS poora setup (ek baar kar do):\n" +
            "1) Settings → Apps → Priyam AI → Autostart ON\n" +
            "2) Battery saver → No restrictions\n" +
            "3) Upar wala battery button ON karo\n" +
            "4) Notifications → Lock screen par dikhao ON\n" +
            "5) Display over other apps + background pop-up ON (Permissions me hai)\n" +
            "Phir screen band karke door se bolo: Priyam, torch on karo / " +
            "Priyam, mummy ko call lagao.",
            color = TextMain, fontSize = 12.sp)
        Text("Lock me call, torch, alarm, time, battery jaise kaam seedha honge. " +
            "WhatsApp kholna jaisa screen wala kaam unlock maangega — Priyam yaad " +
            "rakh legi aur unlock hote hi kar degi. Lock/PIN bypass kabhi nahi hoga.",
            color = TextDim, fontSize = 11.sp)
    }
}
