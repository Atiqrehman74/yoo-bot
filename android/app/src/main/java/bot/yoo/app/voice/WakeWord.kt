package bot.yoo.app.voice

import android.content.Context
import android.util.Log
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/**
 * Offline "hey yoo" detector (Vosk, runs fully on the phone, nothing is sent anywhere).
 * Only listens for a tiny set of phrases, so it is light on battery.
 * The speech model ships inside the APK (assets/model-en-us), added by the GitHub build.
 */
object WakeWord {
    private const val TAG = "WakeWord"
    private const val SAMPLE_RATE = 16000f

    // "yoo" sounds like "you" / "yo" to the English model.
    private val GRAMMAR = """["hey you", "hey yo", "hi you", "okay you", "[unk]"]"""
    private val WAKE = listOf("hey you", "hey yo", "hi you")

    private var model: Model? = null
    private var loading = false
    private var service: SpeechService? = null
    private var pendingStart: (() -> Unit)? = null

    /** False if the model isn't in this build (e.g. a local build without it). */
    var available = true
        private set

    val listening: Boolean get() = service != null

    /** Start listening for "hey yoo". [onWake] runs on the main thread. */
    fun start(context: Context, onWake: () -> Unit, onUnavailable: (String) -> Unit = {}) {
        val m = model
        if (m == null) {
            pendingStart = { start(context, onWake, onUnavailable) }
            load(context, onUnavailable)
            return
        }
        stop()
        try {
            val rec = Recognizer(m, SAMPLE_RATE, GRAMMAR)
            val s = SpeechService(rec, SAMPLE_RATE)
            service = s
            s.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) {}
                override fun onResult(hypothesis: String?) = handle(hypothesis, onWake)
                override fun onFinalResult(hypothesis: String?) = handle(hypothesis, onWake)
                override fun onError(exception: Exception?) {
                    Log.w(TAG, "wake word error", exception)
                    stop()
                    onUnavailable("The wake word stopped: ${exception?.message ?: "microphone busy"}")
                }
                override fun onTimeout() {}
            })
        } catch (e: Exception) {
            Log.w(TAG, "can't start wake word", e)
            stop()
            onUnavailable("I can't listen for \"hey yoo\" right now.")
        }
    }

    private fun handle(hypothesis: String?, onWake: () -> Unit) {
        val text = runCatching { JSONObject(hypothesis ?: "").optString("text") }.getOrDefault("")
        if (text.isBlank()) return
        if (WAKE.any { text.contains(it) }) {
            stop()
            onWake()
        }
    }

    /** Release the microphone (and forget a start that is waiting for the model). */
    fun stop() {
        pendingStart = null
        service?.let {
            runCatching { it.stop() }
            runCatching { it.shutdown() }
        }
        service = null
    }

    private fun load(context: Context, onUnavailable: (String) -> Unit) {
        if (loading) return
        loading = true
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
        StorageService.unpack(
            context.applicationContext, "model-en-us", "model",
            { loaded ->
                loading = false
                model = loaded
                pendingStart?.invoke()
                pendingStart = null
            },
            { e ->
                loading = false
                available = false
                pendingStart = null
                Log.w(TAG, "wake word model missing", e)
                onUnavailable("The \"hey yoo\" voice model isn't in this build. Tap the orb instead.")
            },
        )
    }
}
