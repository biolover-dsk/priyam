package com.priyam.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * AI brain ek TaskPlan deta hai (steps ki list).
 * Ye class un steps ko ek-ek karke, thoda wait karke chalati hai -
 * kyunki app khulne me ya screen load hone me time lagta hai,
 * turant agla click karne se fail ho sakta hai.
 */
object TaskExecutor {

    fun run(context: Context, plan: TaskPlan, onDone: (success: Boolean, log: List<String>) -> Unit) {
        val hands = PriyamAccessibilityService.instance
        if (hands == null) {
            Speaker.speak(context, "Sir, pehle Accessibility permission on karo settings me.")
            onDone(false, listOf("Accessibility service not connected"))
            return
        }

        val log = mutableListOf<String>()
        val handler = Handler(Looper.getMainLooper())
        var index = 0

        fun runNext() {
            if (index >= plan.steps.size) {
                onDone(true, log)
                return
            }
            val step = plan.steps[index]
            if (step.stepDescription.isNotBlank()) {
                Speaker.speak(context, step.stepDescription)
            }

            val delayBeforeNext = when (step.action) {
                ActionType.OPEN_APP -> {
                    val ok = hands.openApp(step.target ?: "")
                    log.add("OPEN_APP ${step.target} -> $ok")
                    1500L // app ko load hone ka time
                }
                ActionType.CLICK_TEXT -> {
                    val ok = hands.clickByText(step.target ?: "")
                    log.add("CLICK_TEXT '${step.target}' -> $ok")
                    800L
                }
                ActionType.TYPE_TEXT -> {
                    val ok = hands.typeIntoField(step.target ?: "", step.value ?: "")
                    log.add("TYPE_TEXT '${step.target}'='${step.value}' -> $ok")
                    500L
                }
                ActionType.SCROLL -> {
                    hands.scroll(step.target ?: "down")
                    log.add("SCROLL ${step.target}")
                    500L
                }
                ActionType.BACK -> {
                    hands.pressBack(); log.add("BACK"); 500L
                }
                ActionType.HOME -> {
                    hands.pressHome(); log.add("HOME"); 500L
                }
                ActionType.SPEAK -> {
                    log.add("SPEAK '${step.value}'"); 300L
                }
                ActionType.WAIT -> {
                    (step.value?.toLongOrNull() ?: 1000L)
                }
            }

            index++
            handler.postDelayed({ runNext() }, delayBeforeNext)
        }

        runNext()
    }
}
