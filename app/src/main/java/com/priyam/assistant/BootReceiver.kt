package com.priyam.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Phone restart ke baad Priyam khud chalu — sirf jab user ne setting ON rakhi ho. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Prefs.init(context)
        if (!Prefs.autostartOnBoot || Prefs.killSwitch) return
        try {
            ContextCompat.startForegroundService(context,
                Intent(context, PriyamVoiceService::class.java))
            Prefs.audit(context, "Boot", "Priyam auto-start", "restart ke baad")
        } catch (e: Throwable) {
            // Kuch phones background mic service rok dete hain — app kholte hi chalegi
            Prefs.audit(context, "Boot", "Auto-start fail", e.message ?: "")
        }
    }
}
