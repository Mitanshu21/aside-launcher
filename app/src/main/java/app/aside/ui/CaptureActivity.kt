package app.aside.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.util.AiAssistants
import app.aside.util.DictationController
import app.aside.util.padForSystemBars
import app.aside.util.slide

/**
 * The home screen's capture bar opens this sheet: one box, two outcomes.
 * Type or speak, then either send it to your AI assistant or keep it as a note.
 * Ask with an empty box simply opens the assistant.
 */
class CaptureActivity : BaseActivity() {
    private lateinit var input: EditText
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_capture)
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        val root = findViewById<View>(R.id.root)
        val sheet = findViewById<View>(R.id.sheet)
        sheet.padForSystemBars()
        root.setOnClickListener { close() } // tap the dimmed area to dismiss

        input = findViewById(R.id.input)
        val name = AiAssistants.label(this)
        input.hint = "Ask $name, or jot a note…"
        input.setText(prefs.captureDraft)
        input.setSelection(input.length())
        input.requestFocus()

        val ask = findViewById<TextView>(R.id.ask)
        ask.text = "✦  Ask $name"
        ask.setOnClickListener {
            val text = input.text.toString().trim()
            val handedOff = if (text.isEmpty()) AiAssistants.launch(this, null) else AiAssistants.ask(this, text)
            if (handedOff) finishHandled() // otherwise an install/pick dialog is showing on this sheet
        }
        findViewById<View>(R.id.saveNote).setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) {
                toast("Write or say something first")
                return@setOnClickListener
            }
            notesDb.insert(text)
            toast("Saved aside")
            finishHandled()
        }

        val mic = findViewById<ImageButton>(R.id.dictate)
        val dict = DictationController(this, input, mic)
        dictation = dict
        mic.setOnClickListener { dict.toggle() }
        if (intent.getBooleanExtra(EXTRA_VOICE, false) && savedInstanceState == null) dict.toggle()

        onBack { close() }
    }

    override fun onStop() {
        super.onStop()
        // Keep unsent text for next time, unless it was just asked or saved.
        prefs.captureDraft = if (handled) "" else input.text.toString()
    }

    override fun onDestroy() {
        dictation?.destroy()
        super.onDestroy()
    }

    private fun finishHandled() {
        handled = true
        input.setText("")
        prefs.captureDraft = ""
        finish()
        slide(0, R.anim.slide_down)
    }

    private fun close() {
        finish()
        slide(0, R.anim.slide_down)
    }

    companion object {
        const val EXTRA_VOICE = "voice"
    }
}
