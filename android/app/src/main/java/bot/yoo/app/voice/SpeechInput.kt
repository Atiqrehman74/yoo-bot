package bot.yoo.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** Speech-to-text using the phone's built-in recognizer. Call from the main thread. */
class SpeechInput(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val mutedStreams = mutableListOf<Int>()
    private val unmuteLater = Runnable { unmute() }

    /**
     * Listen once. [onFail] gets a friendly message and the SpeechRecognizer error code
     * (ERROR_NO_MATCH / ERROR_SPEECH_TIMEOUT mean "nobody spoke").
     * [quiet] hides the start beep some phones play, for the always-on loop.
     */
    fun listen(
        onPartialText: (String) -> Unit,
        onFinal: (String) -> Unit,
        onFail: (String, Int) -> Unit,
        onLevel: (Float) -> Unit = {},
        quiet: Boolean = false,
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onFail("Speech recognition isn't available on this phone. Install or enable the Google app.", SpeechRecognizer.ERROR_CLIENT)
            return
        }
        cancel()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                main.postDelayed(unmuteLater, 350)
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                if (recognizer !== r) return
                unmute()
                onFail(errorText(error), error)
                main.post { if (recognizer === r) cancel() }
            }

            override fun onResults(results: Bundle?) {
                if (recognizer !== r) return
                unmute()
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isBlank()) onFail("I didn't catch that.", SpeechRecognizer.ERROR_NO_MATCH) else onFinal(text)
                main.post { if (recognizer === r) cancel() }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let(onPartialText)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        if (quiet) mute()
        r.startListening(intent)
    }

    /** Stop listening and deliver what was heard so far. */
    fun stop() {
        recognizer?.stopListening()
    }

    /** Stop listening and throw away the result. */
    fun cancel() {
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
        unmute()
    }

    // Some phones beep every time listening starts. In the always-on loop that gets annoying,
    // so we briefly mute the beep streams (not music that is already playing).
    private fun mute() {
        if (mutedStreams.isNotEmpty()) return
        val streams = mutableListOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)
        if (!audio.isMusicActive) streams += AudioManager.STREAM_MUSIC
        for (s in streams) {
            try {
                if (!audio.isStreamMute(s)) {
                    audio.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0)
                    mutedStreams += s
                }
            } catch (e: SecurityException) {
                // Do Not Disturb blocks this on some phones; the beep just stays.
            }
        }
        main.removeCallbacks(unmuteLater)
        main.postDelayed(unmuteLater, 1500)
    }

    private fun unmute() {
        main.removeCallbacks(unmuteLater)
        for (s in mutedStreams) {
            try {
                audio.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0)
            } catch (e: SecurityException) {
            }
        }
        mutedStreams.clear()
    }

    private fun errorText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that."
        SpeechRecognizer.ERROR_AUDIO -> "Microphone problem."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "yoo.bot needs microphone permission."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network problem while listening."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech engine is busy. Try again."
        else -> "Couldn't hear you. Try again."
    }

    companion object {
        fun isSilence(code: Int) =
            code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
    }
}
