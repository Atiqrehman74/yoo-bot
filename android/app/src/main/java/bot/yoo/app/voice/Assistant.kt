package bot.yoo.app.voice

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import bot.yoo.app.AppState
import bot.yoo.app.Prefs
import bot.yoo.app.actions.PhoneActions
import bot.yoo.app.auth.AuthRepository
import bot.yoo.app.brain.BrainClient
import bot.yoo.app.brain.ChatMessage
import bot.yoo.app.screen.ScreenAgent
import bot.yoo.app.screen.YooAccessibility
import bot.yoo.app.whatsapp.Notifier
import bot.yoo.app.whatsapp.PendingReplies
import bot.yoo.app.whatsapp.WhatsAppReplier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * yoo.bot's one voice engine. The app screen, the always-on background service and the
 * floating orb all use this, so there is only ever one thing using the microphone.
 *
 * Modes:
 *  - Manual:   always-on is off; tap the orb to talk.
 *  - Active:   always-on, listening all the time until the user says "terminate".
 *  - Sleeping: always-on, resting; only the offline "hey yoo" wake word is listening.
 */
object Assistant {

    enum class Status { Idle, Listening, Thinking, Speaking, Working }
    enum class Mode { Manual, Active, Sleeping }
    enum class Stage { Asking, Listening, Confirm }

    data class ReplyFlow(
        val incoming: PendingReplies.Incoming,
        val stage: Stage,
        val draft: String = "",
    )

    var status by mutableStateOf(Status.Idle)
        private set
    var mode by mutableStateOf(Mode.Manual)
        private set
    var partial by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var reply by mutableStateOf<ReplyFlow?>(null)
        private set
    var error by mutableStateOf<String?>(null)

    /** The screen task being worked on, if any. */
    var task by mutableStateOf<String?>(null)
        private set

    val messages = mutableStateListOf<ChatMessage>()

    /** The background service listens to this to update its notification. */
    var onModeChanged: ((Mode) -> Unit)? = null

    private lateinit var app: Context
    private val scope = MainScope()
    private val main = Handler(Looper.getMainLooper())
    private val speech by lazy { SpeechInput(app) }
    private var job: Job? = null
    private var listenErrors = 0

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        scope.launch {
            PendingReplies.incoming.collect { onIncoming(it) }
        }
    }

    fun ensureGreeting() {
        if (messages.isNotEmpty()) return
        val who = title().takeIf { it.isNotEmpty() }
        messages += ChatMessage(
            "assistant",
            "Hi${who?.let { " $it" } ?: ""}! Tap the orb and talk to me. I can chat, set alarms, open apps, " +
                "read your WhatsApp messages and use your screen for you.",
        )
    }

    // ---------------- how yoo.bot addresses you ----------------

    /** "sir", "madam", the first name, or "". */
    fun title(): String = when (Prefs.address(app)) {
        Prefs.ADDRESS_SIR -> "sir"
        Prefs.ADDRESS_MADAM -> "madam"
        else -> AuthRepository.currentUser?.displayName?.substringBefore(' ')?.trim().orEmpty()
    }

    /** "Yes" + "?" -> "Yes sir?" */
    private fun addr(start: String, end: String = ""): String {
        val t = title()
        return if (t.isEmpty()) "$start$end" else "$start $t$end"
    }

    private fun addressForBrain(): String = when (Prefs.address(app)) {
        Prefs.ADDRESS_SIR, Prefs.ADDRESS_MADAM -> Prefs.address(app)
        else -> ""
    }

    // ---------------- always-on modes ----------------

    private fun changeMode(m: Mode) {
        if (mode == m) return
        mode = m
        onModeChanged?.invoke(m)
    }

    /** Called when the always-on service starts. */
    fun startAlwaysOn() {
        if (mode != Mode.Manual) return
        stopEverything()
        changeMode(Mode.Active)
        listenErrors = 0
        speak(addr("I'm listening", ".") + " Say terminate when you want me to rest.") { afterTurn() }
    }

    /** Called when the always-on service stops. */
    fun stopAlwaysOn() {
        changeMode(Mode.Manual)
        stopEverything()
    }

    /** "hey yoo" was heard (or the orb was tapped while resting). */
    fun wake() {
        if (mode == Mode.Manual) return
        stopEverything()
        changeMode(Mode.Active)
        listenErrors = 0
        speak(addr("Yes", "?")) { afterTurn() }
    }

    /** "terminate": rest until "hey yoo". */
    fun sleep(announce: Boolean = true) {
        if (mode == Mode.Manual) return
        stopEverything()
        changeMode(Mode.Sleeping)
        if (announce) {
            val say = addr("Okay", ".") + " Say hey yoo when you need me."
            messages += ChatMessage("assistant", say)
            speak(say) { afterTurn() }
        } else {
            afterTurn()
        }
    }

    private fun stopEverything() {
        job?.cancel()
        job = null
        WakeWord.stop()
        speech.cancel()
        Speaker.stop()
        task = null
        partial = ""
        level = 0f
        status = Status.Idle
    }

    /** What to do when a turn is finished. */
    private fun afterTurn() {
        if (status != Status.Idle || reply != null) return
        when (mode) {
            Mode.Active -> listenActive()
            Mode.Sleeping -> startWakeWord()
            Mode.Manual -> Unit
        }
    }

    private fun startWakeWord() {
        if (mode != Mode.Sleeping || status != Status.Idle) return
        WakeWord.start(app, onWake = { if (mode == Mode.Sleeping) wake() }, onUnavailable = { error = it })
    }

    // ---------------- talking ----------------

    /** In-app orb and floating orb. */
    fun onOrbTap() {
        error = null
        when (status) {
            Status.Speaking -> {
                Speaker.stop()
                status = Status.Idle
                afterTurn()
            }
            Status.Thinking, Status.Working -> cancelWork()
            Status.Listening -> if (mode == Mode.Active && reply == null) sleep() else speech.stop()
            Status.Idle -> when (mode) {
                Mode.Sleeping -> wake()
                Mode.Active -> listenActive()
                Mode.Manual -> listen { handleText(it) }
            }
        }
    }

    fun sendTyped(text: String) {
        if (text.isBlank() || status == Status.Thinking || status == Status.Working) return
        Speaker.stop()
        speech.cancel()
        WakeWord.stop()
        status = Status.Idle
        handleText(text.trim())
    }

    private fun listen(
        quiet: Boolean = false,
        onFail: ((String, Int) -> Unit)? = null,
        onText: (String) -> Unit,
    ) {
        Speaker.stop()
        WakeWord.stop()
        partial = ""
        status = Status.Listening
        speech.listen(
            onPartialText = { partial = it },
            onFinal = {
                partial = ""; level = 0f; status = Status.Idle
                onText(it)
            },
            onFail = { msg, code ->
                partial = ""; level = 0f; status = Status.Idle
                if (onFail != null) onFail(msg, code) else error = msg
            },
            onLevel = { level = it },
            quiet = quiet,
        )
    }

    /** The always-on loop: listen, answer, listen again. */
    private fun listenActive() {
        if (mode != Mode.Active || reply != null || status != Status.Idle) return
        listen(
            quiet = true,
            onFail = { msg, code ->
                if (mode == Mode.Active) {
                    if (SpeechInput.isSilence(code)) {
                        listenErrors = 0
                        main.postDelayed({ listenActive() }, 200)
                    } else {
                        listenErrors++
                        if (listenErrors >= 5) {
                            error = msg
                            sleep(announce = false)
                        } else {
                            main.postDelayed({ listenActive() }, 1500L * listenErrors)
                        }
                    }
                }
            },
        ) { text ->
            listenErrors = 0
            handleText(text)
        }
    }

    private fun handleText(text: String) {
        val t = normalize(text)
        if (mode != Mode.Manual && isTerminate(t)) {
            messages += ChatMessage("user", text)
            sleep()
            return
        }
        if (isWakePhrase(t)) {
            speak(addr("Yes", "?")) { afterTurn() }
            return
        }
        ask(text)
    }

    private fun ask(text: String) {
        messages += ChatMessage("user", text)
        status = Status.Thinking
        error = null
        job = scope.launch {
            try {
                val answer = BrainClient.ask(messages.toList(), addressForBrain())
                val action = answer.action
                if (action?.optString("type") == "screen_task") {
                    val goal = action.optString("goal").ifBlank { text }
                    val say = answer.say.ifBlank { addr("On it", ".") }
                    messages += ChatMessage("assistant", say)
                    speak(say) { runScreenTask(goal) }
                    return@launch
                }
                val problem = action?.let { PhoneActions.execute(app, it) }
                val say = listOfNotNull(answer.say.takeIf { it.isNotBlank() }, problem)
                    .joinToString(" ").ifBlank { "Done." }
                messages += ChatMessage("assistant", say)
                speak(say) { afterTurn() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "I couldn't reach my brain. Check your internet."
                status = Status.Idle
                error = msg
                if (mode != Mode.Manual) speak("Sorry. $msg") { afterTurn() }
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

    private fun cancelWork() {
        val wasTask = task != null
        stopEverything()
        val say = if (wasTask) addr("Okay", ", I stopped.") else addr("Okay", ".")
        messages += ChatMessage("assistant", say)
        speak(say) { afterTurn() }
    }

    // ---------------- screen control ----------------

    private fun runScreenTask(goal: String) {
        val svc = YooAccessibility.instance
        if (svc == null) {
            val say = "To use your screen, please turn on yoo.bot in Accessibility settings. I'm opening it now."
            messages += ChatMessage("assistant", say)
            speak(say) {
                runCatching {
                    app.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                afterTurn()
            }
            return
        }
        WakeWord.stop()
        speech.cancel()
        task = goal
        status = Status.Working
        job = scope.launch {
            val history = mutableListOf<String>()
            var finalSay = addr("Sorry", ", I couldn't finish that.")
            try {
                for (i in 1..ScreenAgent.MAX_STEPS) {
                    val screen = withContext(Dispatchers.Default) { svc.snapshot() }
                    val step = BrainClient.agentStep(goal, screen.text, history, addressForBrain())
                    if (step.type == "done" || step.type == "fail") {
                        finalSay = step.say.ifBlank { if (step.type == "done") "Done." else "I couldn't do that." }
                        break
                    }
                    if (step.type == "ask") {
                        val question = step.say.ifBlank { "Should I go ahead?" }
                        val yes = askYesNo(question)
                        if (!yes) {
                            finalSay = addr("Okay", ", I stopped.")
                            break
                        }
                        history += "$i. Asked the user \"$question\" and they said YES. Go ahead with that step now."
                        status = Status.Working
                        continue
                    }
                    if (step.say.isNotBlank()) partial = step.say
                    val result = withContext(Dispatchers.Default) { ScreenAgent.perform(svc, step.json, screen, app) }
                    history += "$i. ${ScreenAgent.describe(step.json)} -> $result"
                    delay(if (step.type == "open_app" || step.type == "wait") 2200L else 1300L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finalSay = e.message ?: "Something went wrong while using the screen."
            }
            task = null
            partial = ""
            status = Status.Idle
            messages += ChatMessage("assistant", finalSay)
            speak(finalSay) { afterTurn() }
        }
    }

    private suspend fun askYesNo(question: String): Boolean = suspendCancellableCoroutine { cont ->
        messages += ChatMessage("assistant", question)
        speak(question) {
            listen(onFail = { _, _ -> if (cont.isActive) cont.resume(false) }) { text ->
                messages += ChatMessage("user", text)
                if (cont.isActive) cont.resume(isYes(text) && !isCancel(text))
            }
        }
        cont.invokeOnCancellation {
            main.post {
                speech.cancel()
                Speaker.stop()
            }
        }
    }

    // ---------------- WhatsApp voice reply ----------------

    private fun onIncoming(incoming: PendingReplies.Incoming) {
        val inApp = AppState.foreground
        if (!inApp && mode == Mode.Manual) return
        if (!inApp && !Prefs.speakInBackground(app)) return
        if (reply != null || status == Status.Thinking || status == Status.Working || status == Status.Speaking) return
        if (status == Status.Listening && partial.isNotBlank()) return
        Notifier.cancel(app, incoming.id)
        startReply(incoming, announce = true)
    }

    /** Opened from the "Tap to reply by voice" notification. */
    fun openReply(id: Int) {
        val incoming = PendingReplies.get(id) ?: run {
            error = "That message is no longer available."
            return
        }
        Notifier.cancel(app, id)
        startReply(incoming, announce = false)
    }

    private fun startReply(incoming: PendingReplies.Incoming, announce: Boolean) {
        job?.cancel()
        WakeWord.stop()
        speech.cancel()
        Speaker.stop()
        status = Status.Idle
        messages += ChatMessage("incoming", "${incoming.sender}: ${incoming.text}")
        if (incoming.replyAction == null) {
            speak("Message from ${incoming.sender}. ${incoming.text}") { afterTurn() }
            return
        }
        reply = ReplyFlow(incoming, Stage.Asking)
        val prompt = if (announce) {
            addr("Message for you", ".") + " From ${incoming.sender}: ${incoming.text}. Want to reply? Say your reply now, or say cancel."
        } else {
            "What should I reply to ${incoming.sender}?"
        }
        speak(prompt) { speakReply() }
    }

    /** Listen for the reply text. */
    fun speakReply() {
        val current = reply ?: return
        reply = current.copy(stage = Stage.Listening)
        listen(onFail = { msg, _ -> replyNotHeard(msg) }) { text ->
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
        listen(onFail = { msg, _ -> replyNotHeard(msg) }) { text ->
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

    private fun replyNotHeard(msg: String) {
        val r = reply ?: return
        if (mode == Mode.Manual) {
            error = msg
            reply = r.copy(stage = if (r.draft.isBlank()) Stage.Asking else Stage.Confirm)
        } else {
            // Hands-free: don't leave the reply hanging. It stays in WhatsApp.
            reply = null
            speak(addr("Okay", ", I'll leave it for now.")) { afterTurn() }
        }
    }

    fun confirmSend() {
        val r = reply ?: return
        if (r.draft.isBlank()) return
        speech.cancel()
        Speaker.stop()
        val ok = WhatsAppReplier.send(app, r.incoming, r.draft)
        PendingReplies.remove(r.incoming.id)
        reply = null
        status = Status.Idle
        if (ok) {
            messages += ChatMessage("assistant", "Sent to ${r.incoming.sender}: \"${r.draft}\"")
            speak("Sent.") { afterTurn() }
        } else {
            messages += ChatMessage("assistant", "I couldn't send that. Please reply in WhatsApp.")
            speak("Sorry, I couldn't send it. Please reply in WhatsApp.") { afterTurn() }
        }
    }

    fun cancelReply() {
        speech.cancel()
        Speaker.stop()
        reply = null
        status = Status.Idle
        speak("Okay, not sent.") { afterTurn() }
    }

    // ---------------- words ----------------

    private fun normalize(text: String) =
        text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").replace(Regex("\\s+"), " ").trim()

    private val SLEEP_WORDS = setOf(
        "terminate", "go to sleep", "stop listening", "sleep now", "take rest", "rest now",
        "band karo", "bas karo", "so jao",
    )

    private fun isTerminate(t: String) = t.contains("terminate") || t in SLEEP_WORDS

    private fun isWakePhrase(t: String) =
        t in setOf("hey you", "hey yoo", "hey yo", "hey u", "hi you", "hey you bot", "hey yoo bot", "hey yo bot")

    private fun isYes(text: String): Boolean {
        val t = normalize(text)
        return listOf("send", "yes", "yeah", "yep", "ok", "okay", "sure", "go ahead", "do it", "haan", "han", "ji", "bhej", "ارسل", "نعم")
            .any { t == it || t.startsWith("$it ") || t.endsWith(" $it") || t.contains(" $it ") }
    }

    private fun isCancel(text: String): Boolean {
        val t = normalize(text)
        return listOf("cancel", "no", "stop", "don't", "dont", "do not", "nahi", "nahin", "mat", "لا", "الغاء")
            .any { t == it || t.startsWith("$it ") || t.endsWith(" $it") }
    }
}
