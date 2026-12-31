package com.priyam.assistant

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class NotifInfo(val app: String, val title: String, val text: String, val time: Long)

/**
 * Notification padhta hai + official RemoteInput reply action se auto-reply karta hai
 * (wahi tareeka jo Android khud notification se reply karne deta hai — koi bypass nahi).
 *
 * Security defaults: auto-reply OFF, contact allowlist khaali = kisi ko reply nahi,
 * Draft mode default, rate-limit, group/own-message loop prevention, har reply audit log me.
 */
class PriyamNotificationListener : NotificationListenerService() {

    companion object {
        val recent = mutableListOf<NotifInfo>()
        private val lastReplyAt = mutableMapOf<String, Long>()
        private var repliesThisHour = mutableListOf<Long>()
        var instance: PriyamNotificationListener? = null
    }

    override fun onListenerConnected() { super.onListenerConnected(); instance = this; Prefs.init(this) }
    override fun onListenerDisconnected() { instance = null; super.onListenerDisconnected() }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        Prefs.init(this)
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        if (text.isBlank()) return

        synchronized(recent) {
            recent.add(0, NotifInfo(pkg, title, text, System.currentTimeMillis()))
            while (recent.size > 30) recent.removeAt(recent.size - 1)
        }

        maybeAutoReply(sbn, pkg, title, text)
    }

    private fun maybeAutoReply(sbn: StatusBarNotification, pkg: String, title: String, text: String) {
        if (Prefs.killSwitch || !Prefs.autoReplyOn) return
        // App allowlist
        val apps = Prefs.autoReplyApps.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (pkg !in apps) return
        // Group summary / ongoing notifications skip (spam + loop prevention)
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (sbn.isOngoing) return
        // Contact allowlist — default deny
        val contacts = Prefs.autoReplyContacts.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (contacts.isEmpty()) return
        val sender = title.substringBefore(":").trim()
        if (contacts.none { sender.lowercase().contains(it) || it.contains(sender.lowercase()) }) return
        // Apne bheje hue / system text par reply nahi
        val lower = text.lowercase()
        if (lower.startsWith("you:") || lower.contains("checking for new messages")) return
        // Rate limit: ek sender ko 60s me 1, ghante me max 20
        val now = System.currentTimeMillis()
        if (now - (lastReplyAt[sender.lowercase()] ?: 0) < 60_000) return
        repliesThisHour = repliesThisHour.filter { now - it < 3600_000 }.toMutableList()
        if (repliesThisHour.size >= 20) return

        val replyAction = findReplyAction(sbn.notification) ?: run {
            Prefs.audit(this, "Auto-reply $sender", "RemoteInput nahi mila", "skip")
            return
        }

        // On-device only: model ho to tumhare style me draft, warna rule-based. Koi cloud nahi.
        if (BrainRouter.anyBrainReady(this)) {
            BrainRouter.replyDraft(this, sender, text, Prefs.replyStyle) { reply ->
                deliver(sbn, pkg, sender, text, reply ?: ruleReply(text), replyAction)
            }
        } else {
            deliver(sbn, pkg, sender, text, ruleReply(text), replyAction)
        }
    }

    private fun deliver(sbn: StatusBarNotification, pkg: String, sender: String,
                        incoming: String, reply: String, action: Notification.Action) {
        if (Prefs.killSwitch || !Prefs.autoReplyOn) return
        if (!Prefs.autoReplyAutoMode) {
            Prefs.saveDraft(this, sender, pkg, incoming, reply)
            Prefs.audit(this, "Draft reply -> $sender", reply, "draft saved (confirm pending)")
            Speaker.speak(this, "Sir, $sender ka message aaya hai. Draft reply ready hai, app me confirm karo.")
            return
        }
        val ok = sendReply(action, reply)
        if (ok) {
            lastReplyAt[sender.lowercase()] = System.currentTimeMillis()
            repliesThisHour.add(System.currentTimeMillis())
        }
        Prefs.audit(this, "Auto-reply -> $sender", reply, if (ok) "sent" else "failed")
    }

    /** Draft mode me user ke confirm ke baad UI se bhejne ke liye: latest matching notification dhundo. */
    fun sendDraftReply(pkg: String, sender: String, reply: String): Boolean {
        val sbns = try { activeNotifications } catch (e: Exception) { null } ?: return false
        for (sbn in sbns) {
            if (sbn.packageName != pkg) continue
            val title = sbn.notification.extras.getString(Notification.EXTRA_TITLE) ?: ""
            if (!title.lowercase().contains(sender.lowercase())) continue
            val action = findReplyAction(sbn.notification) ?: continue
            val ok = sendReply(action, reply)
            Prefs.audit(this, "Draft confirm -> $sender", reply, if (ok) "sent" else "failed")
            if (ok) MemoryStore.add(this, "style", "Reply style example: $reply")
            return ok
        }
        Prefs.audit(this, "Draft confirm -> $sender", reply, "notification nahi mili")
        return false
    }

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        return actions.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
    }

    private fun sendReply(action: Notification.Action, reply: String): Boolean {
        return try {
            val remoteInputs = action.remoteInputs ?: return false
            val intent = Intent()
            val bundle = Bundle()
            for (ri in remoteInputs) bundle.putCharSequence(ri.resultKey, reply)
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
            action.actionIntent.send(this, 0, intent)
            true
        } catch (e: Exception) { false }
    }

    private fun ruleReply(incoming: String): String {
        val t = incoming.lowercase()
        return when {
            t.contains("kaha") || t.contains("kahan") || t.contains("where") ->
                "bhai abhi bahar hoon, thodi der me batata hoon"
            t.contains("kab") || t.contains("when") ->
                "thodi der me, pakka batata hoon bhai"
            t.contains("call") || t.contains("phone") ->
                "abhi busy hoon bhai, free hote hi call karta hoon"
            t.contains("hi") || t.contains("hello") || t.contains("hey") || t.contains("namaste") ->
                "haan bhai bol, kya haal hai"
            t.contains("?") -> "haan bhai, thodi der me detail me batata hoon"
            else -> "haan bhai samajh gaya, thodi der me reply karta hoon"
        }
    }
}
