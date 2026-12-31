package com.priyam.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf

/**
 * AGENT MODE — Muse ki tarah kaam karne ka tareeka, phone ke andar:
 * Samjho -> Plan banao -> Step chalao (tools se) -> Verify karo -> Fail ho to
 * dusre tareeke se retry -> Hinglish me progress -> Final report.
 * Bina verify kiye success ka daava nahi karta jahan check possible ho.
 *
 * Tools registry: open app, click/type/scroll/back/home/recents/screenshot,
 * read screen, read notifications, web/YouTube/Maps search, call/SMS/WhatsApp
 * intents, files/code save, memory save/recall/forget, image/video studio,
 * alarm/timer/torch/volume/settings, auto-reply — sab CommandEngine ke through.
 *
 * Sach: Priyam phone-only hai (~2 GB on-device model, koi cloud nahi), isliye
 * bahut lambe coding/research/build kaam cloud Muse se kamzor/slow honge.
 * Phone tasks, memory, coding help, app control uski taakat hai.
 */
object AgentEngine {
    val status = mutableStateOf("Idle") // Idle/Running/Paused/Done/Failed/Cancelled
    val progress = mutableStateOf("")
    val queueText = mutableStateOf<List<String>>(emptyList())

    private var steps: List<String> = emptyList()
    private var index = 0
    private var ctxRef: Context? = null
    private var originalTask = ""
    private val results = mutableListOf<String>()
    private val handler = Handler(Looper.getMainLooper())

    fun start(ctx: Context, task: String, parts: List<String>) {
        ctxRef = ctx.applicationContext
        originalTask = task
        steps = parts
        index = 0
        results.clear()
        status.value = "Running"
        queueText.value = parts.mapIndexed { i, p -> "${i + 1}. $p" }
        Speaker.speak(ctx, "Ji sir, plan bana liya: ${parts.size} step. Ek-ek karke karta hoon.")
        Prefs.audit(ctx, task, "AGENT START", "${parts.size} steps: ${parts.joinToString(" -> ")}")
        handler.postDelayed({ runStep() }, 900)
    }

    fun pause() {
        if (status.value == "Running") {
            status.value = "Paused"
            ctxRef?.let { Speaker.speak(it, "Agent pause ho gaya sir. Resume bolo to aage badhunga.") }
        }
    }

    fun resume() {
        if (status.value == "Paused") {
            status.value = "Running"
            ctxRef?.let { Speaker.speak(it, "Ji sir, wapas shuru karta hoon.") }
            handler.postDelayed({ runStep() }, 600)
        }
    }

    fun cancel() {
        status.value = "Cancelled"
        progress.value = "Cancel ho gaya"
        ctxRef?.let {
            Speaker.speak(it, "Agent task cancel kar diya sir.")
            Prefs.audit(it, originalTask, "AGENT CANCEL", "step ${index + 1}/${steps.size} par roka")
        }
    }

    private fun runStep() {
        val ctx = ctxRef ?: return
        if (status.value != "Running") return
        if (Prefs.killSwitch) { status.value = "Paused"; return }
        if (index >= steps.size) { finish(ctx); return }

        val step = steps[index]
        progress.value = "Step ${index + 1}/${steps.size}: $step"
        Speaker.speak(ctx, "Step ${index + 1}: $step")

        val pkgBefore = PriyamAccessibilityService.instance?.currentPackage() ?: ""
        CommandEngine.runSingle(ctx, step)

        // Confirmation pending ho to ruk kar intezaar karo
        waitForConfirmation(ctx, 0) {
            handler.postDelayed({ verifyAndNext(ctx, step, pkgBefore, retried = false) }, 1800)
        }
    }

    private fun waitForConfirmation(ctx: Context, waitedMs: Long, then: () -> Unit) {
        if (status.value != "Running") return
        if (PendingConfirm.label == null || waitedMs > 60_000) { then(); return }
        progress.value = "Confirmation ka intezaar: ${PendingConfirm.label}"
        handler.postDelayed({ waitForConfirmation(ctx, waitedMs + 1000, then) }, 1000)
    }

    private fun verifyAndNext(ctx: Context, step: String, pkgBefore: String, retried: Boolean) {
        if (status.value != "Running") return
        val hands = PriyamAccessibilityService.instance
        val pkgAfter = hands?.currentPackage() ?: ""
        val screenText = hands?.readScreenText(10) ?: emptyList()

        val verified: Boolean? = when {
            step.lowercase().contains("khol") || step.lowercase().contains("open") ->
                pkgAfter.isNotBlank() && pkgAfter != pkgBefore || screenText.isNotEmpty()
            step.lowercase().contains("click") ->
                screenText.isNotEmpty()
            else -> null // is step ka pakka check possible nahi
        }

        if (verified == false && !retried) {
            // Alternate method: scroll karke phir try karo
            progress.value = "Step verify nahi hua, dusre tareeke se retry: $step"
            Speaker.speak(ctx, "Sir, ek baar aur dusre tareeke se try karta hoon.")
            hands?.scroll("down")
            handler.postDelayed({
                CommandEngine.runSingle(ctx, step)
                handler.postDelayed({ verifyAndNext(ctx, step, pkgBefore, retried = true) }, 1800)
            }, 800)
            return
        }

        val verdict = when (verified) {
            true -> "verified"
            false -> "verify nahi hua"
            null -> "check possible nahi tha"
        }
        results.add("Step ${index + 1} ($step): $verdict")
        Prefs.audit(ctx, originalTask, "AGENT STEP ${index + 1}", "$step -> $verdict")
        index++
        handler.postDelayed({ runStep() }, 700)
    }

    private fun finish(ctx: Context) {
        status.value = "Done"
        progress.value = "Poora ho gaya: ${results.size} step"
        val summary = results.joinToString(". ")
        Speaker.speak(ctx, "Ho gaya sir. ${results.size} step poore. $summary")
        Prefs.audit(ctx, originalTask, "AGENT DONE", summary)
        // Safal task ko routine bana kar save karo, ek phrase me replay ke liye
        MemoryStore.saveRoutine(ctx, "last task", steps.joinToString(" aur phir "))
    }
}
