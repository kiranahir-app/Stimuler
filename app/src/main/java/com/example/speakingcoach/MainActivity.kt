package com.example.speakingcoach

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CoachResponse(
    val reply: String,
    val correctedSentence: String,
    val tip: String,
    val fillerCount: Int
)

class OpenRouterCoachClient(private val apiKey: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val systemPrompt = """
        You are a friendly, natural English speaking coach (like a live tutor).
        When the user speaks a sentence:
        1. Reply conversationally in 1-2 short sentences to keep the conversation going.
        2. Provide a more natural/grammatically corrected version of what they said.
        3. Give one brief tip (max 12 words). If their sentence was already great, say "Great phrasing!".
        4. Count filler words (um, uh, like, basically, actually).

        Respond ONLY with valid JSON using this exact schema:
        {
          "reply": "string",
          "corrected_sentence": "string",
          "tip": "string",
          "filler_count": 0
        }
    """.trimIndent()

    suspend fun evaluateSpeech(userTranscript: String): Result<CoachResponse> =
        withContext(Dispatchers.IO) {
            try {
                val messages = JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userTranscript))
                }

                val payload = JSONObject().apply {
                    put("model", "openrouter/free")
                    put("messages", messages)
                    put("temperature", 0.4)
                    put(
                        "response_format",
                        JSONObject().put("type", "json_object")
                    )
                }

                val request = Request.Builder()
                    .url("https://openrouter.ai/api/v1/chat/completions")
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            Exception("OpenRouter error ${response.code}:$bodyStr")
                        )
                    }

                    val root = JSONObject(bodyStr)
                    val content = root.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                        .trim()

                    // Strip markdown code fences if a free model wraps the JSON
                    val cleanJson = content
                        .removePrefix("```json")
                        .removePrefix("```")
                        .removeSuffix("```")
                        .trim()

                    val parsed = JSONObject(cleanJson)
                    Result.success(
                        CoachResponse(
                            reply = parsed.optString("reply", "Tell me more!"),
                            correctedSentence = parsed.optString("corrected_sentence", userTranscript),
                            tip = parsed.optString("tip", ""),
                            fillerCount = parsed.optInt("filler_count", 0)
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
