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
 * Talks to the yoo.bot backend on Vercel, which calls the AI model through OpenRouter.
 * The OpenRouter key stays on the server, never inside the APK.
 */
object BrainClient {

    data class Reply(val say: String, val action: JSONObject?)

    /** One next step for a screen task. */
    data class Step(val type: String, val json: JSONObject, val say: String)

    /** [address] is "sir", "madam" or "" (use the name). */
    suspend fun ask(history: List<ChatMessage>, address: String = ""): Reply {
        val body = JSONObject()
            .put("messages", JSONArray().apply {
                history.filter { it.role == "user" || it.role == "assistant" }.takeLast(20).forEach {
                    put(JSONObject().put("role", it.role).put("content", it.text))
                }
            })
            .put("context", context(address))
        val json = post("/api/chat", body)
        return Reply(json.optString("say"), json.optJSONObject("action"))
    }

    /** Ask the screen agent what to do next on the current screen. */
    suspend fun agentStep(goal: String, screen: String, history: List<String>, address: String = ""): Step {
        val body = JSONObject()
            .put("goal", goal)
            .put("screen", screen)
            .put("history", JSONArray(history.takeLast(15)))
            .put("context", context(address))
        val json = post("/api/agent", body)
        val step = json.optJSONObject("step") ?: JSONObject().put("type", "fail")
        val say = json.optString("say").ifBlank { step.optString("say") }
        return Step(step.optString("type", "fail"), step, say)
    }

    private fun context(address: String) = JSONObject()
        .put("now", ZonedDateTime.now().toString())
        .put("timezone", TimeZone.getDefault().id)
        .put("locale", Locale.getDefault().toLanguageTag())
        .put("address", address)

    private suspend fun post(path: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val token = AuthRepository.idToken() ?: throw IOException("Please sign in again.")
        val url = URL(BuildConfig.YOO_API_BASE.trimEnd('/') + path)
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
            json ?: throw IOException("yoo.bot server sent a bad answer.")
        } finally {
            conn.disconnect()
        }
    }
}
