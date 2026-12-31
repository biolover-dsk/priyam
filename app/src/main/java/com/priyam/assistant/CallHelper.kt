package com.priyam.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/**
 * Lock/screen-off se seedhi call — official TelecomManager.placeCall route.
 * System call UI lock screen ke upar aati hai, ye lock bypass NAHI hai.
 * Har call audit log me jaati hai.
 */
object CallHelper {

    data class ContactMatch(val name: String, val number: String)

    // Ek se zyada contact mile to voice se chunna
    @Volatile var pendingChoices: List<ContactMatch> = emptyList()

    fun hasCallPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAnswerPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ANSWER_PHONE_CALLS) ==
            PackageManager.PERMISSION_GRANTED

    /** Naam se fuzzy contact dhundho (Hinglish naam, partial match). */
    fun findContacts(ctx: Context, query: String): List<ContactMatch> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        val out = mutableListOf<ContactMatch>()
        try {
            val cursor = ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                null, null, null)
            cursor?.use {
                while (it.moveToNext()) {
                    val number = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    val ln = name.lowercase()
                    val score = when {
                        ln == q -> 0
                        ln.startsWith(q) -> 1
                        ln.split(" ").any { w -> w.startsWith(q) } -> 2
                        ln.contains(q) -> 3
                        q.split(" ").any { w -> w.length > 2 && ln.contains(w) } -> 4
                        else -> -1
                    }
                    if (score >= 0) out.add(ContactMatch(name, number))
                }
            }
        } catch (e: Exception) {}
        return out.distinctBy { it.number.replace(" ", "") }.take(5)
    }

    /** Bole hue ank samjho: "nau aath saat..." / "nine eight..." / digits. */
    fun parseSpokenNumber(text: String): String? {
        val digitWords = mapOf(
            "zero" to "0", "shunya" to "0", "sunya" to "0",
            "one" to "1", "ek" to "1", "two" to "2", "do" to "2",
            "three" to "3", "teen" to "3", "tin" to "3",
            "four" to "4", "chaar" to "4", "char" to "4",
            "five" to "5", "paanch" to "5", "panch" to "5",
            "six" to "6", "chhe" to "6", "chhah" to "6",
            "seven" to "7", "saat" to "7", "eight" to "8", "aath" to "8",
            "nine" to "9", "nau" to "9", "plus" to "+"
        )
        val direct = Regex("[+\\d][\\d\\s-]{7,}\\d").find(text)?.value
            ?.replace(" ", "")?.replace("-", "")
        if (direct != null && direct.count { it.isDigit() } >= 10) return direct
        val sb = StringBuilder()
        for (word in text.lowercase().split(Regex("\\s+"))) {
            digitWords[word]?.let { sb.append(it) }
            if (word.all { it.isDigit() } && word.isNotEmpty()) sb.append(word)
        }
        val num = sb.toString()
        return if (num.count { it.isDigit() } >= 10) num else null
    }

    fun isEmergency(number: String): Boolean =
        number.replace("+91", "").trim() in
            listOf("112", "100", "101", "102", "108", "1091", "1098")

    fun isInternationalOrPremium(number: String): Boolean {
        val n = number.replace(" ", "").replace("-", "")
        return (n.startsWith("+") && !n.startsWith("+91")) ||
            n.startsWith("0091").not() && n.startsWith("00") ||
            n.startsWith("1800") || n.startsWith("1860")
    }

    /** Asli call lagao. Return Hinglish result message. */
    fun placeCall(ctx: Context, name: String, number: String): String {
        if (!hasCallPermission(ctx)) {
            Prefs.audit(ctx, "Call", "Permission nahi", "$name $number")
            return "Sir, call lagane ki permission nahi hai. Settings screen me " +
                "Phone permission ON karo, phir lock se bhi call lagegi."
        }
        val clean = number.replace(" ", "").replace("-", "")
        val uri = Uri.fromParts("tel", clean, null)
        var ok = false
        try {
            val telecom = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val extras = Bundle().apply {
                if (Prefs.callSpeaker)
                    putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true)
            }
            telecom.placeCall(uri, extras)
            ok = true
        } catch (e: Throwable) {
            try {
                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$clean"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                ok = true
            } catch (e2: Throwable) { ok = false }
        }
        if (ok && Prefs.callSpeaker) {
            // Call judte hi speaker pakka ON (door se baat ke liye)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    am.mode = AudioManager.MODE_IN_CALL
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = true
                } catch (e: Throwable) {}
            }, 2500)
        }
        Prefs.audit(ctx, "Call", if (ok) "Call lagayi" else "Call fail",
            "$name ($clean) speaker=${Prefs.callSpeaker}")
        return if (ok) "Ji sir, $name ko call laga di hai" +
                if (Prefs.callSpeaker) ", speaker ON hai." else "."
               else "Sir, call nahi lag payi. Phone app se try karo."
    }

    /** "Call kaato" — chalti call band karo. */
    fun endCall(ctx: Context): String {
        if (!hasAnswerPermission(ctx)) {
            return "Sir, call kaatne ki permission nahi hai. Settings me Phone " +
                "permission do, phir \"call kaato\" chalega."
        }
        return try {
            val telecom = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            @Suppress("DEPRECATION")
            val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                telecom.endCall() else false
            Prefs.audit(ctx, "Call", "Call kaati", if (ok) "ok" else "fail")
            if (ok) "Ji sir, call kaat di." else "Sir, koi call chalti nahi mili."
        } catch (e: Throwable) {
            "Sir, call kaat nahi payi: ${e.message}"
        }
    }
}
