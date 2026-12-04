package bot.yoo.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import bot.yoo.app.AppState
import bot.yoo.app.actions.PhoneActions
import bot.yoo.app.auth.AuthRepository
import bot.yoo.app.brain.BrainClient
import bot.yoo.app.brain.ChatMessage
import bot.yoo.app.voice.SpeechInput
import bot.yoo.app.voice.Speaker
import bot.yoo.app.whatsapp.Notifier
import bot.yoo.app.whatsapp.PendingReplies
import bot.yoo.app.whatsapp.WhatsAppReplier
import kotlinx.coroutines.launch

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    enum class Status { Idle, Listening, Thinking, Speaking }
    enum class Stage { Asking, Listening, Confirm }

    data class ReplyFlow(
        val incoming: PendingReplies.Incoming,
        val stage: Stage,
        val draft: String = "",
    )

    var status by mutableStateOf(Status.Idle)
        private set
    var partial by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var reply by mutableStateOf<ReplyFlow?>(null)
        private set
    var error by mutableStateOf<String?>(null)

    val messages = mutableStateListOf<ChatMessage>()

    private val speech = SpeechInput(app)

    init {
        val name = AuthRepository.currentUser?.displayName?.substringBefore(' ')?.takeIf { it.isNotBlank() }
        messages += ChatMessage(
            "assistant",
            "Hi${name?.let { " $it" } ?: ""}! Tap the orb and talk to me. I can chat, set alarms, open apps, and read your WhatsApp messages.",
        )
        viewModelScope.launch {
            PendingReplies.incoming.collect { incoming ->
                if (AppState.foreground && reply == null && status != Status.Listening) {
                    startReply(incoming, announce = true)
                }
            }
        }
    }

    // ---------------- talk to yoo.bot ----------------

    fun onOrbTap() {
        when (status) {
            Status.Listening -> speech.stop()
            Status.Speaking -> { Speaker.stop(); status = Status.Idle }
            Status.Thinking -> Unit
            Status.Idle -> listen { ask(it) }
        }
    }

    fun sendTyped(text: String) {
        if (text.isBlank() || status == Status.Thinking) return
        Speaker.stop()
        speech.cancel()
        ask(text.trim())
    }

    private fun listen(onText: (String) -> Unit) {
        Speaker.stop()
        error = null
        partial = ""
        status = Status.Listening
        speech.listen(
            onPartialText = { partial = it },
            onFinal = {
                partial = ""; level = 0f; status = Status.Idle
                onText(it)
            },
            onFail = { msg ->
                partial = ""; level = 0f; status = Status.Idle
                error = msg
                reply?.let { r -> reply = r.copy(stage = if (r.draft.isBlank()) Stage.Asking else Stage.Confirm) }
            },
            onLevel = { level = it },
        )
    }

    private fun ask(text: String) {
        messages += ChatMessage("user", text)
        status = Status.Thinking
        error = null
        viewModelScope.launch {
            try {
                val answer = BrainClient.ask(messages.toList())
                val problem = answer.action?.let { PhoneActions.execute(getApplication(), it) }
                val say = listOfNotNull(answer.say.takeIf { it.isNotBlank() }, problem).joinToString(" ").ifBlank { "Done." }
                messages += ChatMessage("assistant", say)
                speak(say)
            } catch (e: Exception) {
                status = Status.Idle
                error = e.message ?: "I couldn't reach my brain. Check your internet."
            }
        }
    }

    private fun speak(text: String, then: (() -> Unit)? = null) {
        status = Status.Speaking
        Speaker.speak(text) {
            if (status == Status.Speaking) status = Status.Idle
            then?.invoke()
        }
    }

    // ---------------- WhatsApp voice reply ----------------

    /** Opened from the "Tap to reply by voice" notification. */
    fun openReply(id: Int) {
        val incoming = PendingReplies.get(id) ?: run {
            error = "That message is no longer available."
            return
        }
        Notifier.cancel(getApplication(), id)
        startReply(incoming, announce = false)
    }

    private fun startReply(incoming: PendingReplies.Incoming, announce: Boolean) {
        speech.cancel()
        Speaker.stop()
        messages += ChatMessage("incoming", "${incoming.sender}: ${incoming.text}")
        if (incoming.replyAction == null) {
            speak("Message from ${incoming.sender}. ${incoming.text}")
            return
        }
        reply = ReplyFlow(incoming, Stage.Asking)
        val prompt = if (announce) {
            "Message from ${incoming.sender}. ${incoming.text}. Want to reply? Say your reply now, or say cancel."
        } else {
            "What should I reply to ${incoming.sender}?"
        }
        speak(prompt) { speakReply() }
    }

    /** Listen for the reply text. */
    fun speakReply() {
        val current = reply ?: return
        reply = current.copy(stage = Stage.Listening)
        listen { text ->
            val r = reply ?: return@listen
            if (isCancel(text)) {
                cancelReply()
            } else {
                reply = r.copy(stage = Stage.Confirm, draft = text)
                speak("Sending to ${r.incoming.sender}: $text. Say send, or cancel.") { listenConfirm() }
            }
        }
    }

    private fun listenConfirm() {
        if (reply?.stage != Stage.Confirm) return
        listen { text ->
            val r = reply ?: return@listen
            when {
                isYes(text) -> confirmSend()
                isCancel(text) -> cancelReply()
                else -> {
                    reply = r.copy(draft = text)
                    speak("Okay, sending: $text. Say send, or cancel.") { listenConfirm() }
                }
            }
        }
    }

    fun confirmSend() {
        val r = reply ?: return
        if (r.draft.isBlank()) return
        speech.cancel()
        Speaker.stop()
        val ok = WhatsAppReplier.send(getApplication(), r.incoming, r.draft)
        PendingReplies.remove(r.incoming.id)
        reply = null
        status = Status.Idle
        if (ok) {
            messages += ChatMessage("assistant", "Sent to ${r.incoming.sender}: \"${r.draft}\"")
            speak("Sent.")
        } else {
            messages += ChatMessage("assistant", "I couldn't send that. Please reply in WhatsApp.")
            speak("Sorry, I couldn't send it. Please reply in WhatsApp.")
        }
    }

    fun cancelReply() {
        speech.cancel()
        Speaker.stop()
        reply = null
        status = Status.Idle
        speak("Okay, not sent.")
    }

    private fun isYes(text: String): Boolean {
        val t = text.lowercase().trim()
        return listOf("send", "yes", "yeah", "yep", "ok", "okay", "sure", "haan", "han", "ji", "bhej", "ارسل", "نعم")
            .any { t == it || t.startsWith("$it ") || t.endsWith(" $it") || t.contains(" $it ") }
    }

    private fun isCancel(text: String): Boolean {
        val t = text.lowercase().trim()
        return listOf("cancel", "no", "stop", "don't send", "do not send", "nahi", "nahin", "mat", "لا", "الغاء")
            .any { t == it || t.startsWith("$it ") || t.endsWith(" $it") }
    }

    override fun onCleared() {
        speech.cancel()
        super.onCleared()
    }
}
