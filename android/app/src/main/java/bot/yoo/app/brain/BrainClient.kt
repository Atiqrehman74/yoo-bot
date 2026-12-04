package bot.yoo.app.brain

import bot.yoo.app.BuildConfig
import bot.yoo.app.auth.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.util.Locale
import java.util.TimeZone

data class ChatMessage(val role: String, val text: String)

/**
 * Talks to the yoo.bot backend (/api/chat on Vercel), which calls the AI model through OpenRouter.
 * The OpenRouter key stays on the server, never inside the APK.
 */
object BrainClient {

    data class Reply(val say: String, val action: JSONObject?)

    suspend fun ask(history: List<ChatMessage>): Reply = withContext(Dispatchers.IO) {
        val token = AuthRepository.idToken() ?: throw IOException("Please sign in again.")
        val url = URL(BuildConfig.YOO_API_BASE.trimEnd('/') + "/api/chat")
        val body = JSONObject()
            .put("messages", JSONArray().apply {
                history.filter { it.role == "user" || it.role == "assistant" }.takeLast(20).forEach {
                    put(JSONObject().put("role", it.role).put("content", it.text))
                }
            })
            .put("context", JSONObject()
                .put("now", ZonedDateTime.now().toString())
                .put("timezone", TimeZone.getDefault().id)
                .put("locale", Locale.getDefault().toLanguageTag()))

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299) {
                throw IOException(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "yoo.bot server error ($code).")
            }
            if (json == null) throw IOException("yoo.bot server sent a bad answer.")
            Reply(json.optString("say"), json.optJSONObject("action"))
        } finally {
            conn.disconnect()
        }
    }
}
