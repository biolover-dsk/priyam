package com.priyam.assistant

import android.content.Context
import android.net.Uri
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Model download phone storage me — internet ka sirf yahi (aur user ke web task) use hai.
 * Resume support (HTTP Range), cancel, progress, GGUF magic verify.
 */
object ModelDownloader {
    @Volatile var downloading = false
    @Volatile var cancelRequested = false
    @Volatile var progressPercent = -1
    @Volatile var statusText = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    fun download(ctx: Context, option: ModelOption, onDone: (Boolean, String) -> Unit,
                 targetDir: java.io.File? = null, makeActive: Boolean = true) {
        if (downloading) { onDone(false, "Pehle se download chal raha hai"); return }
        downloading = true; cancelRequested = false; progressPercent = 0
        statusText = "Download shuru: ${option.title}"
        thread {
            val dir = (targetDir ?: ModelManager.modelsDir(ctx)).apply { mkdirs() }
            val partFile = File(dir, option.fileName + ".part")
            val finalFile = File(dir, option.fileName)
            try {
                val existing = if (partFile.exists()) partFile.length() else 0L
                val req = Request.Builder().url(option.url).apply {
                    if (existing > 0) header("Range", "bytes=$existing-")
                }.build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        finish(false, "Download fail: HTTP ${resp.code}", onDone); return@thread
                    }
                    val resumed = resp.code == 206 && existing > 0
                    val body = resp.body ?: run { finish(false, "Khali response", onDone); return@thread }
                    val total = (if (resumed) existing else 0) + body.contentLength()
                    var done = if (resumed) existing else 0L
                    FileOutputStream(partFile, resumed).use { out ->
                        body.byteStream().use { ins ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                if (cancelRequested) {
                                    statusText = "Cancel ho gaya — aadha file resume ke liye rakha hai"
                                    finish(false, statusText, onDone); return@thread
                                }
                                val n = ins.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n); done += n
                                if (total > 0) {
                                    progressPercent = ((done * 100) / total).toInt()
                                    statusText = "Downloading ${option.title}: $progressPercent% " +
                                        "(${ModelManager.fmt(done)} / ${ModelManager.fmt(total)})"
                                }
                            }
                        }
                    }
                    if (total > 0 && partFile.length() < total * 0.99) {
                        finish(false, "Download adhoora raha, phir try karo (resume hoga)", onDone); return@thread
                    }
                    if (!ModelManager.isValidGguf(partFile)) {
                        partFile.delete()
                        finish(false, "File verify fail (GGUF nahi hai) — delete kar di", onDone); return@thread
                    }
                    if (finalFile.exists()) finalFile.delete()
                    partFile.renameTo(finalFile)
                    if (makeActive) ModelManager.setActive(ctx, finalFile.name)
                    Prefs.audit(ctx, "Model Manager", "Download ${option.title}",
                        "${ModelManager.fmt(finalFile.length())} phone storage me")
                    finish(true, "Model ready hai sir: ${option.title} (${ModelManager.fmt(finalFile.length())})", onDone)
                }
            } catch (e: Exception) {
                finish(false, "Download error: ${e.message}. Phir try karo, resume hoga.", onDone)
            }
        }
    }

    private fun finish(ok: Boolean, msg: String, onDone: (Boolean, String) -> Unit) {
        downloading = false; progressPercent = if (ok) 100 else -1; statusText = msg
        android.os.Handler(android.os.Looper.getMainLooper()).post { onDone(ok, msg) }
    }

    fun cancel() { cancelRequested = true }

    /** SAF se chuni hui .gguf file ko app storage me copy karo. */
    fun importFromUri(ctx: Context, uri: Uri, onDone: (Boolean, String) -> Unit,
                      targetDir: java.io.File? = null, makeActive: Boolean = true) {
        thread {
            try {
                var name = "imported-model.gguf"
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
                }
                if (!name.lowercase().endsWith(".gguf")) name += ".gguf"
                val dest = File((targetDir ?: ModelManager.modelsDir(ctx)).apply { mkdirs() }, name)
                ctx.contentResolver.openInputStream(uri)?.use { ins ->
                    FileOutputStream(dest).use { out -> ins.copyTo(out, 256 * 1024) }
                } ?: throw Exception("File khul nahi payi")
                if (!ModelManager.isValidGguf(dest)) {
                    dest.delete()
                    android.os.Handler(android.os.Looper.getMainLooper())
                        .post { onDone(false, "Ye valid GGUF model nahi hai") }
                    return@thread
                }
                if (makeActive) ModelManager.setActive(ctx, dest.name)
                Prefs.audit(ctx, "Model Manager", "Import $name", ModelManager.fmt(dest.length()))
                android.os.Handler(android.os.Looper.getMainLooper())
                    .post { onDone(true, "Model import ho gaya: $name (${ModelManager.fmt(dest.length())})") }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper())
                    .post { onDone(false, "Import fail: ${e.message}") }
            }
        }
    }
}
