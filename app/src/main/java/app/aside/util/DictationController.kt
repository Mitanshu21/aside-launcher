package app.aside.util

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.widget.EditText
import android.widget.Toast
import app.aside.BaseActivity

/**
 * Speech-to-text into an EditText, live (partial results stream in while you talk).
 * Uses the in-app SpeechRecognizer; falls back to the system voice dialog if unavailable.
 */
class DictationController(
    private val activity: BaseActivity,
    private val target: EditText,
    private val button: View,
) : RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private var base = ""
    private val defaultHint = target.hint
    var listening = false
        private set

    fun toggle() {
        if (listening) recognizer?.stopListening() else activity.withMic { start() }
    }

    private fun start() {
        base = target.text.toString().let { if (it.isEmpty() || it.last().isWhitespace()) it else "$it " }
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            fallback()
            return
        }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(activity).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        r.startListening(intent())
        setListening(true)
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activity.packageName)

    @Suppress("DEPRECATION")
    private fun fallback() {
        try {
            activity.startActivityForResult(
                intent().putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your note"),
                BaseActivity.REQ_SPEECH,
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, "Speech recognition isn't available on this device", Toast.LENGTH_LONG).show()
        }
    }

    fun onFallbackResult(data: Intent?) {
        data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { show(base + it) }
    }

    private fun show(text: String) {
        target.setText(text)
        target.setSelection(target.length())
    }

    private fun setListening(v: Boolean) {
        listening = v
        button.isActivated = v
        target.hint = if (v) "Listening…" else defaultHint
    }

    private fun Bundle.best() = getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    override fun onPartialResults(b: Bundle) { b.best()?.let { show(base + it) } }

    override fun onResults(b: Bundle) {
        b.best()?.let { show(base + it) }
        setListening(false)
    }

    override fun onError(error: Int) {
        setListening(false)
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT -> Unit
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                Toast.makeText(activity, "Speech needs a network connection", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(activity, "Couldn't hear that (error $error)", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
        listening = false
    }
}
