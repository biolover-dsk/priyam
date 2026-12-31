package com.priyam.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * "HANDS" — official Accessibility permission se kisi bhi app ki screen padhta,
 * click/type/scroll karta hai. Koi bypass nahi; user khud permission deta hai.
 * Security layer: OTP/PIN/payment jaise blocked text par click/type refuse karta hai.
 */
class PriyamAccessibilityService : AccessibilityService() {

    companion object { var instance: PriyamAccessibilityService? = null }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Prefs.init(this)
        Speaker.speak(this, "Ji sir, main ready hoon.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    fun openApp(packageName: String): Boolean {
        val i = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
        return true
    }

    fun clickByText(text: String): Boolean {
        if (Safety.isBlockedText(text)) return false
        val root = rootInActiveWindow ?: return false
        if (screenHasBlockedContent(root)) return false
        val node = findNodeByText(root, text) ?: return false
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        // gesture fallback: node ke center par tap
        val rect = android.graphics.Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0) { tapAt(rect.centerX().toFloat(), rect.centerY().toFloat()); return true }
        return false
    }

    fun typeIntoField(fieldHint: String, textToType: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (screenHasBlockedContent(root)) return false
        var node = if (fieldHint.isNotBlank()) findEditableNodeNear(root, fieldHint) else null
        if (node == null) node = findFocusedEditable(root)
        if (node == null) node = findFirstEditable(root)
        node ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType)
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scroll(direction: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findScrollable(root)
        if (scrollable != null) {
            val action = if (direction == "down") AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                         else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (scrollable.performAction(action)) return true
        }
        // swipe gesture fallback
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val y1 = dm.heightPixels * if (direction == "down") 0.75f else 0.25f
        val y2 = dm.heightPixels * if (direction == "down") 0.25f else 0.75f
        val path = Path().apply { moveTo(x, y1); lineTo(x, y2) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300)).build()
        return dispatchGesture(gesture, null, null)
    }

    fun pressBack() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications() = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun takeScreenshot(): Boolean =
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) else false

    fun tapAt(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100)).build()
        dispatchGesture(gesture, null, null)
    }

    /** Screen par dikh raha text ikattha karo (read-aloud ke liye). */
    fun readScreenText(limit: Int = 40): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<String>()
        collectText(root, out, limit)
        return out.distinct()
    }

    fun currentPackage(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    private fun screenHasBlockedContent(root: AccessibilityNodeInfo): Boolean {
        val texts = mutableListOf<String>()
        collectText(root, texts, 80)
        val joined = texts.joinToString(" ").lowercase()
        // Sirf tab block karo jab OTP/PIN/payment screen ke strong signals hon
        return listOf("enter otp", "otp daalo", "enter pin", "upi pin", "enter password",
            "confirm payment", "pay now", "transaction pin").any { joined.contains(it) }
    }

    private fun collectText(node: AccessibilityNodeInfo, out: MutableList<String>, limit: Int) {
        if (out.size >= limit) return
        val t = node.text?.toString()?.trim()
        if (!t.isNullOrBlank() && t.length > 1) out.add(t)
        val d = node.contentDescription?.toString()?.trim()
        if (!d.isNullOrBlank() && d.length > 1 && node.text.isNullOrBlank()) out.add(d)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, out, limit)
            if (out.size >= limit) return
        }
    }

    private fun findNodeByText(root: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val matches = root.findAccessibilityNodeInfosByText(text)
        if (matches.isNotEmpty()) {
            for (m in matches) {
                var n: AccessibilityNodeInfo? = m
                var depth = 0
                while (n != null && depth < 5) {
                    if (n.isClickable) return n
                    n = n.parent; depth++
                }
            }
            return matches[0]
        }
        // contentDescription match fallback
        return findByDescription(root, text.lowercase())
    }

    private fun findByDescription(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val d = node.contentDescription?.toString()?.lowercase()
        if (d != null && d.contains(text)) {
            var n: AccessibilityNodeInfo? = node; var depth = 0
            while (n != null && depth < 5) { if (n.isClickable) return n; n = n.parent; depth++ }
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val r = findByDescription(child, text)
            if (r != null) return r
        }
        return null
    }

    private fun findEditableNodeNear(root: AccessibilityNodeInfo, hint: String): AccessibilityNodeInfo? {
        for (label in root.findAccessibilityNodeInfosByText(hint)) {
            if (label.isEditable) return label
            label.parent?.let { parent ->
                for (i in 0 until parent.childCount) {
                    val s = parent.getChild(i)
                    if (s != null && s.isEditable) return s
                }
            }
        }
        return null
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val r = findFocusedEditable(child)
            if (r != null) return r
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val r = findFirstEditable(child)
            if (r != null) return r
        }
        return null
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val r = findScrollable(child)
            if (r != null) return r
        }
        return null
    }
}
