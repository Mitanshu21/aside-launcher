package app.aside.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.data.AppInfo
import app.aside.data.Prefs
import app.aside.data.normalizeForSearch
import app.aside.util.AiAssistants
import app.aside.util.Swipe
import app.aside.util.createSwipeDetector
import app.aside.util.dialog
import app.aside.util.padForSystemBars
import app.aside.util.slide

/**
 * Search-first app list: your most-opened apps on top, then A–Z sections.
 * Typing something that isn't an app offers to ask AI, save it as a note, or search the web.
 * Also used as an app picker when started with [EXTRA_PICK].
 */
class AppDrawerActivity : BaseActivity() {
    private var pickKey: String? = null
    private lateinit var search: EditText
    private lateinit var list: ListView
    private lateinit var adapter: RowAdapter
    private var done = false
    private val onAppsChanged: () -> Unit = { filter() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickKey = intent.getStringExtra(EXTRA_PICK)
        setContentView(R.layout.activity_drawer)
        findViewById<View>(R.id.root).padForSystemBars()
        search = findViewById(R.id.search)
        list = findViewById(R.id.list)

        search.hint = if (pickKey != null) "Pick an app" else "Search apps, or type anything"
        adapter = RowAdapter(layoutInflater, prefs.homeAlignment)
        list.adapter = adapter
        list.setOnItemClickListener { _, v, pos, _ ->
            when (val row = adapter.getItem(pos)) {
                is Row.App -> choose(row.app, v)
                is Row.Action -> if (!done) { done = true; row.run() }
                is Row.Header -> Unit
            }
        }
        list.setOnItemLongClickListener { _, _, pos, _ ->
            val row = adapter.getItem(pos)
            if (pickKey == null && row is Row.App) showAppMenu(row.app)
            true
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = filter()
        })
        search.setOnEditorActionListener { _, id, _ ->
            if (id != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false
            // Enter: open the top app, otherwise run the first action (ask AI).
            when (val first = adapter.rows.firstOrNull { it !is Row.Header }) {
                is Row.App -> choose(first.app, null)
                is Row.Action -> if (!done) { done = true; first.run() }
                else -> Unit
            }
            true
        }

        // Swipe down at the top of the list closes the drawer.
        gestures = createSwipeDetector(this) { dir ->
            if (dir == Swipe.DOWN && !list.canScrollVertically(-1)) { close(); true } else false
        }

        if (prefs.drawerKeyboard || pickKey != null) {
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            search.requestFocus()
        }
        onBack { close() }
        repo.addListener(onAppsChanged)
        filter()
    }

    override fun onDestroy() {
        repo.removeListener(onAppsChanged)
        super.onDestroy()
    }

    private fun close() {
        finish()
        slide(R.anim.hold, R.anim.slide_down)
    }

    private fun filter() {
        if (done) return
        val picking = pickKey != null
        val raw = search.text.toString().trim()
        val q = normalizeForSearch(raw)
        val hidden = if (picking) emptySet() else prefs.hiddenApps
        val visible = repo.apps.filter { it.ref.key !in hidden }
        val rows = ArrayList<Row>(visible.size + 40)

        if (q.isEmpty()) {
            if (!picking) {
                val frequent = repo.frequent(visible, 4)
                if (frequent.isNotEmpty()) {
                    rows += Row.Header("Frequent")
                    frequent.forEach { rows += Row.App(it) }
                }
            }
            var section: Char? = null
            for (app in visible) {
                val c = sectionOf(app.label)
                if (c != section) {
                    rows += Row.Header(c.toString())
                    section = c
                }
                rows += Row.App(app)
            }
            adapter.rows = rows
            return
        }

        val matches = visible
            .mapNotNull { app -> app.matchScore(q).takeIf { it >= 0 }?.let { it to app } }
            .sortedBy { it.first } // stable: alphabetical within each score
            .map { it.second }
        matches.forEach { rows += Row.App(it) }

        if (!picking) {
            rows += Row.Header(if (matches.isEmpty()) "No apps match" else "Or")
            rows += Row.Action("✦  Ask ${AiAssistants.label(this)}  “$raw”") {
                if (AiAssistants.ask(this, raw)) finish() else done = false
            }
            rows += Row.Action("✎  Save as note  “$raw”") {
                notesDb.insert(raw)
                toast("Saved aside")
                close()
            }
            rows += Row.Action("⌕  Search the web  “$raw”") {
                AiAssistants.webSearch(this, raw)
                finish()
            }
        }
        adapter.rows = rows

        if (!picking && prefs.autoLaunch && matches.size == 1 && repo.loaded) choose(matches[0], null)
    }

    private fun sectionOf(label: String): Char {
        val c = normalizeForSearch(label).firstOrNull()?.uppercaseChar() ?: '#'
        return if (c.isLetter()) c else '#'
    }

    private fun choose(app: AppInfo, from: View?) {
        if (done) return
        done = true
        val key = pickKey
        if (key != null) {
            prefs.setApp(key, app.ref)
            if (key == Prefs.KEY_AI_CUSTOM) prefs.aiAssistant = "custom"
            close()
        } else {
            repo.launch(this, app, from)
            finish()
            slide(0, 0)
        }
    }

    private fun showAppMenu(app: AppInfo) {
        val canUninstall = repo.isMainProfile(app)
        val items = mutableListOf("App info", "Hide from drawer")
        if (canUninstall) items += "Uninstall"
        dialog().setTitle(app.label)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> repo.openAppInfo(app)
                    1 -> { prefs.hiddenApps = prefs.hiddenApps + app.ref.key; filter() }
                    2 -> startSafely(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.ref.pkg}")))
                }
            }.show()
    }

    private sealed interface Row {
        data class Header(val title: String) : Row
        data class App(val app: AppInfo) : Row
        class Action(val label: String, val run: () -> Unit) : Row
    }

    private class RowAdapter(private val inflater: LayoutInflater, private val gravity: Int) : BaseAdapter() {
        var rows: List<Row> = emptyList()
            set(v) { field = v; notifyDataSetChanged() }

        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Header -> 0
            is Row.App -> 1
            is Row.Action -> 2
        }
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = rows[position] !is Row.Header

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = rows[position]
            val layout = when (row) {
                is Row.Header -> R.layout.item_header
                is Row.App -> R.layout.item_app
                is Row.Action -> R.layout.item_action
            }
            val tv = (convertView ?: inflater.inflate(layout, parent, false)) as TextView
            tv.text = when (row) {
                is Row.Header -> row.title
                is Row.App -> row.app.label
                is Row.Action -> row.label
            }
            tv.gravity = gravity
            return tv
        }
    }

    companion object {
        const val EXTRA_PICK = "pick"
    }
}
