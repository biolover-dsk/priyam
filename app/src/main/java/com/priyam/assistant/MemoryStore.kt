package com.priyam.assistant

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class MemoryItem(val id: Long, val type: String, val text: String, val time: Long)

/**
 * LEARNING SYSTEM — sab phone storage me, koi cloud nahi.
 * Model ke weights phone par retrain NAHI hote (bahut heavy hai, model kharab ho sakta hai).
 * Learning = instant local memory + retrieval + routines + style examples.
 * Fayda: turant seekhta hai, kabhi bhi delete/export kar sakte ho, viva me explain karna easy hai.
 */
object MemoryStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "priyam_memory.json")
    private fun historyFile(ctx: Context) = File(ctx.filesDir, "priyam_history.jsonl")

    fun all(ctx: Context): List<MemoryItem> = try {
        if (!file(ctx).exists()) emptyList()
        else {
            val arr = JSONArray(file(ctx).readText())
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                MemoryItem(o.optLong("id"), o.optString("type", "fact"),
                    o.optString("text"), o.optLong("time"))
            }
        }
    } catch (e: Exception) { emptyList() }

    private fun saveAll(ctx: Context, items: List<MemoryItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("id", it.id).put("type", it.type)
            .put("text", it.text).put("time", it.time)) }
        file(ctx).writeText(arr.toString())
        AppState.auditVersion.value++
    }

    fun add(ctx: Context, type: String, text: String): MemoryItem? {
        if (!Prefs.learningOn || Prefs.privateMode) return null
        val clean = text.trim()
        if (clean.isBlank()) return null
        val items = all(ctx).toMutableList()
        if (items.any { it.text.equals(clean, ignoreCase = true) }) return null
        val item = MemoryItem(System.currentTimeMillis(), type, clean, System.currentTimeMillis())
        items.add(0, item)
        saveAll(ctx, items.take(500))
        Prefs.audit(ctx, "Learning", "Yaad rakha ($type)", clean.take(80))
        return item
    }

    fun delete(ctx: Context, id: Long) = saveAll(ctx, all(ctx).filter { it.id != id })

    fun forgetMatching(ctx: Context, query: String): Int {
        val q = query.lowercase()
        val before = all(ctx)
        val after = before.filter { !it.text.lowercase().contains(q) }
        saveAll(ctx, after)
        return before.size - after.size
    }

    fun clearAll(ctx: Context) { saveAll(ctx, emptyList()); historyFile(ctx).delete() }

    /** Keyword retrieval: sawal se judi memories model prompt me jaati hain. */
    fun relevant(ctx: Context, query: String, limit: Int = 6): List<MemoryItem> {
        val words = query.lowercase().split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        if (words.isEmpty()) return all(ctx).take(limit)
        return all(ctx)
            .map { item -> item to words.count { w -> item.text.lowercase().contains(w) } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit).map { it.first }
    }

    fun logConversation(ctx: Context, user: String, priyam: String) {
        if (!Prefs.learningOn || Prefs.privateMode) return
        try {
            val line = JSONObject().put("user", user).put("priyam", priyam)
                .put("time", System.currentTimeMillis()).toString()
            historyFile(ctx).appendText(line + "\n")
        } catch (e: Exception) {}
    }

    /** Future PC fine-tuning ke liye JSONL export (Downloads/Priyam). */
    fun exportJsonl(ctx: Context): String? = try {
        val sb = StringBuilder()
        all(ctx).forEach {
            sb.append(JSONObject().put("type", it.type).put("text", it.text)
                .put("time", it.time).toString()).append("\n")
        }
        if (historyFile(ctx).exists()) sb.append(historyFile(ctx).readText())
        val name = "priyam_learning_${System.currentTimeMillis()}.jsonl"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Priyam")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use {
                it.write(sb.toString().toByteArray()) }
        } else {
            File(ctx.getExternalFilesDir(null), name).writeText(sb.toString())
        }
        Prefs.audit(ctx, "Learning", "Export JSONL", name)
        name
    } catch (e: Exception) { null }

    // ---------- Routines (named multi-step tasks) ----------
    fun routines(ctx: Context): Map<String, String> = try {
        val raw = Prefs.sp(ctx).getString("routines", "{}") ?: "{}"
        val obj = JSONObject(raw)
        obj.keys().asSequence().associateWith { obj.optString(it) }
    } catch (e: Exception) { emptyMap() }

    fun saveRoutine(ctx: Context, name: String, steps: String) {
        val obj = JSONObject(Prefs.sp(ctx).getString("routines", "{}") ?: "{}")
        obj.put(name.lowercase().trim(), steps)
        Prefs.sp(ctx).edit().putString("routines", obj.toString()).apply()
        Prefs.audit(ctx, "Learning", "Routine save: $name", steps.take(80))
        AppState.auditVersion.value++
    }

    fun deleteRoutine(ctx: Context, name: String) {
        val obj = JSONObject(Prefs.sp(ctx).getString("routines", "{}") ?: "{}")
        obj.remove(name.lowercase().trim())
        Prefs.sp(ctx).edit().putString("routines", obj.toString()).apply()
        AppState.auditVersion.value++
    }
}
