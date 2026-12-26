package app.aside.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.data.Note
import app.aside.util.AudioPlayer
import app.aside.util.DictationController
import app.aside.util.Swipe
import app.aside.util.VoiceRecorder
import app.aside.util.createSwipeDetector
import app.aside.util.dialog
import app.aside.util.formatDuration
import app.aside.util.padForSystemBars
import app.aside.util.slide

/**
 * Opened with a right swipe on home. The input is focused immediately so you can type
 * straight away. Anything typed is saved when you leave, even without tapping Save.
 *  - mic button: speech-to-text into the box
 *  - red dot: record an audio voice note (typed text becomes its caption)
 */
class NotesActivity : BaseActivity() {
    private lateinit var input: EditText
    private lateinit var count: TextView
    private lateinit var actions: View
    private lateinit var recordBar: View
    private lateinit var recordTime: TextView
    private lateinit var adapter: NotesAdapter

    private val recorder by lazy { VoiceRecorder(this) }
    private val player = AudioPlayer()
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            recordTime.text = "●  Recording  ${formatDuration(recorder.elapsedMs)}"
            handler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notes)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_in_left, R.anim.hold)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.hold, R.anim.slide_out_left)
        }
        findViewById<View>(R.id.root).padForSystemBars()
        input = findViewById(R.id.input)
        count = findViewById(R.id.count)
        actions = findViewById(R.id.actions)
        recordBar = findViewById(R.id.recordBar)
        recordTime = findViewById(R.id.recordTime)
        val list = findViewById<ListView>(R.id.list)

        input.setText(prefs.noteDraft)
        input.setSelection(input.length())

        val dictateBtn = findViewById<ImageButton>(R.id.dictate)
        val dict = DictationController(this, input, dictateBtn)
        dictation = dict
        dictateBtn.setOnClickListener { dict.toggle() }
        findViewById<View>(R.id.record).setOnClickListener { withMic { startRecording() } }
        findViewById<View>(R.id.save).setOnClickListener { commitDraft(showToast = true) }
        findViewById<View>(R.id.stopRec).setOnClickListener { stopRecording(save = true) }
        findViewById<View>(R.id.cancelRec).setOnClickListener { stopRecording(save = false) }

        adapter = NotesAdapter(layoutInflater) { togglePlay(it) }
        list.adapter = adapter
        list.emptyView = findViewById(R.id.empty)
        list.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(this, NoteEditorActivity::class.java).putExtra(NoteEditorActivity.EXTRA_ID, adapter.getItem(pos).id))
        }
        list.setOnItemLongClickListener { _, _, pos, _ ->
            val note = adapter.getItem(pos)
            dialog().setMessage("Delete this note?")
                .setPositiveButton("Delete") { _, _ -> deleteNote(note) }
                .setNegativeButton("Cancel", null).show()
            true
        }

        gestures = createSwipeDetector(this) { dir ->
            if (dir == Swipe.LEFT) { close(); true } else false
        }
        onBack { close() }

        if (prefs.notesKeyboard) {
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            input.requestFocus()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onStop() {
        super.onStop()
        if (recorder.isRecording) stopRecording(save = true) // never lose a recording
        player.stop()
        adapter.playingPath = null
        prefs.noteDraft = input.text.toString()
    }

    override fun onDestroy() {
        // Leaving notes (back, swipe, home button) turns whatever was typed into a note.
        if (isFinishing) commitDraft(showToast = false)
        dictation?.destroy()
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    private fun close() {
        finish()
        slide(R.anim.hold, R.anim.slide_out_left)
    }

    private fun refresh() {
        val notes = notesDb.all()
        adapter.notes = notes
        count.text = if (notes.isEmpty()) "" else "${notes.size}"
    }

    private fun commitDraft(showToast: Boolean) {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        notesDb.insert(text)
        input.setText("")
        prefs.noteDraft = ""
        if (!isFinishing) refresh()
        if (showToast) toast("Saved")
    }

    private fun startRecording() {
        if (dictation?.listening == true) dictation?.toggle()
        player.stop()
        if (!recorder.start()) {
            toast("Couldn't start recording")
            return
        }
        actions.visibility = View.GONE
        recordBar.visibility = View.VISIBLE
        handler.post(ticker)
    }

    private fun stopRecording(save: Boolean) {
        handler.removeCallbacks(ticker)
        recordBar.visibility = View.GONE
        actions.visibility = View.VISIBLE
        if (!save) {
            recorder.cancel()
            return
        }
        val result = recorder.stop()
        if (result == null) {
            toast("Recording too short")
            return
        }
        val caption = input.text.toString().trim()
        notesDb.insert(caption, result.first.absolutePath, result.second)
        input.setText("")
        prefs.noteDraft = ""
        refresh()
        toast("Voice note saved")
    }

    private fun togglePlay(note: Note) {
        val path = note.audioPath ?: return
        if (player.isPlaying(path)) {
            player.stop()
        } else if (!player.play(path) { adapter.playingPath = null }) {
            toast("Can't play this recording")
        }
        adapter.playingPath = player.currentPath
    }

    private fun deleteNote(note: Note) {
        if (player.isPlaying(note.audioPath)) player.stop()
        notesDb.delete(note)
        refresh()
    }

    private class NotesAdapter(
        private val inflater: LayoutInflater,
        private val onPlay: (Note) -> Unit,
    ) : BaseAdapter() {
        var notes: List<Note> = emptyList()
            set(v) { field = v; notifyDataSetChanged() }
        var playingPath: String? = null
            set(v) { field = v; notifyDataSetChanged() }

        override fun getCount() = notes.size
        override fun getItem(position: Int) = notes[position]
        override fun getItemId(position: Int) = notes[position].id
        override fun hasStableIds() = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: inflater.inflate(R.layout.item_note, parent, false)
            val n = notes[position]
            val text = v.findViewById<TextView>(R.id.text)
            text.text = n.text.ifBlank { "Voice note" }
            text.alpha = if (n.text.isBlank()) 0.6f else 1f
            v.findViewById<TextView>(R.id.meta).text = DateUtils.getRelativeTimeSpanString(
                n.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            )
            val play = v.findViewById<TextView>(R.id.play)
            if (n.audioPath != null) {
                play.visibility = View.VISIBLE
                play.text = (if (n.audioPath == playingPath) "■  " else "▶  ") + formatDuration(n.audioMs)
                play.setOnClickListener { onPlay(n) }
            } else {
                play.visibility = View.GONE
                play.setOnClickListener(null)
            }
            return v
        }
    }
}
