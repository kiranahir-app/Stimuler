package com.example.speakingcoach

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

class OpenRouterAuthManager {

    private val client = OkHttpClient()

    suspend fun authenticate(context: Context): Result<String> = withContext(Dispatchers.IO) {
        var serverSocket: ServerSocket? = null
        try {
            // 1. Generate PKCE verifier and S256 challenge
            val randomBytes = ByteArray(32)
            SecureRandom().nextBytes(randomBytes)
            val codeVerifier = Base64.encodeToString(
                randomBytes,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            val codeChallenge = Base64.encodeToString(
                digest,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )

            // 2. Start a temporary localhost server on any free port
            serverSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
            serverSocket.soTimeout = 180_000 // 3 minutes timeout
            val port = serverSocket.localPort
            val callbackUrl = "http://127.0.0.1:$port/callback"

            // 3. Open OpenRouter login in the phone's browser
            val encodedCallback = URLEncoder.encode(callbackUrl, "UTF-8")
            val authUrl = "https://openrouter.ai/auth" +
                "?callback_url=$encodedCallback" +
                "&code_challenge=$codeChallenge" +
                "&code_challenge_method=S256"

            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }

            // 4. Wait for OpenRouter to redirect back with ?code=...
            val socket = serverSocket.accept()
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine().orEmpty()

            val html = """
                <html><body style="font-family:sans-serif;text-align:center;padding:40px;">
                <h2>Connected!</h2>
                <p>You can close this tab and return to the Speaking Coach app.</p>
                </body></html>
            """.trimIndent()
            val response = "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nConnection: close\r\n\r\n$html"
            socket.getOutputStream().write(response.toByteArray())
            socket.getOutputStream().flush()
            socket.close()

            val path = requestLine.split(" ").getOrNull(1).orEmpty()
            val code = Uri.parse("http://127.0.0.1$path").getQueryParameter("code")
                ?: return@withContext Result.failure(Exception("Authorization cancelled or missing code."))

            // 5. Exchange the code for the user's OpenRouter API key (with retry)
            val payload = JSONObject().apply {
                put("code", code)
                put("code_verifier", codeVerifier)
                put("code_challenge_method", "S256")
            }

            val exchangeRequest = Request.Builder()
                .url("https://openrouter.ai/api/v1/auth/keys")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            var lastError: Exception? = null
            for (attempt in 1..5) {
                try {
                    client.newCall(exchangeRequest).execute().use { res ->
                        val body = res.body?.string().orEmpty()
                        if (!res.isSuccessful) {
                            return@withContext Result.failure(
                                Exception("Auth exchange failed (${res.code}): $body")
                            )
                        }
                        val apiKey = JSONObject(body).optString("key", "")
                        if (apiKey.isBlank()) {
                            return@withContext Result.failure(
                                Exception("No API key returned by OpenRouter.")
                            )
                        }
                        return@withContext Result.success(apiKey)
                    }
                } catch (e: IOException) {
                    lastError = e
                    delay(2000)
                }
            }
            Result.failure(lastError ?: Exception("Network error during key exchange."))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
        }
    }
}
