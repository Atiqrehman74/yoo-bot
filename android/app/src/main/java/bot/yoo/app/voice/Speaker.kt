package bot.yoo.app.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Text-to-speech using the phone's built-in voice. (Cloned voice comes later via ElevenLabs.) */
object Speaker : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = mutableListOf<Pair<String, (() -> Unit)?>>()
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun init(context: Context) {
        if (tts == null) tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                val cb = utteranceId?.let { callbacks.remove(it) } ?: return
                main.post { cb() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                onDone(utteranceId)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                utteranceId?.let { callbacks.remove(it) }
            }
        })
        val queued = pending.toList()
        pending.clear()
        if (ready) {
            queued.forEach { (text, cb) -> speak(text, cb) }
        } else {
            queued.forEach { (_, cb) -> cb?.let { done -> main.post { done() } } }
        }
    }

    /** Speak [text]; [onDone] runs on the main thread when it finishes. */
    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val engine = tts
        if (engine == null || !ready) {
            pending += text to onDone
            return
        }
        val id = UUID.randomUUID().toString()
        if (onDone != null) callbacks[id] = onDone
        val result = engine.speak(text, TextToSpeech.QUEUE_ADD, null, id)
        if (result != TextToSpeech.SUCCESS) {
            callbacks.remove(id)
            onDone?.let { done -> main.post { done() } }
        }
    }

    fun stop() {
        callbacks.clear()
        tts?.stop()
    }
}
