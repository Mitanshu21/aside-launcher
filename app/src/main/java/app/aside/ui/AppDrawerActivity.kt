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
import app.aside.util.Swipe
import app.aside.util.createSwipeDetector
import app.aside.util.dialog
import app.aside.util.padForSystemBars
import app.aside.util.slide

/** Search-first, text-only app list. Also used as an app picker when started with [EXTRA_PICK]. */
class AppDrawerActivity : BaseActivity() {
    private var pickKey: String? = null
    private lateinit var search: EditText
    private lateinit var list: ListView
    private lateinit var adapter: AppAdapter
    private var done = false
    private val onAppsChanged: () -> Unit = { filter() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickKey = intent.getStringExtra(EXTRA_PICK)
        setContentView(R.layout.activity_drawer)
        findViewById<View>(R.id.root).padForSystemBars()
        search = findViewById(R.id.search)
        list = findViewById(R.id.list)

        if (pickKey != null) search.hint = "Pick an app"
        adapter = AppAdapter(layoutInflater, prefs.homeAlignment)
        list.adapter = adapter
        list.setOnItemClickListener { _, v, pos, _ -> choose(adapter.getItem(pos), v) }
        list.setOnItemLongClickListener { _, _, pos, _ ->
            if (pickKey == null) showAppMenu(adapter.getItem(pos))
            true
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = filter()
        })
        search.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_GO && adapter.count > 0) {
                choose(adapter.getItem(0), null); true
            } else false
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
        val q = normalizeForSearch(search.text)
        val hidden = if (pickKey != null) emptySet() else prefs.hiddenApps
        val source = repo.apps.filter { it.ref.key !in hidden }
        val result = if (q.isEmpty()) source else source
            .mapNotNull { app -> app.matchScore(q).takeIf { it >= 0 }?.let { it to app } }
            .sortedBy { it.first } // stable: alphabetical within each score
            .map { it.second }
        adapter.items = result
        if (pickKey == null && prefs.autoLaunch && q.isNotEmpty() && result.size == 1 && repo.loaded) {
            choose(result[0], null)
        }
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

    private class AppAdapter(private val inflater: LayoutInflater, private val gravity: Int) : BaseAdapter() {
        var items: List<AppInfo> = emptyList()
            set(v) { field = v; notifyDataSetChanged() }

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tv = (convertView ?: inflater.inflate(R.layout.item_app, parent, false)) as TextView
            tv.text = items[position].label
            tv.gravity = gravity
            return tv
        }
    }

    companion object {
        const val EXTRA_PICK = "pick"
    }
}
