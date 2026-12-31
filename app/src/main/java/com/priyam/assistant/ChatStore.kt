package com.priyam.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Chat history — phone ke andar hi save (JSON file), app band karke
 * kholo to bhi rehti hai. Private mode ON ho to kuch save nahi hota.
 */
data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    val timeMs: Long,
    val attachmentName: String = "",
    val attachmentInfo: String = ""
)

data class Conversation(
    val id: String,
    var title: String,
    val createdMs: Long,
    var updatedMs: Long,
    val messages: MutableList<ChatMessage> = mutableListOf()
)

object ChatStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "chat_history.json")

    fun load(ctx: Context): MutableList<Conversation> {
        return try {
            val f = file(ctx)
            if (!f.exists()) return mutableListOf()
            val arr = JSONArray(f.readText())
            val out = mutableListOf<Conversation>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val conv = Conversation(
                    o.optString("id"), o.optString("title", "Chat"),
                    o.optLong("created"), o.optLong("updated"))
                val msgs = o.optJSONArray("messages") ?: JSONArray()
                for (j in 0 until msgs.length()) {
                    val m = msgs.getJSONObject(j)
                    conv.messages.add(ChatMessage(
                        m.optBoolean("user"), m.optString("text"), m.optLong("time"),
                        m.optString("att"), m.optString("attInfo")))
                }
                out.add(conv)
            }
            out.sortedByDescending { it.updatedMs }.toMutableList()
        } catch (e: Exception) { mutableListOf() }
    }

    fun save(ctx: Context, conversations: List<Conversation>) {
        if (Prefs.privateMode) return // private mode: kuch save nahi
        try {
            val arr = JSONArray()
            for (conv in conversations.take(100)) {
                val o = JSONObject()
                    .put("id", conv.id).put("title", conv.title)
                    .put("created", conv.createdMs).put("updated", conv.updatedMs)
                val msgs = JSONArray()
                for (m in conv.messages.takeLast(500)) {
                    msgs.put(JSONObject()
                        .put("user", m.fromUser).put("text", m.text)
                        .put("time", m.timeMs).put("att", m.attachmentName)
                        .put("attInfo", m.attachmentInfo))
                }
                o.put("messages", msgs)
                arr.put(o)
            }
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {}
    }

    fun newConversation(): Conversation {
        val now = System.currentTimeMillis()
        return Conversation("c$now", "Nayi chat", now, now)
    }
}

/** Chat me attach ki gayi file: naam, size, aur Priyam sach me kya padh sakti hai. */
data class Attachment(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mime: String,
    val isImage: Boolean,
    val extractedText: String,   // jo sach me padha gaya (khaali = nahi padh payi)
    val note: String,            // user ko sach batane ke liye
    val preview: Bitmap? = null
)

object AttachmentReader {
    private val textExts = setOf("txt", "md", "csv", "json", "xml", "log",
        "kt", "java", "py", "js", "ts", "html", "css", "c", "cpp", "h",
        "sh", "yaml", "yml", "ini", "gradle", "properties")

    fun read(ctx: Context, uri: Uri): Attachment {
        var name = "file"
        var size = 0L
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (c.moveToFirst()) {
                    if (ni >= 0) name = c.getString(ni) ?: name
                    if (si >= 0) size = c.getLong(si)
                }
            }
        } catch (e: Exception) {}
        val mime = ctx.contentResolver.getType(uri) ?: ""
        val ext = name.substringAfterLast('.', "").lowercase()
        val isImage = mime.startsWith("image/") ||
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

        if (isImage) {
            val bmp = MediaStudio.loadBitmap(ctx, uri, 900)
            return Attachment(uri, name, size, mime, true, "",
                "Photo attach hai. Main use dekh kar edit kar sakti hoon (Image Studio); " +
                "photo me kya hai ye cloud vision se tabhi bataungi jab Cloud API set ho.",
                bmp)
        }
        if (ext == "pdf" || mime == "application/pdf") {
            var pages = 0
            var preview: Bitmap? = null
            try {
                val pfd: ParcelFileDescriptor? =
                    ctx.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    val renderer = PdfRenderer(pfd)
                    pages = renderer.pageCount
                    if (pages > 0) {
                        val page = renderer.openPage(0)
                        val w = 700
                        val h = (w * page.height / maxOf(1, page.width)).coerceIn(200, 1200)
                        preview = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        preview.eraseColor(android.graphics.Color.WHITE)
                        page.render(preview, null, null,
                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                    }
                    renderer.close()
                    pfd.close()
                }
            } catch (e: Exception) {}
            return Attachment(uri, name, size, mime, false, "",
                "PDF hai, $pages page. Pehle page ki jhalak dikha rahi hoon. " +
                "Sach ye hai: PDF ke andar ka text main abhi seedha nahi padh sakti — " +
                "text chahiye to PDF ka text copy karke .txt me bhej do, wo pura padh lungi.",
                preview)
        }
        if (ext in textExts || mime.startsWith("text/") || mime == "application/json") {
            val text = try {
                ctx.contentResolver.openInputStream(uri)?.use { ins ->
                    val bytes = ins.readBytes().take(300_000).toByteArray()
                    String(bytes, Charsets.UTF_8)
                } ?: ""
            } catch (e: Exception) { "" }
            return Attachment(uri, name, size, mime, false, text,
                if (text.isNotBlank())
                    "File padh li hai sir (${text.length} akshar). Ispar sawal poochho, summary bhi dungi."
                else "File khaali lagi ya padh nahi payi.")
        }
        return Attachment(uri, name, size, mime, false, "",
            "Ye file type ($ext) main abhi seedha nahi padh sakti sir. " +
            "TXT/MD/CSV/JSON/code file bhejoge to pura padh kar jawab dungi.")
    }
}
