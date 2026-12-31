package com.priyam.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper

/** TaskPlan ke steps ek-ek karke chalata hai; kill switch + blocked check har step par. */
object TaskExecutor {

    fun run(context: Context, plan: TaskPlan, onDone: (Boolean, List<String>) -> Unit) {
        Prefs.init(context)
        if (Prefs.killSwitch) {
            Speaker.speak(context, "Sir, Priyam paused hai. Kill switch off karo pehle.")
            onDone(false, listOf("Kill switch ON")); return
        }
        val hands = PriyamAccessibilityService.instance
        val log = mutableListOf<String>()
        val handler = Handler(Looper.getMainLooper())
        var index = 0
        var allOk = true

        fun runNext() {
            if (index >= plan.steps.size) { onDone(allOk, log); return }
            if (Prefs.killSwitch) { log.add("STOPPED by kill switch"); onDone(false, log); return }
            val step = plan.steps[index]
            if (step.stepDescription.isNotBlank()) Speaker.speak(context, step.stepDescription)

            fun needHands(): Boolean {
                if (hands == null) {
                    Speaker.speak(context, "Sir, pehle Accessibility permission on karo.")
                    log.add("Accessibility OFF"); allOk = false
                }
                return hands != null
            }

            val delay = when (step.action) {
                ActionType.OPEN_APP -> {
                    val ok = hands?.openApp(step.target ?: "") ?: run {
                        // Accessibility off ho to bhi intent se app khul sakta hai
                        val i = context.packageManager.getLaunchIntentForPackage(step.target ?: "")
                        if (i != null) { i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(i); true } else false
                    }
                    if (!ok) allOk = false
                    log.add("OPEN_APP ${step.target} -> $ok"); 1600L
                }
                ActionType.CLICK_TEXT -> {
                    val ok = if (needHands()) hands!!.clickByText(step.target ?: "") else false
                    if (!ok) allOk = false
                    log.add("CLICK '${step.target}' -> $ok"); 900L
                }
                ActionType.TYPE_TEXT -> {
                    val ok = if (needHands()) hands!!.typeIntoField(step.target ?: "", step.value ?: "") else false
                    if (!ok) allOk = false
                    log.add("TYPE '${step.value}' -> $ok"); 600L
                }
                ActionType.SCROLL -> { val ok = hands?.scroll(step.target ?: "down") ?: false; log.add("SCROLL ${step.target} -> $ok"); 600L }
                ActionType.BACK -> { hands?.pressBack(); log.add("BACK"); 500L }
                ActionType.HOME -> { hands?.pressHome(); log.add("HOME"); 500L }
                ActionType.RECENTS -> { hands?.pressRecents(); log.add("RECENTS"); 600L }
                ActionType.NOTIFICATIONS -> { hands?.openNotifications(); log.add("NOTIFICATIONS"); 600L }
                ActionType.SCREENSHOT -> { val ok = hands?.takeScreenshot() ?: false; log.add("SCREENSHOT -> $ok"); 800L }
                ActionType.SPEAK -> { Speaker.speak(context, step.value ?: ""); log.add("SPEAK"); 400L }
                ActionType.WAIT -> step.value?.toLongOrNull() ?: 1000L
            }
            index++
            handler.postDelayed({ runNext() }, delay)
        }
        runNext()
    }
}
