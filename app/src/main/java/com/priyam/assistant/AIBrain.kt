package com.priyam.assistant

import android.content.Context
import java.io.File

/**
 * ON-DEVICE BRAIN interface — koi cloud nahi, koi API key nahi, koi credit nahi.
 * Model phone ke apne storage me rehta hai (ModelManager se download/import).
 *
 * Part 1 status (honest): model download/import/storage manager ready hai,
 * lekin native inference engine (llama.cpp JNI) Part 2 me judega. Tab tak
 * phone tasks fast local intent engine (LocalBrain) se chalte hain aur
 * chat/planning ke liye model-ready hone ka sach bola jaata hai — fake reply nahi.
 */
interface OnDeviceBrain {
    fun isReady(ctx: Context): Boolean
    fun chat(ctx: Context, prompt: String, callback: (String?) -> Unit)
    fun plan(ctx: Context, command: String, callback: (TaskPlan?) -> Unit)
}

object LocalLLM : OnDeviceBrain {
    override fun isReady(ctx: Context): Boolean = ModelManager.activeModelFile(ctx) != null &&
        ModelManager.inferenceEngineAvailable

    override fun chat(ctx: Context, prompt: String, callback: (String?) -> Unit) {
        // Part 2: llama.cpp JNI yaha model file se generate karega.
        callback(null)
    }

    override fun plan(ctx: Context, command: String, callback: (TaskPlan?) -> Unit) {
        callback(null)
    }
}

data class ModelOption(
    val id: String, val title: String, val fileName: String,
    val url: String, val approxBytes: Long, val note: String
)

object ModelCatalog {
    // Official Qwen Hugging Face repos se verified file names/sizes (2026-12-31 check).
    val options = listOf(
        ModelOption(
            id = "qwen25-3b", title = "Qwen2.5 3B Smart (DEFAULT — tumhari choice)",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            approxBytes = 2_104_932_768L,
            note = "~2.1 GB storage, ~2.9 GB RAM. Sabse smart jawab, reply thoda slow. Phone tasks phir bhi instant rahenge (fast local engine pehle chalta hai)."
        ),
        ModelOption(
            id = "qwen25-15b", title = "Qwen2.5 1.5B (Fast fallback)",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            approxBytes = 1_120_000_000L,
            note = "~1.1 GB storage, ~1.2 GB RAM. Agar smart model slow/garam lage ya storage kam ho to ye fallback hai."
        )
    )
}

object ModelManager {
    /** Part 2 me llama.cpp JNI judne par true hoga. */
    const val inferenceEngineAvailable = false

    fun modelsDir(ctx: Context): File = File(ctx.filesDir, "models").apply { mkdirs() }

    fun activeModelFile(ctx: Context): File? {
        val name = Prefs.sp(ctx).getString("active_model", null) ?: return null
        val f = File(modelsDir(ctx), name)
        return if (f.exists() && f.length() > 10_000_000) f else null
    }

    fun installedModels(ctx: Context): List<File> =
        modelsDir(ctx).listFiles()?.filter { it.name.endsWith(".gguf") }?.sortedBy { it.name } ?: emptyList()

    fun setActive(ctx: Context, fileName: String) {
        Prefs.sp(ctx).edit().putString("active_model", fileName).apply()
    }

    fun deleteModel(ctx: Context, file: File): Boolean {
        val ok = file.delete()
        if (Prefs.sp(ctx).getString("active_model", null) == file.name)
            Prefs.sp(ctx).edit().remove("active_model").apply()
        Prefs.audit(ctx, "Model Manager", "Delete ${file.name}", if (ok) "deleted" else "failed")
        return ok
    }

    /** GGUF magic bytes check — galat/corrupt file pakadne ke liye. */
    fun isValidGguf(file: File): Boolean = try {
        file.inputStream().use { ins ->
            val magic = ByteArray(4)
            ins.read(magic) == 4 && String(magic, Charsets.US_ASCII) == "GGUF"
        }
    } catch (e: Exception) { false }

    fun appStorageBytes(ctx: Context): Long = dirSize(ctx.filesDir) + dirSize(ctx.cacheDir)
    private fun dirSize(f: File): Long =
        if (!f.exists()) 0 else if (f.isFile) f.length()
        else f.listFiles()?.sumOf { dirSize(it) } ?: 0

    fun freeSpaceBytes(ctx: Context): Long = try {
        android.os.StatFs(ctx.filesDir.absolutePath).availableBytes
    } catch (e: Exception) { -1 }

    fun fmt(bytes: Long): String = when {
        bytes < 0 -> "?"
        bytes >= 1_000_000_000 -> String.format("%.2f GB", bytes / 1e9)
        bytes >= 1_000_000 -> String.format("%.0f MB", bytes / 1e6)
        else -> String.format("%.0f KB", bytes / 1e3)
    }
}
