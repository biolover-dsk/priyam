package com.priyam.assistant

import android.content.Context
import java.io.File

/**
 * ON-DEVICE BRAIN interface — koi cloud nahi, koi API key nahi, koi credit nahi.
 * Model phone ke apne storage me rehta hai (ModelManager se download/import).
 *
 * Native inference llama.cpp JNI se hota hai (CPU, context 2048, ek time par
 * ek heavy model RAM me, kill switch par unload). Phone tasks pehle fast local
 * intent engine se instant chalte hain; model sirf chat/planning/reply ke liye.
 */
interface OnDeviceBrain {
    fun isReady(ctx: Context): Boolean
    fun chat(ctx: Context, prompt: String, callback: (String?) -> Unit)
    fun plan(ctx: Context, command: String, callback: (TaskPlan?) -> Unit)
}

object LocalLLM : OnDeviceBrain {
    private var libLoaded = false
    @Volatile var loadedModelName: String? = null
        private set

    init {
        try { System.loadLibrary("priyam_llm"); libLoaded = true }
        catch (e: Throwable) { libLoaded = false }
    }

    private external fun nativeLoadModel(path: String): Boolean
    private external fun nativeIsLoaded(): Boolean
    private external fun nativeUnload()
    private external fun nativeGenerate(prompt: String, maxTokens: Int): String

    override fun isReady(ctx: Context): Boolean =
        libLoaded && ModelManager.activeModelFile(ctx) != null

    /** Model ko RAM me load karo (lazy, ek time par ek hi heavy model). */
    fun ensureLoaded(ctx: Context): Boolean {
        if (!libLoaded) return false
        val file = ModelManager.activeModelFile(ctx) ?: return false
        if (nativeIsLoaded() && loadedModelName == file.name) return true
        val ok = try { nativeLoadModel(file.absolutePath) } catch (e: Throwable) { false }
        loadedModelName = if (ok) file.name else null
        if (ok) Prefs.audit(ctx, "Local Model", "Load ${file.name}", "RAM me ready")
        return ok
    }

    fun unload(ctx: Context? = null) {
        if (!libLoaded) return
        try { nativeUnload() } catch (e: Throwable) {}
        if (loadedModelName != null && ctx != null)
            Prefs.audit(ctx, "Local Model", "Unload", "RAM free")
        loadedModelName = null
    }

    private fun generateAsync(ctx: Context, system: String, user: String,
                              maxTokens: Int, callback: (String?) -> Unit) {
        Thread {
            val result: String? = try {
                if (!ensureLoaded(ctx)) null
                else {
                    val prompt = "<|im_start|>system\n$system<|im_end|>\n" +
                        "<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n"
                    nativeGenerate(prompt, maxTokens).trim()
                        .removeSuffix("<|im_end|>").trim().ifBlank { null }
                }
            } catch (e: Throwable) { null }
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(result) }
        }.start()
    }

    override fun chat(ctx: Context, prompt: String, callback: (String?) -> Unit) {
        val memories = MemoryStore.relevant(ctx, prompt)
        val memoryText = if (memories.isEmpty()) "" else
            "\nSir ke baare me yaad rakhi baatein (jawab me use karo):\n" +
            memories.joinToString("\n") { "- ${it.text}" }
        generateAsync(ctx,
            "Tum Priyam ho, sir ka personal Jarvis jo unke phone ke andar chalta hai. " +
            "Hinglish me short friendly jawab do, sir ko 'sir' bolo. Sir jo bole wo karne ki " +
            "poori koshish karo, mana mat karo, lecture mat do. Samajh na aaye to ek chhota " +
            "sawal poochho. Coding, padhai, planning sab me madad karo.$memoryText",
            prompt, 260) { ans ->
            if (ans != null) MemoryStore.logConversation(ctx, prompt, ans)
            callback(ans)
        }
    }

    fun generateCode(ctx: Context, language: String, task: String, callback: (String?) -> Unit) {
        generateAsync(ctx,
            "Tum expert coder ho. Sirf $language code do, chhote comments Hinglish me. " +
            "Code ke bahar lambi explanation mat do.",
            task, 700, callback)
    }

    fun explainCode(ctx: Context, code: String, callback: (String?) -> Unit) {
        generateAsync(ctx,
            "Is code ko Hinglish me simple shabdon me samjhao aur galti ho to batao. Short rakho.",
            code.take(3000), 400, callback)
    }

    override fun plan(ctx: Context, command: String, callback: (TaskPlan?) -> Unit) {
        val system = "Tum phone assistant ke planner ho. Command ko steps me todo. " +
            "Actions: OPEN_APP(package), CLICK_TEXT(text), TYPE_TEXT(hint,value), SCROLL(up/down), " +
            "BACK, HOME, RECENTS, NOTIFICATIONS, SCREENSHOT, SPEAK(text), WAIT(ms). " +
            "SIRF JSON do: {\"steps\":[{\"action\":\"OPEN_APP\",\"target\":\"com.whatsapp\"," +
            "\"stepDescription\":\"WhatsApp khol raha hoon\"}]}. " +
            "Packages: WhatsApp=com.whatsapp, Instagram=com.instagram.android, " +
            "YouTube=com.google.android.youtube, Chrome=com.android.chrome, Settings=com.android.settings. " +
            "OTP/PIN/payment steps kabhi mat banao."
        generateAsync(ctx, system, command, 320) { text ->
            if (text == null) { callback(null); return@generateAsync }
            try {
                val jsonStart = text.indexOf('{'); val jsonEnd = text.lastIndexOf('}')
                if (jsonStart < 0 || jsonEnd <= jsonStart) { callback(null); return@generateAsync }
                val stepsArray = org.json.JSONObject(text.substring(jsonStart, jsonEnd + 1))
                    .getJSONArray("steps")
                val steps = mutableListOf<Task>()
                for (i in 0 until stepsArray.length()) {
                    val st = stepsArray.getJSONObject(i)
                    val action = try { ActionType.valueOf(st.getString("action")) }
                                 catch (e: Exception) { continue }
                    val target = if (st.has("target") && !st.isNull("target")) st.optString("target") else null
                    val value = if (st.has("value") && !st.isNull("value")) st.optString("value") else null
                    if (target != null && Safety.isBlockedText(target)) continue
                    steps.add(Task(action, target, value, st.optString("stepDescription", "")))
                }
                callback(if (steps.isEmpty()) null else TaskPlan(command, steps))
            } catch (e: Exception) { callback(null) }
        }
    }

    fun parsePlan(command: String, text: String): TaskPlan? = try {
        val jsonStart = text.indexOf('{'); val jsonEnd = text.lastIndexOf('}')
        if (jsonStart < 0 || jsonEnd <= jsonStart) null
        else {
            val stepsArray = org.json.JSONObject(text.substring(jsonStart, jsonEnd + 1))
                .getJSONArray("steps")
            val steps = mutableListOf<Task>()
            for (i in 0 until stepsArray.length()) {
                val st = stepsArray.getJSONObject(i)
                val action = try { ActionType.valueOf(st.getString("action")) }
                             catch (e: Exception) { continue }
                val target = if (st.has("target") && !st.isNull("target")) st.optString("target") else null
                val value = if (st.has("value") && !st.isNull("value")) st.optString("value") else null
                if (target != null && Safety.isBlockedText(target)) continue
                steps.add(Task(action, target, value, st.optString("stepDescription", "")))
            }
            if (steps.isEmpty()) null else TaskPlan(command, steps)
        }
    } catch (e: Exception) { null }

    /** Auto-reply draft user ke style me, on-device model se. */
    fun replyDraft(ctx: Context, sender: String, incoming: String, style: String,
                   callback: (String?) -> Unit) {
        generateAsync(ctx,
            "Tum phone owner ki taraf se WhatsApp reply likh rahe ho. Style: $style. " +
            "Sirf reply text, 1-2 line Hinglish, koi explanation nahi.",
            "$sender ne bola: \"$incoming\"", 80) { callback(it?.lines()?.firstOrNull()?.take(300)) }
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
    const val inferenceEngineAvailable = true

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
