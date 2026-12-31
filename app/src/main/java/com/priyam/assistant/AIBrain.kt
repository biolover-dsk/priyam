package com.priyam.assistant

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * ==========================================================
 *  YE WOHI JAGAH HAI JAHA AAPKA APNA AI "CONNECT" HOGA.
 * ==========================================================
 *
 * Interface simple hai: user ne kuch bola (String) -> isse ek
 * TaskPlan (steps ki list) banani hai jo TaskExecutor chala sake.
 *
 * Abhi iske andar ek basic Gemini-based implementation di hai
 * taaki project turant chale aur demo ban sake.
 *
 * Jab aap apna advance AI jodoge, bas ye interface implement
 * karna - baaki poora system (hands, voice, executor) bina
 * kisi badlaav ke chalega.
 */
interface AIBrain {
    fun think(userCommand: String, callback: (TaskPlan?) -> Unit)
}

/**
 * Starter brain: Gemini API ko bolta hai "mujhe iss command ke
 * liye steps JSON me de do", aur jawab ko TaskPlan me convert karta hai.
 */
class GeminiBrain(private val apiKey: String) : AIBrain {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val systemPrompt = """
        Tum Priyam ho, ek Android phone assistant ka "planner".
        User jo bhi Hinglish/English me command de, usko in steps me todo:
        OPEN_APP(package), CLICK_TEXT(text), TYPE_TEXT(field_hint,value),
        SCROLL(up/down), BACK, HOME, SPEAK(text), WAIT(ms).

        SIRF is JSON format me jawab do, kuch aur mat likho:
        {
          "steps": [
            {"action":"OPEN_APP","target":"com.whatsapp","stepDescription":"WhatsApp khol raha hoon"},
            {"action":"CLICK_TEXT","target":"Riya","stepDescription":"Riya ka chat khol raha hoon"},
            {"action":"TYPE_TEXT","target":"Message","value":"10 min me aa raha hoon"},
            {"action":"CLICK_TEXT","target":"Send"}
          ]
        }

        Common package names: WhatsApp=com.whatsapp, Instagram=com.instagram.android,
        YouTube=com.google.android.youtube, Chrome=com.android.chrome,
        Camera=com.android.camera, Gallery=com.google.android.apps.photos,
        Phone/Dialer=com.android.dialer, Settings=com.android.settings.
    """.trimIndent()

    override fun think(userCommand: String, callback: (TaskPlan?) -> Unit) {
        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey"

        val body = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", "$systemPrompt\n\nUser command: $userCommand")
                ))
            ))
        }

        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(null)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val raw = response.body?.string() ?: return callback(null)
                    val text = JSONObject(raw)
                        .getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts").getJSONObject(0)
                        .getString("text")
                        .trim()
                        .removePrefix("```json").removePrefix("```").removeSuffix("```")

                    val json = JSONObject(text)
                    val stepsArray = json.getJSONArray("steps")
                    val steps = mutableListOf<Task>()
                    for (i in 0 until stepsArray.length()) {
                        val s = stepsArray.getJSONObject(i)
                        steps.add(
                            Task(
                                action = ActionType.valueOf(s.getString("action")),
                                target = s.optString("target", null),
                                value = s.optString("value", null),
                                stepDescription = s.optString("stepDescription", "")
                            )
                        )
                    }
                    callback(TaskPlan(userCommand, steps))
                } catch (e: Exception) {
                    callback(null)
                }
            }
        })
    }
}
