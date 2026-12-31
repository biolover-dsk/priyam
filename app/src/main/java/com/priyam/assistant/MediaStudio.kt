package com.priyam.assistant

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer

/**
 * Image/Video Studio (Part 1, honest scope):
 * - Photo filters/enhance (brightness/contrast/saturation), rotate, square crop, gallery save.
 *   Filter-based hai isliye face bilkul change nahi hota.
 * - Video info, frame/thumbnail save, MediaMuxer se trim (seconds).
 * On-device AI image generation = baad ka part (phone par heavy/slow, face-preservation mushkil). Koi cloud nahi.
 */
object MediaStudio {

    fun loadBitmap(ctx: Context, uri: Uri, maxSize: Int = 1600): Bitmap? = try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (opts.outWidth / sample > maxSize || opts.outHeight / sample > maxSize) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    } catch (e: Exception) { null }

    fun applyFilters(src: Bitmap, brightness: Float, contrast: Float, saturation: Float,
                     rotateDeg: Float, squareCrop: Boolean): Bitmap {
        var bmp = src
        if (squareCrop) {
            val side = minOf(bmp.width, bmp.height)
            bmp = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        }
        if (rotateDeg != 0f) {
            val m = Matrix().apply { postRotate(rotateDeg) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix()
        cm.setSaturation(saturation)
        val scale = contrast
        val translate = brightness * 255f + (1f - contrast) * 127.5f
        val contrastMatrix = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f))
        cm.postConcat(contrastMatrix)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(bmp, 0f, 0f, paint)
        return out
    }

    fun saveImage(ctx: Context, bmp: Bitmap): String? { return try {
        val name = "Priyam_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Priyam")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null
        ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        Prefs.audit(ctx, "Image Studio", "Save photo", name)
        name
    } catch (e: Exception) { null } }

    data class VideoInfo(val durationSec: Long, val width: Int, val height: Int, val frame: Bitmap?)

    fun videoInfo(ctx: Context, uri: Uri): VideoInfo? = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, uri)
        val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) / 1000
        val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val frame = r.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        r.release()
        VideoInfo(dur, w, h, frame)
    } catch (e: Exception) { null }

    /** MediaMuxer trim: startSec se endSec tak ke samples copy (re-encode nahi, fast). */
    fun trimVideo(ctx: Context, uri: Uri, startSec: Long, endSec: Long): String? {
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            val outFile = File(ctx.cacheDir, "priyam_trim_${System.currentTimeMillis()}.mp4")
            extractor = MediaExtractor()
            extractor.setDataSource(ctx, uri, null)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackMap = mutableMapOf<Int, Int>()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    extractor.selectTrack(i)
                    trackMap[i] = muxer.addTrack(format)
                }
            }
            if (trackMap.isEmpty()) return null
            extractor.seekTo(startSec * 1_000_000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var firstPts = -1L
            while (true) {
                val track = extractor.sampleTrackIndex
                if (track < 0) break
                val pts = extractor.sampleTime
                if (pts > endSec * 1_000_000) break
                if (firstPts < 0) firstPts = pts
                info.offset = 0
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                info.presentationTimeUs = pts - firstPts
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                    MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                val m = muxer; trackMap[track]?.let { m?.writeSampleData(it, buffer, info) }
                extractor.advance()
            }
            muxer?.stop(); muxer?.release(); muxer = null
            extractor?.release(); extractor = null

            // Gallery (Movies/Priyam) me copy
            val name = "Priyam_trim_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= 29)
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Priyam")
            }
            val outUri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            ctx.contentResolver.openOutputStream(outUri)?.use { os ->
                outFile.inputStream().use { it.copyTo(os) }
            }
            outFile.delete()
            Prefs.audit(ctx, "Video Studio", "Trim $startSec-$endSec sec", name)
            name
        } catch (e: Exception) {
            try { muxer?.release() } catch (_: Exception) {}
            try { extractor?.release() } catch (_: Exception) {}
            null
        }
    }
}
