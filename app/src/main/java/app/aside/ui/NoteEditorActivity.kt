package app.aside.ui

import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.data.Note
import app.aside.util.AudioPlayer
import app.aside.util.DictationController
import app.aside.util.dialog
import app.aside.util.formatDuration
import app.aside.util.padForSystemBars

/** Full-screen editing of a single note. Changes are saved automatically. */
class NoteEditorActivity : BaseActivity() {
    private lateinit var note: Note
    private lateinit var body: EditText
    private lateinit var play: TextView
    private val player = AudioPlayer()
    private var deleted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        note = notesDb.get(intent.getLongExtra(EXTRA_ID, -1)) ?: run { finish(); return }
        setContentView(R.layout.activity_editor)
        findViewById<View>(R.id.root).padForSystemBars()
        body = findViewById(R.id.body)
        play = findViewById(R.id.play)

        findViewById<TextView>(R.id.meta).text = DateUtils.formatDateTime(
            this, note.createdAt,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
        )
        body.setText(note.text)

        val dictateBtn = findViewById<ImageButton>(R.id.dictate)
        val dict = DictationController(this, body, dictateBtn)
        dictation = dict
        dictateBtn.setOnClickListener { dict.toggle() }

        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.delete).setOnClickListener {
            dialog().setMessage("Delete this note?")
                .setPositiveButton("Delete") { _, _ ->
                    player.stop()
                    deleted = true
                    notesDb.delete(note)
                    finish()
                }
                .setNegativeButton("Cancel", null).show()
        }

        if (note.audioPath != null) {
            play.visibility = View.VISIBLE
            play.setOnClickListener { togglePlay() }
            renderPlay()
        }
    }

    override fun onPause() {
        super.onPause()
        if (!::body.isInitialized) return
        save()
        player.stop()
        renderPlay()
    }

    override fun onDestroy() {
        dictation?.destroy()
        player.stop()
        super.onDestroy()
    }

    private fun save() {
        if (deleted) return
        val text = body.text.toString()
        if (text.isBlank() && note.audioPath == null) {
            notesDb.delete(note) // emptied text note → remove it
            deleted = true
        } else if (text != note.text) {
            notesDb.updateText(note.id, text)
            note = note.copy(text = text)
        }
    }

    private fun togglePlay() {
        val path = note.audioPath ?: return
        if (player.isPlaying(path)) player.stop()
        else if (!player.play(path) { renderPlay() }) toast("Can't play this recording")
        renderPlay()
    }

    private fun renderPlay() {
        if (note.audioPath == null) return
        val icon = if (player.isPlaying(note.audioPath)) "■  Stop" else "▶  Play voice note"
        play.text = "$icon  ·  ${formatDuration(note.audioMs)}"
    }

    companion object {
        const val EXTRA_ID = "id"
    }
}
