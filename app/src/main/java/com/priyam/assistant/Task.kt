package com.priyam.assistant

/**
 * YE SABSE IMPORTANT FILE HAI.
 *
 * Jab aap apna AI connect karoge, wo "dimaag" (brain) banega.
 * Dimaag user ki baat sunega aur isi Task format me jawab dega.
 * Hands (PriyamAccessibilityService) sirf ye format samajhta hai -
 * isliye koi bhi AI brain ho, use bas yehi JSON jaisa structure
 * return karna hoga, aur Priyam KISI BHI app me wo kaam kar dega.
 *
 * Action types:
 *  OPEN_APP      -> target = package name (e.g. "com.whatsapp")
 *  CLICK_TEXT    -> target = screen par jo text/label dikh raha hai use click karo
 *  TYPE_TEXT     -> target = field ka label/hint, value = kya type karna hai
 *  SCROLL        -> target = "up" / "down"
 *  BACK          -> wapas jao
 *  HOME          -> home screen
 *  SPEAK         -> value ko awaaz me bolo (koi screen action nahi)
 *  WAIT          -> value = milliseconds, agli app ke load hone ka wait
 */
data class Task(
    val action: ActionType,
    val target: String? = null,
    val value: String? = null,
    val stepDescription: String = ""  // user ko bolne ke liye: "WhatsApp khol raha hoon"
)

enum class ActionType {
    OPEN_APP, CLICK_TEXT, TYPE_TEXT, SCROLL, BACK, HOME, SPEAK, WAIT
}

/**
 * Ek poora user-command (e.g. "Riya ko WhatsApp pe bolo main 10 min me aa raha hoon")
 * AI brain isko tod kar Task ki list banayega - ek chain of steps.
 */
data class TaskPlan(
    val originalCommand: String,
    val steps: List<Task>
)
