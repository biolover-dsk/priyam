package com.priyam.assistant

/** Brain (local engine ya on-device model) command ko in steps me todta hai; executor chalata hai. */
data class Task(
    val action: ActionType,
    val target: String? = null,
    val value: String? = null,
    val stepDescription: String = ""
)

enum class ActionType {
    OPEN_APP, CLICK_TEXT, TYPE_TEXT, SCROLL, BACK, HOME, SPEAK, WAIT,
    RECENTS, NOTIFICATIONS, SCREENSHOT
}

data class TaskPlan(val originalCommand: String, val steps: List<Task>)
