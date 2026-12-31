package com.priyam.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * YE "HANDS" HAI.
 * Isme koi app-specific code nahi hai - ye kisi bhi app ki screen padh sakta hai
 * (WhatsApp, Instagram, Settings, kuch bhi) kyunki Android har app ka UI ek
 * "node tree" ki tarah expose karta hai. Hum bas us tree me ghoom kar
 * matching text/button dhoondte hain aur click/type kar dete hain.
 */
class PriyamAccessibilityService : AccessibilityService() {

    companion object {
        var instance: PriyamAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Speaker.speak(this, "Ji sir, main ready hoon.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Future: yaha se hum WhatsApp jaisi apps ke naye messages ko
        // real-time me screen se bhi pakad sakte hain agar notification
        // listener kaafi na ho.
    }

    override fun onInterrupt() {}

    // ---------- PUBLIC API: TaskExecutor ye functions call karega ----------

    fun openApp(packageName: String): Boolean {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
        return true
    }

    /** Screen par jo bhi text dikh raha hai (button, message, label) use dhoond kar click karta hai */
    fun clickByText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findNodeByText(root, text) ?: return false
        return clickNode(node)
    }

    /** Kisi input field me text type karta hai - field hint/label se dhoondta hai */
    fun typeIntoField(fieldHint: String, textToType: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var node = findEditableNodeNear(root, fieldHint)
        if (node == null) {
            // fallback: screen ka pehla editable field
            node = findFirstEditable(root)
        }
        node ?: return false

        val arguments = Bundle()
        arguments.putCharSequence(
            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType
        )
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    fun scroll(direction: String) {
        val root = rootInActiveWindow ?: return
        val scrollable = findScrollable(root) ?: return
        val action = if (direction == "down")
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        else
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        scrollable.performAction(action)
    }

    fun pressBack() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome() = performGlobalAction(GLOBAL_ACTION_HOME)

    /** Agar text-based click fail ho, coordinate par tap karne ka raw tareeka */
    fun tapAt(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()
        dispatchGesture(gesture, null, null)
    }

    // ---------- INTERNAL: tree search helpers ----------

    private fun findNodeByText(root: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val matches = root.findAccessibilityNodeInfosByText(text)
        if (matches.isNotEmpty()) {
            // clickable parent tak upar jao agar text node khud clickable nahi hai
            for (m in matches) {
                var n: AccessibilityNodeInfo? = m
                var depth = 0
                while (n != null && depth < 5) {
                    if (n.isClickable) return n
                    n = n.parent
                    depth++
                }
            }
            return matches[0]
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findEditableNodeNear(root: AccessibilityNodeInfo, hint: String): AccessibilityNodeInfo? {
        val labelMatches = root.findAccessibilityNodeInfosByText(hint)
        for (label in labelMatches) {
            if (label.isEditable) return label
            label.parent?.let { parent ->
                for (i in 0 until parent.childCount) {
                    val sibling = parent.getChild(i)
                    if (sibling != null && sibling.isEditable) return sibling
                }
            }
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findFirstEditable(child)
            if (result != null) return result
        }
        return null
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findScrollable(child)
            if (result != null) return result
        }
        return null
    }
}
