package com.priyam.assistant

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore

/**
 * Code Studio helper. Code on-device model banata hai; model na ho to templates.
 * Phone par Java/Kotlin/Python compile/APK banana included nahi hai —
 * code save/share karke PC/Android Studio me chalao. HTML/JS preview app me hota hai.
 */
object CodeStudio {
    fun extension(language: String): String = when (language.lowercase()) {
        "python" -> "py"; "kotlin" -> "kt"; "java" -> "java"
        "html" -> "html"; "javascript" -> "js"; "c" -> "c"; "c++" -> "cpp"
        else -> "txt"
    }

    fun saveCode(ctx: Context, language: String, code: String): String? = try {
        val name = "priyam_code_${System.currentTimeMillis()}.${extension(language)}"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/Priyam/Code")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use {
                it.write(code.toByteArray()) }
        }
        Prefs.audit(ctx, "Code Studio", "Save $language code", name)
        "Downloads/Priyam/Code/$name"
    } catch (e: Exception) { null }

    val templates: Map<String, String> = mapOf(
        "Python" to "# Priyam template: Fibonacci\n" +
            "def fib(n):\n    a, b = 0, 1\n    for _ in range(n):\n        print(a, end=' ')\n        a, b = b, a + b\n\nfib(10)\n",
        "Kotlin" to "// Priyam template\nfun main() {\n    println(\"Namaste sir, Priyam ready hai\")\n" +
            "    for (i in 1..5) println(\"Count: \$i\")\n}\n",
        "Java" to "// Priyam template\npublic class Main {\n    public static void main(String[] args) {\n" +
            "        System.out.println(\"Namaste sir\");\n    }\n}\n",
        "HTML" to "<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\">" +
            "<title>Priyam Page</title></head>\n<body style=\"background:#050B14;color:#22D3EE;" +
            "font-family:sans-serif;text-align:center;padding-top:60px\">\n" +
            "<h1>Namaste Sir</h1><p>Ye page Priyam ne banaya hai.</p>\n" +
            "<button onclick=\"alert('Ji sir!')\">Dabao</button>\n</body></html>\n",
        "JavaScript" to "// Priyam template\nconst naam = 'Priyam';\n" +
            "console.log(`Namaste sir, main \${naam} hoon`);\n" +
            "[1,2,3,4,5].forEach(n => console.log(n * n));\n"
    )
}
