package com.priyam.assistant

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import java.io.File

/**
 * ON-DEVICE IMAGE GENERATION — stable-diffusion.cpp (open source, user ki
 * permission se joda gaya) + DreamShaper-7 LCM model phone storage me.
 * Koi cloud nahi, koi fake image nahi. Ek time par ek hi heavy model RAM me:
 * generation se pehle brain (LLM) unload hota hai, baad me image context free.
 */
object ImageModelCatalog {
    val option = ModelOption(
        id = "dreamshaper7-lcm",
        title = "DreamShaper 7 LCM (Realistic Image Model)",
        fileName = "dreamshaper-7-lcm-q4_0.gguf",
        url = "https://huggingface.co/darkmaniac7/TokForge-DreamShaper-LCM-GGUF-q4" +
            "/resolve/main/dreamshaper-7-lcm-q4_0.gguf",
        approxBytes = 1_625_041_920L,
        note = "~1.63 GB storage. Realistic photo jaisi image, tez LCM model " +
            "(4-8 chakkar). Ek baar Wi-Fi par download, phir bina internet image banegi."
    )
}

object ImageEngine {
    private var libLoaded = false
    val generating = mutableStateOf(false)
    val progressStep = mutableStateOf(0)
    val progressTotal = mutableStateOf(0)
    val statusText = mutableStateOf("")

    init {
        try { System.loadLibrary("priyam_image"); libLoaded = true }
        catch (e: Throwable) { libLoaded = false }
    }

    private external fun nativeGenerate(
        modelPath: String, prompt: String, negative: String,
        width: Int, height: Int, steps: Int, cfg: Float, seed: Long,
        initRgb: ByteArray?, initW: Int, initH: Int, strength: Float
    ): ByteArray?
    private external fun nativeCancel()
    private external fun nativeLastError(): String

    /** Native progress callback (sampling step). */
    @Suppress("unused")
    fun onNativeProgress(step: Int, total: Int) {
        progressStep.value = step
        if (total > 0) progressTotal.value = total
        statusText.value = "Image ban rahi hai sir... step $step/$total"
    }

    fun imageModelsDir(ctx: Context): File =
        File(ctx.filesDir, "image_models").apply { mkdirs() }

    fun modelFile(ctx: Context): File? {
        val f = File(imageModelsDir(ctx), ImageModelCatalog.option.fileName)
        if (f.exists() && f.length() > 100_000_000) return f
        // Import kiya hua koi bhi .gguf image model chalega
        return imageModelsDir(ctx).listFiles()
            ?.filter { it.name.endsWith(".gguf") && it.length() > 100_000_000 }
            ?.maxByOrNull { it.length() }
    }

    fun isReady(ctx: Context): Boolean = libLoaded && modelFile(ctx) != null
    fun enginePresent(): Boolean = libLoaded

    fun cancel() {
        if (libLoaded) try { nativeCancel() } catch (e: Throwable) {}
        statusText.value = "Rok raha hoon sir..."
    }

    /**
     * Image banao. callback main thread par: (bitmap, errorHinglish).
     * initBitmap diya to img2img (strength kam = chehra/photo zyada bachega).
     */
    fun generate(
        ctx: Context, prompt: String, negative: String,
        width: Int, height: Int, steps: Int, cfg: Float, seed: Long,
        initBitmap: Bitmap? = null, strength: Float = 0.45f,
        callback: (Bitmap?, String?) -> Unit
    ) {
        fun post(b: Bitmap?, e: String?) =
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(b, e) }
        if (!libLoaded) {
            post(null, "Sir, image engine is build me load nahi hua. App dobara install karke dekho.")
            return
        }
        val model = modelFile(ctx)
        if (model == null) {
            post(null, "Sir, pehle image model download karo (1.63 GB, Wi-Fi par). " +
                "Neeche Download wala button hai.")
            return
        }
        if (generating.value) {
            post(null, "Sir, ek image pehle se ban rahi hai. Wo ho jaye, phir dusri banata hoon.")
            return
        }
        generating.value = true
        progressStep.value = 0
        progressTotal.value = steps
        statusText.value = "Model load ho raha hai sir... (pehli baar thoda time lagega)"
        AppState.status.value = "Working"
        Thread {
            var bmp: Bitmap? = null
            var error: String? = null
            try {
                // Ek time par ek heavy model: brain RAM se hatao
                LocalLLM.unload(ctx)
                var initRgb: ByteArray? = null
                var iw = 0; var ih = 0
                if (initBitmap != null) {
                    val scaled = Bitmap.createScaledBitmap(initBitmap, width, height, true)
                    iw = width; ih = height
                    val pixels = IntArray(iw * ih)
                    scaled.getPixels(pixels, 0, iw, 0, 0, iw, ih)
                    initRgb = ByteArray(iw * ih * 3)
                    for (i in pixels.indices) {
                        initRgb[i * 3] = ((pixels[i] shr 16) and 0xFF).toByte()
                        initRgb[i * 3 + 1] = ((pixels[i] shr 8) and 0xFF).toByte()
                        initRgb[i * 3 + 2] = (pixels[i] and 0xFF).toByte()
                    }
                }
                val rgb = nativeGenerate(model.absolutePath, prompt, negative,
                    width, height, steps, cfg, seed, initRgb, iw, ih, strength)
                if (rgb != null && rgb.size >= width * height * 3) {
                    val pixels = IntArray(width * height)
                    for (i in pixels.indices) {
                        val r = rgb[i * 3].toInt() and 0xFF
                        val g = rgb[i * 3 + 1].toInt() and 0xFF
                        val b = rgb[i * 3 + 2].toInt() and 0xFF
                        pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    bmp = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
                } else {
                    val nativeErr = try { nativeLastError() } catch (e: Throwable) { "" }
                    error = when {
                        nativeErr.contains("cancel", true) ->
                            "Theek hai sir, image banana rok diya."
                        nativeErr.contains("memory", true) || nativeErr.contains("alloc", true) ->
                            "Sir, phone ki RAM kam pad gayi. Dusri apps band karke, " +
                            "Fast mode + Square 512 par phir try karo."
                        nativeErr.contains("load", true) ->
                            "Sir, image model load nahi hua — file adhoori/corrupt ho sakti hai. " +
                            "Model delete karke Wi-Fi par dobara download karo."
                        else -> "Sir, image nahi ban payi. Fast mode par phir try karo. " +
                            if (nativeErr.isNotBlank()) "(${nativeErr.take(120)})" else ""
                    }
                }
            } catch (e: OutOfMemoryError) {
                error = "Sir, RAM kam pad gayi. Dusri apps band karke Fast mode par try karo."
            } catch (e: Throwable) {
                error = "Sir, image banate time gadbad hui: ${e.message}. Phir try karo."
            }
            generating.value = false
            statusText.value = if (bmp != null) "Image ready hai sir." else ""
            AppState.status.value = if (PriyamVoiceService.running) "Listening" else "Idle"
            Prefs.audit(ctx, "Image Gen",
                if (bmp != null) "Image bani ${width}x$height steps=$steps" else "Image fail",
                prompt.take(80))
            post(bmp, error)
        }.start()
    }
}
