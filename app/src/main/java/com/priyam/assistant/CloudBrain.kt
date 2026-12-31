package com.priyam.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * OPTIONAL Cloud Mode — default OFF, phone wala brain hi default hai.
 * Key Android Keystore se encrypt hokar app-private storage me rehti hai,
 * kabhi hardcode/log/export nahi hoti.
 * Cloud ON = baat us company ke server par jayegi, kharcha/limit usi account se.
 * Cloud fail ho to phone brain fallback, fake reply kabhi nahi.
 */
object CloudBrain {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).build()

    // mode: 0 = Phone (offline, default), 1 = Cloud, 2 = Auto (bada kaam cloud, fallback phone)
    var mode: Int
        get() = Prefs.spHolder()?.getInt("brain_mode", 0) ?: 0
        set(v) { Prefs.spHolder()?.edit()?.putInt("brain_mode", v)?.apply() }
    var enabled: Boolean
        get() = Prefs.spHolder()?.getBoolean("cloud_on", false) ?: false
        set(v) { Prefs.spHolder()?.edit()?.putBoolean("cloud_on", v)?.apply() }
    var provider: String
        get() = Prefs.spHolder()?.getString("cloud_provider", "Gemini") ?: "Gemini"
        set(v) { Prefs.spHolder()?.edit()?.putString("cloud_provider", v)?.apply() }
    var model: String
        get() = Prefs.spHolder()?.getString("cloud_model", defaultModel(provider)) ?: defaultModel(provider)
        set(v) { Prefs.spHolder()?.edit()?.putString("cloud_model", v.trim())?.apply() }
    var baseUrl: String
        get() = Prefs.spHolder()?.getString("cloud_base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
        set(v) { Prefs.spHolder()?.edit()?.putString("cloud_base_url", v.trim().trimEnd('/'))?.apply() }

    fun defaultModel(provider: String): String = when (provider) {
        "Gemini" -> "gemini-2.0-flash"
        "OpenAI" -> "gpt-4o-mini"
        else -> ""
    }

    fun isConfigured(): Boolean = enabled && mode != 0 && loadKey().isNotBlank()

    // ---------- Keystore encryption ----------
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("priyam_cloud_key", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder("priyam_cloud_key",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return gen.generateKey()
    }

    fun saveKey(ctx: Context, key: String) {
        Prefs.init(ctx)
        if (key.isBlank()) { deleteKey(ctx); return }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val enc = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
            val stored = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(enc, Base64.NO_WRAP)
            Prefs.sp(ctx).edit().putString("cloud_key_enc", stored).apply()
        } catch (e: Exception) {
            // Keystore fail ho to private prefs (note UI me diya hai)
            Prefs.sp(ctx).edit().putString("cloud_key_enc", "plain:" + key).apply()
        }
        Prefs.audit(ctx, "Cloud API", "Key save", provider) // key kabhi log nahi hoti
    }

    fun loadKey(): String {
        val stored = Prefs.spHolder()?.getString("cloud_key_enc", "") ?: ""
        if (stored.isBlank()) return ""
        if (stored.startsWith("plain:")) return stored.removePrefix("plain:")
        return try {
            val parts = stored.split(":")
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val enc = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), Charsets.UTF_8)
        } catch (e: Exception) { "" }
    }

    fun hasKey(): Boolean = (Prefs.spHolder()?.getString("cloud_key_enc", "") ?: "").isNotBlank()

    fun deleteKey(ctx: Context) {
        Prefs.sp(ctx).edit().remove("cloud_key_enc").apply()
        Prefs.audit(ctx, "Cloud API", "Key delete", provider)
    }

    // ---------- API calls ----------
    fun chat(system: String, user: String, callback: (String?, String?) -> Unit) {
        val key = loadKey()
        if (key.isBlank()) { callback(null, "Key nahi daali hai"); return }
        Thread {
            try {
                val result = if (provider == "Gemini") callGemini(key, system, user)
                             else callOpenAiCompatible(key, system, user)
                post { callback(result, null) }
            } catch (e: Exception) {
                post { callback(null, e.message ?: "Cloud error") }
            }
        }.start()
    }

    private fun post(block: () -> Unit) =
        android.os.Handler(android.os.Looper.getMainLooper()).post(block)

    private fun callGemini(key: String, system: String, user: String): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", user)))))
        val req = Request.Builder().url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string() ?: throw Exception("Khali jawab")
            if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}: ${raw.take(160)}")
            return JSONObject(raw).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                .getString("text").trim()
        }
    }

    private fun callOpenAiCompatible(key: String, system: String, user: String): String {
        val base = if (provider == "OpenAI") "https://api.openai.com/v1" else baseUrl
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", user)))
        val req = Request.Builder().url("$base/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string() ?: throw Exception("Khali jawab")
            if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}: ${raw.take(160)}")
            return JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content").trim()
        }
    }

    /** Photo ke saath sawal (sirf jab user ne apni Cloud API set ki ho). */
    fun chatWithImage(prompt: String, jpegBytes: ByteArray,
                      callback: (String?, String?) -> Unit) {
        val key = loadKey()
        if (key.isBlank()) { callback(null, "Key nahi daali hai"); return }
        Thread {
            try {
                val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                val result = if (provider == "Gemini") {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
                    val parts = JSONArray()
                        .put(JSONObject().put("text", prompt))
                        .put(JSONObject().put("inline_data", JSONObject()
                            .put("mime_type", "image/jpeg").put("data", b64)))
                    val body = JSONObject().put("contents",
                        JSONArray().put(JSONObject().put("parts", parts)))
                    val req = Request.Builder().url(url)
                        .post(body.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string() ?: throw Exception("Khali jawab")
                        if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                        JSONObject(raw).getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts")
                            .getJSONObject(0).getString("text").trim()
                    }
                } else {
                    val base = if (provider == "OpenAI") "https://api.openai.com/v1" else baseUrl
                    val content = JSONArray()
                        .put(JSONObject().put("type", "text").put("text", prompt))
                        .put(JSONObject().put("type", "image_url").put("image_url",
                            JSONObject().put("url", "data:image/jpeg;base64,$b64")))
                    val body = JSONObject().put("model", model)
                        .put("messages", JSONArray().put(
                            JSONObject().put("role", "user").put("content", content)))
                    val req = Request.Builder().url("$base/chat/completions")
                        .header("Authorization", "Bearer $key")
                        .post(body.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string() ?: throw Exception("Khali jawab")
                        if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                        JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content").trim()
                    }
                }
                post { callback(result, null) }
            } catch (e: Exception) {
                post { callback(null, e.message ?: "Cloud vision error") }
            }
        }.start()
    }

    fun testConnection(callback: (Boolean, String) -> Unit) {
        chat("Sirf OK bolo.", "OK bolo") { result, error ->
            if (result != null) callback(true, "Connection chal gaya sir ($provider / $model).")
            else callback(false, "Cloud nahi chal raha: $error")
        }
    }
}

/**
 * Brain router: phone tasks hamesha local instant. Chat/plan/code/reply
 * selected mode se — Phone (default) / Cloud / Auto (cloud pehle, fail to phone).
 */
object BrainRouter {
    fun chat(ctx: Context, prompt: String, callback: (String?) -> Unit) {
        if (CloudBrain.isConfigured()) {
            val memories = MemoryStore.relevant(ctx, prompt)
            val mem = if (memories.isEmpty()) "" else
                "\nSir ke baare me yaad baatein:\n" + memories.joinToString("\n") { "- ${it.text}" }
            CloudBrain.chat(
                "Tum Priyam ho, sir ka personal Jarvis. Hinglish me short friendly jawab, " +
                "sir ko 'sir' bolo, mana/lecture mat karo.$mem", prompt) { result, error ->
                if (result != null) {
                    MemoryStore.logConversation(ctx, prompt, result)
                    callback(result)
                } else {
                    Speaker.speak(ctx, "Sir, cloud nahi chal raha, phone wale brain se try karta hoon.")
                    Prefs.audit(ctx, prompt, "CLOUD FAIL -> LOCAL", error ?: "")
                    localChat(ctx, prompt, callback)
                }
            }
        } else localChat(ctx, prompt, callback)
    }

    private fun localChat(ctx: Context, prompt: String, callback: (String?) -> Unit) {
        if (LocalLLM.isReady(ctx)) LocalLLM.chat(ctx, prompt, callback) else callback(null)
    }

    fun plan(ctx: Context, command: String, callback: (TaskPlan?) -> Unit) {
        if (CloudBrain.isConfigured()) {
            val system = "Tum phone assistant ke planner ho. Command ko steps me todo. " +
                "Actions: OPEN_APP(package), CLICK_TEXT(text), TYPE_TEXT(hint,value), " +
                "SCROLL(up/down), BACK, HOME, RECENTS, NOTIFICATIONS, SCREENSHOT, SPEAK(text), WAIT(ms). " +
                "SIRF JSON: {\"steps\":[{\"action\":\"OPEN_APP\",\"target\":\"com.whatsapp\"," +
                "\"stepDescription\":\"WhatsApp khol raha hoon\"}]}. " +
                "WhatsApp=com.whatsapp, Instagram=com.instagram.android, " +
                "YouTube=com.google.android.youtube, Chrome=com.android.chrome."
            CloudBrain.chat(system, command) { result, _ ->
                val plan = result?.let { LocalLLM.parsePlan(command, it) }
                if (plan != null) callback(plan)
                else if (LocalLLM.isReady(ctx)) LocalLLM.plan(ctx, command, callback)
                else callback(null)
            }
        } else if (LocalLLM.isReady(ctx)) LocalLLM.plan(ctx, command, callback)
        else callback(null)
    }

    fun code(ctx: Context, language: String, task: String, callback: (String?) -> Unit) {
        if (CloudBrain.isConfigured()) {
            CloudBrain.chat("Tum expert coder ho. Sirf $language code do, chhote Hinglish comments.",
                task) { result, _ ->
                if (result != null) callback(result)
                else if (LocalLLM.isReady(ctx)) LocalLLM.generateCode(ctx, language, task, callback)
                else callback(null)
            }
        } else if (LocalLLM.isReady(ctx)) LocalLLM.generateCode(ctx, language, task, callback)
        else callback(null)
    }

    fun replyDraft(ctx: Context, sender: String, incoming: String, style: String,
                   callback: (String?) -> Unit) {
        if (CloudBrain.isConfigured()) {
            CloudBrain.chat("Tum phone owner ki taraf se WhatsApp reply likh rahe ho. " +
                "Style: $style. Sirf reply, 1-2 line Hinglish.",
                "$sender ne bola: \"$incoming\"") { result, _ ->
                if (result != null) callback(result.lines().firstOrNull()?.take(300))
                else if (LocalLLM.isReady(ctx)) LocalLLM.replyDraft(ctx, sender, incoming, style, callback)
                else callback(null)
            }
        } else if (LocalLLM.isReady(ctx)) LocalLLM.replyDraft(ctx, sender, incoming, style, callback)
        else callback(null)
    }

    fun anyBrainReady(ctx: Context): Boolean =
        CloudBrain.isConfigured() || LocalLLM.isReady(ctx)
}
