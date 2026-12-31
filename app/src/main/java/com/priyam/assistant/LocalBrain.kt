package com.priyam.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * FAST LOCAL OFFLINE ENGINE — bina API key/credit ke Hinglish+English commands samajhta hai.
 * Jo local se na ho, wo on-device model (phone storage) ko jaayega — Part 2 inference.
 * Sensitive kaam (message bhejna, call) confirmation maangta hai — security-fix layer.
 */
object CommandEngine {

    fun handle(ctx: Context, raw: String) {
        Prefs.init(ctx)
        val command = raw.trim()
        if (command.isBlank()) return
        AppState.lastHeard.value = command
        val lower = command.lowercase()

        // Confirmation jawab
        if (PendingConfirm.label != null) {
            when {
                lower in listOf("haan", "ha", "yes", "confirm", "kar do", "kardo", "ok", "theek hai", "bhej do") -> {
                    val label = PendingConfirm.label
                    val result = PendingConfirm.confirm() ?: "Kuch pending nahi tha sir"
                    Speaker.speak(ctx, result)
                    Prefs.audit(ctx, command, "CONFIRM: $label", result)
                    return
                }
                lower in listOf("nahi", "no", "cancel", "mat karo", "ruk jao", "stop") -> {
                    val label = PendingConfirm.label
                    PendingConfirm.clear()
                    Speaker.speak(ctx, "Theek hai sir, cancel kar diya.")
                    Prefs.audit(ctx, command, "CANCEL: $label", "cancelled")
                    return
                }
            }
        }

        if (Prefs.killSwitch && !lower.contains("start") && !lower.contains("chalu")) {
            Speaker.speak(ctx, "Sir, Priyam paused hai. App me kill switch off karo.")
            Prefs.audit(ctx, command, "BLOCKED", "kill switch ON")
            return
        }

        // Multi-step: "aur phir / phir / and then" par todo, ek-ek chalao
        val parts = command.split(Regex("(?i)\\s+(aur phir|phir|and then|uske baad)\\s+"))
            .map { it.trim() }.filter { it.isNotBlank() }
        if (parts.size > 1) {
            AgentEngine.start(ctx, command, parts)
        } else {
            runSingle(ctx, command)
        }
    }

    private fun runParts(ctx: Context, parts: List<String>, i: Int) {
        if (i >= parts.size) { Speaker.speak(ctx, "Ho gaya sir, saare kaam done."); return }
        runSingle(ctx, parts[i])
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ runParts(ctx, parts, i + 1) }, 2200)
    }

    private fun say(ctx: Context, cmd: String, action: String, msg: String) {
        Speaker.speak(ctx, msg)
        Prefs.audit(ctx, cmd, action, msg)
    }

    private fun confirmOrRun(ctx: Context, cmd: String, label: String, run: () -> String) {
        if (Prefs.confirmSensitive) {
            PendingConfirm.set(label) { run() }
            Speaker.speak(ctx, "Sir, confirm karo: $label? Haan bolo to kar dunga.")
            Prefs.audit(ctx, cmd, "CONFIRMATION MAANGA", label)
        } else {
            val r = run(); say(ctx, cmd, label, r)
        }
    }

    private fun start(ctx: Context, intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent); true
    } catch (e: Exception) { false }

    fun runSingle(ctx: Context, command: String) {
        AppState.status.value = "Thinking"
        val c = command.lowercase().trim()
        val hands = PriyamAccessibilityService.instance

        fun done() { AppState.status.value = "Listening" }

        // ---- Blocked: OTP/PIN/payment ----
        if (Safety.isBlockedText(c) && (c.contains("daal") || c.contains("type") || c.contains("bata") ||
                c.contains("click") || c.contains("enter") || c.contains("pay"))) {
            say(ctx, command, "BLOCKED", "Sir, ye ek step phone ki security rok deti hai — OTP/PIN/payment aap khud daalo, baaki saara kaam main kar dunga.")
            done(); return
        }

        // ---- Agent controls ----
        if (c.contains("agent pause") || c == "task pause karo") {
            AgentEngine.pause(); done(); return
        }
        if (c.contains("agent resume") || c == "task resume karo" || c == "aage badho") {
            AgentEngine.resume(); done(); return
        }
        if (c.contains("agent cancel") || c == "task cancel karo") {
            AgentEngine.cancel(); done(); return
        }

        // ---- Image banao (voice se on-device generation) ----
        if ((c.contains("image banao") || c.contains("photo banao") ||
                c.contains("tasveer banao") || c.contains("image bana") ||
                c.contains("photo bana")) && c.length > 12) {
            val imgPrompt = command
                .replace(Regex("(?i).*(image|photo|tasveer) (banao|bana do|bana)\\s*"), "")
                .trim().ifBlank { command }
            val guard = ImagePromptGuard.blockedReason(imgPrompt)
            if (guard != null) { say(ctx, command, "IMAGE BLOCKED", guard); done(); return }
            if (!ImageEngine.isReady(ctx)) {
                say(ctx, command, "IMAGE MODEL NAHI",
                    "Sir, pehle Studio screen se image model download karo, 1.63 GB hai, Wi-Fi par. Phir image bana dungi.")
                done(); return
            }
            say(ctx, command, "IMAGE GEN", "Ji sir, image bana rahi hoon. Thoda time lagega, app khula rakho.")
            ImageEngine.generate(ctx,
                "$imgPrompt, realistic photo, highly detailed, sharp focus, professional lighting",
                "blurry, low quality, distorted, deformed",
                512, 512, 6, 1.5f, -1L) { bmp, err ->
                if (bmp != null) {
                    val saved = MediaStudio.saveImage(ctx, bmp)
                    Speaker.speak(ctx, if (saved != null)
                        "Ho gaya sir, image gallery me save kar di hai."
                        else "Image ban gayi sir, par gallery me save nahi hui.")
                } else Speaker.speak(ctx, err ?: "Sir, image nahi ban payi.")
            }
            done(); return
        }

        // ---- Kill / pause / resume ----
        if (c.contains("band ho ja") || c.contains("pause") || c.contains("ruk ja") || c == "stop") {
            Prefs.killSwitch = true; Speaker.stop(); LocalLLM.unload(ctx)
            say(ctx, command, "KILL SWITCH ON", "Theek hai sir, main ruk gaya. App se resume karna.")
            AppState.status.value = "Paused"; return
        }
        if (c.contains("chalu") || c.contains("resume") || c.contains("start ho")) {
            Prefs.killSwitch = false
            say(ctx, command, "RESUME", "Ji sir, main wapas ready hoon."); done(); return
        }

        // ---- LEARNING: yaad rakho / bhool jao / correction / routine / code ----
        if (c.contains("yaad rakho") || c.startsWith("yaad kar")) {
            val fact = command.replace(Regex("(?i).*yaad (rakho|kar lo|kar)\\s*(ki)?\\s*"), "").trim()
            val saved = MemoryStore.add(ctx, "fact", fact)
            say(ctx, command, "LEARN",
                when {
                    Prefs.privateMode -> "Sir, private mode on hai, isliye yaad nahi rakha."
                    !Prefs.learningOn -> "Sir, learning off hai. App me on karo to yaad rakhunga."
                    saved != null -> "Yaad rakh liya sir: $fact"
                    else -> "Sir, ye pehle se yaad hai."
                })
            done(); return
        }
        if (c.contains("bhool jao") || c.contains("bhul jao")) {
            val q = command.replace(Regex("(?i).*bhool jao\\s*|.*bhul jao\\s*"), "").trim()
            val n = if (q.isBlank()) 0 else MemoryStore.forgetMatching(ctx, q)
            say(ctx, command, "FORGET", if (n > 0) "Bhool gaya sir, $n baat delete kar di."
                else "Sir, aisi koi yaad mili nahi.")
            done(); return
        }
        if (c.startsWith("galat") || c.contains("sahi ye hai") || c.contains("correction")) {
            val fact = command.replace(Regex("(?i)^galat[, ]*|sahi ye hai\\s*"), "").trim()
            MemoryStore.add(ctx, "correction", fact)
            say(ctx, command, "CORRECTION", "Samajh gaya sir, sahi baat yaad rakh li: $fact")
            done(); return
        }
        if (c.contains("kya yaad hai") || c.contains("meri yaadein") || c.contains("kya kya yaad")) {
            val items = MemoryStore.all(ctx).take(8)
            say(ctx, command, "RECALL",
                if (items.isEmpty()) "Sir, abhi kuch yaad nahi rakha. Bolo: yaad rakho..."
                else "Sir, mujhe yaad hai: " + items.joinToString(". ") { it.text })
            done(); return
        }
        if (c.contains("routine banao") || c.contains("routine save")) {
            // Format: routine banao <naam>: <step1> aur phir <step2>
            val body = command.replace(Regex("(?i).*routine (banao|save karo|save)\\s*"), "")
            val name = body.substringBefore(":").trim()
            val steps = body.substringAfter(":", "").trim()
            if (name.isNotBlank() && steps.isNotBlank()) {
                MemoryStore.saveRoutine(ctx, name, steps)
                say(ctx, command, "ROUTINE SAVE", "Routine '$name' save ho gaya sir. Bolna: $name chalao.")
            } else say(ctx, command, "ROUTINE SAVE",
                "Sir, aise bolo: routine banao subah: torch on karo aur phir WhatsApp kholo")
            done(); return
        }
        // Routine trigger: "<naam> chalao"
        val routineHit = MemoryStore.routines(ctx).entries.firstOrNull { (name, _) ->
            c == name || c == "$name chalao" || c == "$name start karo" || c == "routine $name"
        }
        if (routineHit != null) {
            say(ctx, command, "ROUTINE RUN", "Ji sir, '${routineHit.key}' routine chala raha hoon.")
            handle(ctx, routineHit.value)
            done(); return
        }
        if (c.contains("code banao") || c.contains("code likho") || c.contains("program banao")) {
            val task = command.replace(Regex("(?i).*?(code banao|code likho|program banao)\\s*"), "").trim()
            val lang = when {
                c.contains("python") -> "Python"; c.contains("kotlin") -> "Kotlin"
                c.contains("java") -> "Java"; c.contains("html") -> "HTML"
                c.contains("javascript") || c.contains(" js") -> "JavaScript"
                else -> "Python"
            }
            if (BrainRouter.anyBrainReady(ctx)) {
                Speaker.speak(ctx, "Ji sir, $lang code bana raha hoon.")
                BrainRouter.code(ctx, lang, task.ifBlank { command }) { code ->
                    if (code == null) say(ctx, command, "CODE", "Sir, code nahi ban paya, phir try karo.")
                    else {
                        val saved = CodeStudio.saveCode(ctx, lang, code)
                        say(ctx, command, "CODE $lang",
                            "Code ban gaya sir" + (saved?.let { ", save kar diya: $it. App ke Code Studio me dekho." } ?: "."))
                        Prefs.sp(ctx).edit().putString("last_code", code).apply()
                    }
                    done()
                }
            } else {
                say(ctx, command, "CODE",
                    "Sir, code ke liye pehle Model Manager se Smart model download karo ya Cloud API on karo. " +
                    "Tab tak app ke Code Studio me ready templates milenge.")
                done()
            }
            return
        }

        // ---- Time / date / battery ----
        if (c.contains("time") || c.contains("samay") || c.contains("kitne baje")) {
            val t = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Calendar.getInstance().time)
            say(ctx, command, "TIME", "Sir, abhi $t baje hain."); done(); return
        }
        if (c.contains("date") || c.contains("tarikh") || c.contains("aaj kya din")) {
            val d = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("hi", "IN")).format(Calendar.getInstance().time)
            say(ctx, command, "DATE", "Sir, aaj $d hai."); done(); return
        }
        if (c.contains("battery")) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            say(ctx, command, "BATTERY", "Sir, battery $level percent hai."); done(); return
        }

        // ---- Torch ----
        if (c.contains("torch") || c.contains("flashlight") || c.contains("flash light")) {
            val on = !(c.contains("band") || c.contains("off"))
            val ok = setTorch(ctx, on)
            say(ctx, command, "TORCH ${if (on) "ON" else "OFF"}",
                if (ok) "Ji sir, torch ${if (on) "on" else "band"} kar di." else "Sir, torch nahi chali.")
            done(); return
        }

        // ---- Volume ----
        if (c.contains("volume") || c.contains("awaaz") || c.contains("awaz")) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            when {
                c.contains("mute") || c.contains("band") || c.contains("silent") ->
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                c.contains("kam") || c.contains("down") || c.contains("ghata") ->
                    repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                else ->
                    repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }
            }
            say(ctx, command, "VOLUME", "Ji sir, volume adjust kar diya."); done(); return
        }

        // ---- Navigation gestures ----
        when {
            c == "back" || c.contains("wapas jao") || c.contains("peeche jao") -> {
                hands?.pressBack(); say(ctx, command, "BACK", "Ji sir."); done(); return
            }
            c.contains("home") && (c.contains("jao") || c.contains("screen") || c == "home") -> {
                hands?.pressHome(); say(ctx, command, "HOME", "Ji sir, home screen."); done(); return
            }
            c.contains("recent") -> {
                hands?.pressRecents(); say(ctx, command, "RECENTS", "Ji sir, recent apps."); done(); return
            }
            c.contains("notification") && (c.contains("khol") || c.contains("dikha") || c.contains("shade") || c.contains("panel")) -> {
                hands?.openNotifications(); say(ctx, command, "NOTIFICATIONS", "Ji sir."); done(); return
            }
            c.contains("screenshot") -> {
                val ok = hands?.takeScreenshot() ?: false
                say(ctx, command, "SCREENSHOT", if (ok) "Ji sir, screenshot le liya." else "Sir, screenshot ke liye Accessibility on chahiye.")
                done(); return
            }
            c.contains("scroll") || c.contains("neeche karo") || c.contains("upar karo") -> {
                val dir = if (c.contains("up") || c.contains("upar")) "up" else "down"
                hands?.scroll(dir); say(ctx, command, "SCROLL $dir", "Ji sir."); done(); return
            }
        }

        // ---- Read screen / notifications aloud ----
        if ((c.contains("screen") && (c.contains("padh") || c.contains("read") || c.contains("bata"))) ||
            c.contains("kya dikh raha")) {
            val texts = hands?.readScreenText(25) ?: emptyList()
            if (texts.isEmpty()) say(ctx, command, "READ SCREEN", "Sir, screen padh nahi paya. Accessibility on hai?")
            else say(ctx, command, "READ SCREEN", "Sir, screen par hai: " + texts.take(12).joinToString(", "))
            done(); return
        }
        if (c.contains("notification") && (c.contains("padh") || c.contains("bata") || c.contains("read") || c.contains("sunao"))) {
            val list = PriyamNotificationListener.recent.take(5)
            if (list.isEmpty()) say(ctx, command, "READ NOTIF", "Sir, abhi koi naya notification nahi hai.")
            else say(ctx, command, "READ NOTIF", "Sir, " + list.joinToString(". ") { "${it.title}: ${it.text}" })
            done(); return
        }

        // ---- Click text / type text ----
        if (c.startsWith("click") || c.contains("par click") || c.contains("button dabao")) {
            val target = command.replace(Regex("(?i)click( karo)?|par click( karo)?|button dabao"), "").trim()
            val ok = hands?.clickByText(target) ?: false
            say(ctx, command, "CLICK $target", if (ok) "Ji sir, '$target' click kar diya." else "Sir, '$target' screen par nahi mila.")
            done(); return
        }
        if (c.startsWith("type") || c.startsWith("likho") || c.contains("type karo")) {
            val text = command.replace(Regex("(?i)^type( karo)?\\s*|^likho\\s*|type karo\\s*"), "").trim()
            val ok = hands?.typeIntoField("", text) ?: false
            say(ctx, command, "TYPE", if (ok) "Ji sir, likh diya." else "Sir, type karne ki jagah nahi mili.")
            done(); return
        }

        // ---- Alarm / timer ----
        if (c.contains("alarm")) {
            val m = Regex("(\\d{1,2})\\s*[:.]?\\s*(\\d{2})?\\s*(am|pm|baje)?").find(c)
            var hour = m?.groupValues?.get(1)?.toIntOrNull() ?: 7
            val min = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
            if (c.contains("pm") && hour < 12) hour += 12
            if (c.contains("shaam") && hour < 12) hour += 12
            val ok = start(ctx, Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour); putExtra(AlarmClock.EXTRA_MINUTES, min)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            })
            say(ctx, command, "ALARM", if (ok) "Ji sir, $hour:$min ka alarm set karne khol diya." else "Sir, alarm app nahi khula.")
            done(); return
        }
        if (c.contains("timer")) {
            val mins = Regex("(\\d+)").find(c)?.groupValues?.get(1)?.toIntOrNull() ?: 5
            val secs = if (c.contains("second")) mins else mins * 60
            val ok = start(ctx, Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, secs); putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            })
            say(ctx, command, "TIMER", if (ok) "Ji sir, timer laga diya." else "Sir, timer nahi laga.")
            done(); return
        }

        // ---- Camera ----
        if (c.contains("camera") || c.contains("photo kheecho") || c.contains("photo khicho") || c.contains("selfie")) {
            val ok = start(ctx, Intent(MediaStore.ACTION_IMAGE_CAPTURE))
            say(ctx, command, "CAMERA", if (ok) "Ji sir, camera khol diya." else "Sir, camera nahi khula.")
            done(); return
        }

        // ---- WhatsApp message (sensitive -> confirmation) ----
        if (c.contains("whatsapp") && (c.contains("bhej") || c.contains("bolo") || c.contains("message") || c.contains("likh"))) {
            val msg = extractMessage(command)
            confirmOrRun(ctx, command, "WhatsApp par message bhejna: \"$msg\"") {
                val ok = start(ctx, Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; setPackage("com.whatsapp")
                    putExtra(Intent.EXTRA_TEXT, msg)
                })
                if (ok) "Ji sir, WhatsApp khul gaya, contact chun kar send dabao. Security ke liye final send aapke haath me hai."
                else "Sir, WhatsApp nahi khula."
            }
            done(); return
        }

        // ---- SMS (sensitive) ----
        if (c.contains("sms") || c.contains("message bhej")) {
            val number = Regex("[+\\d][\\d\\s-]{7,}\\d").find(command)?.value?.replace(" ", "")
            val msg = extractMessage(command)
            confirmOrRun(ctx, command, "SMS bhejna ${number ?: ""}: \"$msg\"") {
                val uri = Uri.parse("smsto:${number ?: ""}")
                val ok = start(ctx, Intent(Intent.ACTION_SENDTO, uri).putExtra("sms_body", msg))
                if (ok) "Ji sir, SMS app khul gaya, send dabao." else "Sir, SMS app nahi khula."
            }
            done(); return
        }

        // ---- Call kaato ----
        if (c.contains("call kaato") || c.contains("call kat") ||
            c.contains("phone kaato") || c == "kaat do") {
            say(ctx, command, "CALL END", CallHelper.endCall(ctx))
            done(); return
        }

        // ---- Call choice (ek se zyada contact mile the) ----
        if (CallHelper.pendingChoices.isNotEmpty()) {
            val idx = when {
                c.contains("pehla") || c.contains("pahla") || c.contains("first") ||
                    c.trim() == "1" || c.contains("ek wala") -> 0
                c.contains("dusra") || c.contains("doosra") || c.contains("second") ||
                    c.trim() == "2" -> 1
                c.contains("teesra") || c.contains("third") || c.trim() == "3" -> 2
                else -> CallHelper.pendingChoices.indexOfFirst {
                    c.contains(it.name.lowercase().split(" ").first())
                }
            }
            if (idx >= 0 && idx < CallHelper.pendingChoices.size) {
                val chosen = CallHelper.pendingChoices[idx]
                CallHelper.pendingChoices = emptyList()
                confirmCall(ctx, command, chosen.name, chosen.number)
                done(); return
            }
            if (c.contains("cancel") || c.contains("nahi")) {
                CallHelper.pendingChoices = emptyList()
                say(ctx, command, "CALL CANCEL", "Theek hai sir, call nahi lagayi.")
                done(); return
            }
        }

        // ---- Call lagao (lock/screen-off se bhi, official Telecom route) ----
        if (c.contains("call") || c.contains("phone karo") || c.contains("phone lagao")) {
            val spokenNumber = CallHelper.parseSpokenNumber(command)
            val name = command
                .replace(Regex("(?i)priyam|call( karo| lagao| kar do)?|phone (karo|lagao)|ko|par|lagao|karo"), "")
                .replace(Regex("[+\\d][\\d\\s-]{7,}\\d"), "")
                .trim()
            when {
                spokenNumber != null ->
                    confirmCall(ctx, command, "Number $spokenNumber", spokenNumber)
                name.isBlank() ->
                    say(ctx, command, "CALL", "Sir, kisko call lagau? Naam ya number bolo.")
                else -> {
                    val matches = CallHelper.findContacts(ctx, name)
                    when {
                        matches.isEmpty() -> say(ctx, command, "CALL",
                            "Sir, '$name' contacts me nahi mila. Number bolo to seedha laga dungi, " +
                            "ya contacts permission check karo.")
                        matches.size == 1 ->
                            confirmCall(ctx, command, matches[0].name, matches[0].number)
                        else -> {
                            CallHelper.pendingChoices = matches
                            val listText = matches.mapIndexed { i, m ->
                                val ord = listOf("Pehla", "Dusra", "Teesra", "Chautha", "Paanchva")[i]
                                "$ord ${m.name}, number ke aakhri ank ${m.number.filter { it.isDigit() }.takeLast(4)}"
                            }.joinToString(". ")
                            say(ctx, command, "CALL CHOICE",
                                "Sir, ${matches.size} naam mile. $listText. Kaunsa wala? Pehla ya dusra bolo.")
                        }
                    }
                }
            }
            done(); return
        }

        // ---- YouTube search ----
        if (c.contains("youtube")) {
            val q = cleanQuery(command, listOf("youtube", "par", "me", "search", "karo", "chalao", "play", "khol", "kholo", "video"))
            val ok = start(ctx, Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube"); putExtra(SearchManager.QUERY, q)
            }) || start(ctx, Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))))
            say(ctx, command, "YOUTUBE $q", if (ok) "Ji sir, YouTube par '$q' search kar diya." else "Sir, YouTube nahi khula.")
            done(); return
        }

        // ---- Maps ----
        if (c.contains("map") || c.contains("rasta") || c.contains("directions") || c.contains("location")) {
            val q = cleanQuery(command, listOf("map", "maps", "par", "me", "rasta", "dikhao", "directions", "location", "khol", "kholo", "search", "karo", "ka"))
            val ok = start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + URLEncoder.encode(q, "UTF-8"))))
            say(ctx, command, "MAPS $q", if (ok) "Ji sir, Maps me '$q' khol diya." else "Sir, Maps nahi khula.")
            done(); return
        }

        // ---- Web search ----
        if (c.contains("search") || c.contains("google") || c.contains("dhundho") || c.contains("dhoondho")) {
            val q = cleanQuery(command, listOf("search", "karo", "google", "par", "me", "dhundho", "dhoondho"))
            val ok = start(ctx, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)) ||
                start(ctx, Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8"))))
            say(ctx, command, "SEARCH $q", if (ok) "Ji sir, '$q' search kar diya." else "Sir, search nahi hua.")
            done(); return
        }

        // ---- Settings screens ----
        val settingsMap = listOf(
            "wifi" to Settings.ACTION_WIFI_SETTINGS, "wi-fi" to Settings.ACTION_WIFI_SETTINGS,
            "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "display" to Settings.ACTION_DISPLAY_SETTINGS,
            "sound" to Settings.ACTION_SOUND_SETTINGS,
            "battery setting" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
            "apps" to Settings.ACTION_APPLICATION_SETTINGS,
            "location setting" to Settings.ACTION_LOCATION_SOURCE_SETTINGS
        )
        for ((k, action) in settingsMap) {
            if (c.contains(k) && (c.contains("khol") || c.contains("setting") || c.contains("on") || c.contains("off"))) {
                val ok = start(ctx, Intent(action))
                say(ctx, command, "SETTINGS $k", if (ok) "Ji sir, $k settings khol di. On/off aap karo, ye security rule hai." else "Sir, settings nahi khuli.")
                done(); return
            }
        }
        if (c.contains("setting")) {
            val ok = start(ctx, Intent(Settings.ACTION_SETTINGS))
            say(ctx, command, "SETTINGS", if (ok) "Ji sir, settings khol di." else "Sir, settings nahi khuli.")
            done(); return
        }

        // ---- Open app by name ----
        if (c.contains("khol") || c.contains("open") || c.contains("chalao") || c.contains("launch") || c.contains("start karo")) {
            val appName = cleanQuery(command, listOf("khol", "kholo", "open", "karo", "chalao", "launch", "start", "app"))
            val pkg = findAppPackage(ctx, appName)
            if (pkg != null) {
                AppState.status.value = "Working"
                val ok = hands?.openApp(pkg) ?: start(ctx,
                    ctx.packageManager.getLaunchIntentForPackage(pkg) ?: Intent())
                say(ctx, command, "OPEN $appName ($pkg)", if (ok) "Ji sir, $appName khol diya." else "Sir, $appName nahi khula.")
                done(); return
            }
            // app nahi mila to neeche on-device model fallback
        }

        // ---- Greetings / identity ----
        if (c.contains("kaise ho") || c.contains("kya haal")) {
            say(ctx, command, "CHAT", "Main badhiya hoon sir, aap batao, kya kaam karun?"); done(); return
        }
        if (c.contains("tum kaun") || c.contains("tumhara naam") || c.contains("who are you")) {
            say(ctx, command, "CHAT", "Sir, main Priyam AI hoon, aapka Jarvis. Priyam, Shree ya Jarvis bolkar bula sakte ho.")
            done(); return
        }
        if (c.contains("kya kar sakte") || c.contains("help") || c.contains("madad")) {
            say(ctx, command, "HELP", "Sir, main app khol sakta hoon, call/message ki taiyari, torch, volume, screenshot, scroll, screen padhna, search, alarm, camera — sab voice se. Bolkar dekho: WhatsApp kholo.")
            done(); return
        }

        // ---- On-device model fallback (phone storage, koi cloud nahi) ----
        if (BrainRouter.anyBrainReady(ctx)) {
            AppState.status.value = "Thinking"
            Speaker.speak(ctx, "Ji sir, soch raha hoon.")
            BrainRouter.plan(ctx, command) { plan ->
                if (plan != null) {
                    AppState.status.value = "Working"
                    TaskExecutor.run(ctx, plan) { ok, log ->
                        Speaker.speak(ctx, if (ok) "Ho gaya sir." else "Sir, kuch step nahi ho paya.")
                        Prefs.audit(ctx, command, "LOCAL MODEL PLAN", log.joinToString("; "))
                        done()
                    }
                } else {
                    BrainRouter.chat(ctx, command) { ans ->
                        say(ctx, command, "LOCAL MODEL", ans ?: "Sorry sir, samajh nahi paaya.")
                        done()
                    }
                }
            }
            return
        }
        say(ctx, command, "UNKNOWN",
            "Sir, ye advance sawal hai. Model Manager se Smart model download karo, ya Cloud API section me apni key daal kar cloud on karo. Phone tasks ke liye bolo: help.")
        done()
    }

    // ---------- helpers ----------
    private fun setTorch(ctx: Context, on: Boolean): Boolean = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it)
            .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        if (id == null) false else { cm.setTorchMode(id, on); true }
    } catch (e: Exception) { false }

    private fun extractMessage(command: String): String {
        val quoted = Regex("\"([^\"]+)\"|'([^']+)'").find(command)
        if (quoted != null) return quoted.groupValues[1].ifBlank { quoted.groupValues[2] }
        val idx = listOf("bolo", "bhejo", "likho", "message").map { command.lowercase().indexOf(it) }
            .filter { it >= 0 }.maxOrNull()
        return if (idx != null) command.substring(idx).replace(Regex("(?i)^(bolo|bhejo|likho|message)\\s*"), "").trim()
               .ifBlank { "Namaste" } else "Namaste"
    }

    private fun cleanQuery(command: String, stopWords: List<String>): String {
        var q = " ${command.lowercase()} "
        for (w in stopWords) q = q.replace(" $w ", " ")
        return q.trim().replace(Regex("\\s+"), " ").ifBlank { command }
    }

    private fun findAppPackage(ctx: Context, name: String): String? {
        if (name.isBlank()) return null
        val known = mapOf(
            "whatsapp" to "com.whatsapp", "instagram" to "com.instagram.android",
            "youtube" to "com.google.android.youtube", "chrome" to "com.android.chrome",
            "gmail" to "com.google.android.gm", "maps" to "com.google.android.apps.maps",
            "spotify" to "com.spotify.music", "telegram" to "org.telegram.messenger",
            "facebook" to "com.facebook.katana", "twitter" to "com.twitter.android",
            "x" to "com.twitter.android", "gallery" to "com.google.android.apps.photos",
            "photos" to "com.google.android.apps.photos", "camera" to "com.android.camera",
            "settings" to "com.android.settings", "phone" to "com.android.dialer",
            "clock" to "com.google.android.deskclock", "calculator" to "com.google.android.calculator"
        )
        known[name.lowercase()]?.let { if (ctx.packageManager.getLaunchIntentForPackage(it) != null) return it }
        // Installed apps me naam se dhundho
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        val target = name.lowercase()
        val exact = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == target }
        if (exact != null) return exact.activityInfo.packageName
        val partial = apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(target) }
        return partial?.activityInfo?.packageName
    }

    /** Call confirmation: mode ke hisaab se poochho; emergency/international hamesha poochho. */
    private fun confirmCall(ctx: Context, command: String, name: String, number: String) {
        val mustConfirm = CallHelper.isEmergency(number) ||
            CallHelper.isInternationalOrPremium(number)
        if (mustConfirm || Prefs.confirmSensitive) {
            val label = when {
                CallHelper.isEmergency(number) ->
                    "Sir, ye emergency number hai: $name. Pakka call lagau?"
                CallHelper.isInternationalOrPremium(number) ->
                    "Sir, ye bahar ka/premium number lagta hai: $name. Paise lag sakte hain. Pakka call lagau?"
                else -> "$name ko call lagau sir? Number ke aakhri ank " +
                    number.filter { it.isDigit() }.takeLast(4)
            }
            PendingConfirm.set(label) { CallHelper.placeCall(ctx, name, number) }
            Speaker.speak(ctx, "$label Haan bolo to laga dungi.")
            Prefs.audit(ctx, command, "CALL CONFIRMATION MAANGA", "$name $number")
        } else {
            say(ctx, command, "CALL", CallHelper.placeCall(ctx, name, number))
        }
    }

    private fun lookupContact(ctx: Context, name: String): String? {
        if (name.isBlank()) return null
        return try {
            val cursor = ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$name%"), null)
            cursor?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) { null }
    }
}
