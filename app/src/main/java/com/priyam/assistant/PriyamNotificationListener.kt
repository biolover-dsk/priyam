package com.priyam.assistant

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Ye kisi bhi app (WhatsApp, Instagram, SMS) ka naya notification
 * aate hi pakad leta hai. Isse hum "jaisa koi message aaye, meri
 * tarah reply karo" wala feature banayenge.
 *
 * Abhi ye sirf log karta hai - auto-reply logic aap AIBrain se
 * jodoge: message padho -> brain ko do -> wo reply text banaye ->
 * TaskExecutor us app me jaake reply type+send kare.
 */
class PriyamNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val packageName = sbn.packageName
        val extras = sbn.notification.extras
        val title = extras.getString("android.title") ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""

        if (packageName == "com.whatsapp" && text.isNotBlank()) {
            // Example hook point:
            // brain.think("WhatsApp par '$title' ne bola: '$text'. Meri taraf se reply likho.") { plan -> ... }
        }
    }
}
