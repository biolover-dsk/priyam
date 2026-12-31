package com.priyam.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Model download phone storage me — brain, image, sab models ke liye ek hi
 * mazboot system: resume (Range), auto-retry, friendly Hinglish error
 * (raw exception kabhi nahi), speed/ETA, screen-off par bhi notification
 * ke saath download, size + GGUF header verify.
 */
object ModelDownloader {
    @Volatile var downloading = false
    @Volatile var cancelRequested = false
    @Volatile var progressPercent = -1
    @Volatile var statusText = ""
    @Volatile var downloadingFile = ""
    private var mobileWarnedFor = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true).build()

    /** File sach me ready hai? Size + GGUF header dono check. */
    fun isReady(dir: File, option: ModelOption): Boolean {
        val f = File(dir, option.fileName)
        return f.exists() && f.length() >= option.approxBytes * 0.90 &&
            ModelManager.isValidGguf(f)
    }

    fun partialBytes(dir: File, option: ModelOption): Long {
        val p = File(dir, option.fileName + ".part")
        return if (p.exists()) p.length() else 0L
    }

    fun friendlyError(e: Throwable): String = when (e) {
        is UnknownHostException ->
            "Sir, internet nahi mil raha. Wi-Fi ya mobile data check karke phir " +
            "try karo, download wahi se aage badhega jahan ruka tha."
        is SocketTimeoutException ->
            "Sir, internet bahut slow hai, download ruk gaya. Achhe Wi-Fi par " +
            "phir try karo, wahi se aage badhega."
        is IOException -> {
            val m = e.message ?: ""
            when {
                m.contains("No space", true) || m.contains("ENOSPC", true) ->
                    "Sir, phone ki storage bhar gayi hai. Kuch delete karke phir try karo."
                m.contains("Unable to resolve host", true) ->
                    "Sir, internet nahi mil raha. Wi-Fi ya mobile data check karke " +
                    "phir try karo, download wahi se aage badhega jahan ruka tha."
                else -> "Sir, download beech me ruk gaya. Internet check karke phir " +
                    "try karo, wahi se aage badhega jahan ruka tha."
            }
        }
        else -> "Sir, download nahi ho paya. Internet check karke phir try karo."
    }

    private fun networkKind(ctx: Context): String {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "none"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
                else -> "other"
            }
        } catch (e: Exception) { "other" }
    }

    private fun notifyProgress(ctx: Context, title: String, percent: Int, text: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            nm.createNotificationChannel(NotificationChannel(
                "priyam_download", "Priyam Download", NotificationManager.IMPORTANCE_LOW))
            val n = NotificationCompat.Builder(ctx, "priyam_download")
                .setContentTitle("Priyam AI — $title")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(percent in 0..99)
                .setProgress(100, percent.coerceIn(0, 100), percent < 0)
                .build()
            nm.notify(77, n)
        } catch (e: Throwable) {}
    }

    private fun clearNotification(ctx: Context) {
        try {
            (ctx.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager).cancel(77)
        } catch (e: Throwable) {}
    }

    fun download(ctx: Context, option: ModelOption,
                 targetDir: File? = null, makeActive: Boolean = true,
                 onDone: (Boolean, String) -> Unit) {
        val dir = (targetDir ?: ModelManager.modelsDir(ctx)).apply { mkdirs() }
        if (isReady(dir, option)) {
            statusText = ""
            onDone(true, "Sir, ${option.title} pehle se download hai. Dobara nahi chahiye.")
            return
        }
        if (downloading) {
            onDone(false, "Sir, ek download pehle se chal raha hai. Wo ho jaye phir ye karo.")
            return
        }
        when (networkKind(ctx)) {
            "none" -> {
                onDone(false, "Sir, internet band hai. Wi-Fi ya mobile data ON " +
                    "karke phir try karo.")
                return
            }
            "mobile" -> {
                if (option.approxBytes > 500_000_000 && mobileWarnedFor != option.fileName) {
                    mobileWarnedFor = option.fileName
                    onDone(false, "Sir, ye ${ModelManager.fmt(option.approxBytes)} ka " +
                        "download hai aur abhi mobile data chal raha hai. Wi-Fi best " +
                        "rahega. Mobile data par hi karna hai to download button phir dabao.")
                    return
                }
            }
        }
        mobileWarnedFor = ""
        downloading = true; cancelRequested = false; progressPercent = 0
        downloadingFile = option.fileName
        statusText = "Download shuru: ${option.title}"
        thread {
            var wakeLock: PowerManager.WakeLock? = null
            try {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "PriyamAI::ModelDownload").apply {
                    setReferenceCounted(false); acquire(3 * 60 * 60 * 1000L)
                }
            } catch (e: Throwable) {}
            var lastError: Throwable? = null
            var attempt = 0
            while (attempt < 4 && !cancelRequested) {
                attempt++
                try {
                    val ok = downloadOnce(ctx, option, dir, makeActive)
                    if (ok) {
                        clearNotification(ctx)
                        try { wakeLock?.release() } catch (e: Throwable) {}
                        finish(true,
                            "Model ready hai sir: ${option.title}", onDone)
                        return@thread
                    } else break // cancel ya verify fail — retry nahi
                } catch (e: Throwable) {
                    lastError = e
                    val transient = e is UnknownHostException ||
                        e is SocketTimeoutException || e is IOException
                    if (!transient || attempt >= 4) break
                    val waitSec = attempt * 4L
                    statusText = "Internet gadbad, ${waitSec} sec me dobara try " +
                        "kar rahi hoon... (try $attempt/4)"
                    notifyProgress(ctx, option.title, progressPercent, statusText)
                    try { Thread.sleep(waitSec * 1000) } catch (ie: Exception) {}
                }
            }
            clearNotification(ctx)
            try { wakeLock?.release() } catch (e: Throwable) {}
            if (cancelRequested) {
                finish(false,
                    "Download rok diya sir. Aadha file rakha hai, phir dabane par " +
                    "wahi se aage badhega.", onDone)
            } else {
                finish(false, lastError?.let { friendlyError(it) }
                    ?: statusText.ifBlank { "Sir, download nahi ho paya. Phir try karo." },
                    onDone)
            }
        }
    }

    /** Ek koshish. true = ho gaya, false = cancel/verify fail (retry mat karo). */
    private fun downloadOnce(ctx: Context, option: ModelOption, dir: File,
                             makeActive: Boolean): Boolean {
        val partFile = File(dir, option.fileName + ".part")
        val finalFile = File(dir, option.fileName)
        val existing = if (partFile.exists()) partFile.length() else 0L
        val req = Request.Builder().url(option.url).apply {
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 416 && existing > 0) {
                // Server kehta hai file poora hai — verify karke final karo
                return finalizeFile(ctx, option, partFile, finalFile, makeActive)
            }
            if (!resp.isSuccessful && resp.code != 206) {
                throw IOException("HTTP ${resp.code}")
            }
            val resumed = resp.code == 206 && existing > 0
            val body = resp.body ?: throw IOException("Khali response")
            val total = (if (resumed) existing else 0) + body.contentLength()
            var done = if (resumed) existing else 0L
            val startTime = System.currentTimeMillis()
            val startDone = done
            var lastNotify = 0L
            FileOutputStream(partFile, resumed).use { out ->
                body.byteStream().use { ins ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        if (cancelRequested) return false
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) {
                            progressPercent = ((done * 100) / total).toInt()
                            val elapsed = (System.currentTimeMillis() - startTime) / 1000.0
                            val speed = if (elapsed > 1)
                                (done - startDone) / elapsed else 0.0
                            val etaSec = if (speed > 0)
                                ((total - done) / speed).toLong() else -1
                            val etaText = when {
                                etaSec < 0 -> ""
                                etaSec < 60 -> " • ~${etaSec} sec baaki"
                                else -> " • ~${etaSec / 60} min baaki"
                            }
                            statusText = "Downloading ${option.title}: $progressPercent% " +
                                "(${ModelManager.fmt(done)} / ${ModelManager.fmt(total)})$etaText"
                            val now = System.currentTimeMillis()
                            if (now - lastNotify > 4000) {
                                lastNotify = now
                                notifyProgress(ctx, option.title,
                                    progressPercent, statusText)
                            }
                        }
                    }
                }
            }
            if (total > 0 && partFile.length() < total * 0.99) {
                throw IOException("Adhoora download")
            }
            return finalizeFile(ctx, option, partFile, finalFile, makeActive)
        }
    }

    private fun finalizeFile(ctx: Context, option: ModelOption, partFile: File,
                             finalFile: File, makeActive: Boolean): Boolean {
        if (!ModelManager.isValidGguf(partFile)) {
            partFile.delete()
            statusText = "Sir, download hui file kharab nikli, delete kar di. " +
                "Phir se download karo, is baar theek aayegi."
            return false
        }
        if (finalFile.exists()) finalFile.delete()
        partFile.renameTo(finalFile)
        if (makeActive) ModelManager.setActive(ctx, finalFile.name)
        Prefs.audit(ctx, "Model Manager", "Download ${option.title}",
            "${ModelManager.fmt(finalFile.length())} phone storage me")
        statusText = ""
        return true
    }

    private fun finish(ok: Boolean, msg: String, onDone: (Boolean, String) -> Unit) {
        downloading = false
        downloadingFile = ""
        progressPercent = if (ok) 100 else -1
        if (ok) statusText = ""
        android.os.Handler(android.os.Looper.getMainLooper()).post { onDone(ok, msg) }
    }

    fun cancel() { cancelRequested = true }

    /** SAF se chuni hui .gguf file ko app storage me copy karo. */
    fun importFromUri(ctx: Context, uri: Uri,
                      targetDir: File? = null, makeActive: Boolean = true,
                      onDone: (Boolean, String) -> Unit) {
        thread {
            try {
                var name = "imported-model.gguf"
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
                }
                if (!name.lowercase().endsWith(".gguf")) name += ".gguf"
                val dest = File((targetDir ?: ModelManager.modelsDir(ctx))
                    .apply { mkdirs() }, name)
                ctx.contentResolver.openInputStream(uri)?.use { ins ->
                    FileOutputStream(dest).use { out -> ins.copyTo(out, 256 * 1024) }
                } ?: throw Exception("File khul nahi payi")
                if (!ModelManager.isValidGguf(dest)) {
                    dest.delete()
                    android.os.Handler(android.os.Looper.getMainLooper())
                        .post { onDone(false, "Sir, ye sahi model file nahi hai.") }
                    return@thread
                }
                if (makeActive) ModelManager.setActive(ctx, dest.name)
                Prefs.audit(ctx, "Model Manager", "Import $name",
                    ModelManager.fmt(dest.length()))
                android.os.Handler(android.os.Looper.getMainLooper())
                    .post { onDone(true,
                        "Model import ho gaya sir: $name (${ModelManager.fmt(dest.length())})") }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper())
                    .post { onDone(false, friendlyError(e)) }
            }
        }
    }
}
