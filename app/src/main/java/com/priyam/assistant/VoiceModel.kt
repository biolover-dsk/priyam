package com.priyam.assistant

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * Offline "kaan" model — Vosk small Hindi (alphacephei.com official).
 * ~44 MB zip, ek baar download, phir bina internet, bina beep ke
 * lagataar "Priyam" sunti rehti hai. Awaaz phone se bahar nahi jaati.
 */
object VoiceModel {
    const val MODEL_NAME = "vosk-model-small-hi-0.22"
    const val ZIP_URL = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip"
    const val ZIP_BYTES = 44_458_845L

    val downloading = mutableStateOf(false)
    val progress = mutableStateOf(-1)
    val status = mutableStateOf("")

    fun modelDir(ctx: Context): File = File(ctx.filesDir, MODEL_NAME)
    fun isInstalled(ctx: Context): Boolean =
        File(modelDir(ctx), "am/final.mdl").exists() ||
            File(modelDir(ctx), "final.mdl").exists() ||
            (modelDir(ctx).exists() && (modelDir(ctx).listFiles()?.isNotEmpty() == true) &&
                File(modelDir(ctx), "conf/model.conf").exists())

    fun delete(ctx: Context): Boolean {
        val ok = modelDir(ctx).deleteRecursively()
        status.value = if (ok) "Voice model delete ho gaya." else "Delete nahi hua."
        return ok
    }

    fun download(ctx: Context, onDone: (Boolean, String) -> Unit) {
        if (downloading.value) { onDone(false, "Download pehle se chal raha hai"); return }
        downloading.value = true; progress.value = 0
        status.value = "Offline kaan model download ho raha hai (~44 MB)..."
        thread {
            var msg: String
            var ok = false
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS).build()
                val zipFile = File(ctx.cacheDir, "$MODEL_NAME.zip")
                client.newCall(Request.Builder().url(ZIP_URL).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                    val body = resp.body ?: throw Exception("Khali response")
                    val total = body.contentLength().takeIf { it > 0 } ?: ZIP_BYTES
                    var done = 0L
                    FileOutputStream(zipFile).use { out ->
                        body.byteStream().use { ins ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n); done += n
                                progress.value = ((done * 100) / total).toInt()
                                status.value = "Voice model: ${progress.value}% " +
                                    "(${ModelManager.fmt(done)} / ${ModelManager.fmt(total)})"
                            }
                        }
                    }
                }
                status.value = "Model khol rahi hoon..."
                val destRoot = ctx.filesDir
                ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val outFile = File(destRoot, entry.name)
                        // Zip-slip guard
                        if (!outFile.canonicalPath.startsWith(destRoot.canonicalPath))
                            throw Exception("Galat zip entry")
                        if (entry.isDirectory) outFile.mkdirs()
                        else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { zip.copyTo(it, 256 * 1024) }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
                zipFile.delete()
                ok = isInstalled(ctx)
                msg = if (ok) "Offline kaan ready hai sir. Ab Priyam bina beep ke sunegi. " +
                        "Voice band karke dobara Start karo."
                      else "Model khul gaya par verify nahi hua. Dobara try karo."
                Prefs.audit(ctx, "Voice Model", "Download Vosk Hindi", msg)
            } catch (e: Exception) {
                msg = "Voice model download fail: ${e.message}. Internet check karke phir try karo."
            }
            downloading.value = false
            progress.value = if (ok) 100 else -1
            status.value = msg
            android.os.Handler(android.os.Looper.getMainLooper()).post { onDone(ok, msg) }
        }
    }
}
