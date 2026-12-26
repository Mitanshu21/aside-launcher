package app.aside.ui

import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import app.aside.BaseActivity
import app.aside.R
import app.aside.data.Prefs
import app.aside.util.AiAssistants
import app.aside.util.Swipe
import app.aside.util.createSwipeDetector
import app.aside.util.dialog
import app.aside.util.expandNotifications
import app.aside.util.padForSystemBars
import app.aside.util.slide

class HomeActivity : BaseActivity() {
    private lateinit var content: LinearLayout
    private lateinit var homeApps: LinearLayout
    private lateinit var clock: TextClock
    private lateinit var date: TextClock
    private lateinit var aiButton: TextView

    private val onAppsChanged: () -> Unit = { renderHomeApps(); renderAi() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        val root = findViewById<View>(R.id.root)
        content = findViewById(R.id.content)
        homeApps = findViewById(R.id.homeApps)
        clock = findViewById(R.id.clock)
        date = findViewById(R.id.date)
        aiButton = findViewById(R.id.aiButton)
        root.padForSystemBars(includeIme = false)

        gestures = createSwipeDetector(this) { dir ->
            when (dir) {
                Swipe.UP -> openDrawer()
                Swipe.DOWN -> expandNotifications(this)
                Swipe.RIGHT -> openNotes()
                Swipe.LEFT -> openSwipeLeftApp()
            }
            true
        }
        root.setOnLongClickListener { startActivity(Intent(this, SettingsActivity::class.java)); true }

        clock.setOnClickListener { startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        date.setOnClickListener {
            startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
        }
        aiButton.setOnClickListener { AiAssistants.launch(this, it) { renderAi() } }
        aiButton.setOnLongClickListener { AiAssistants.choose(this) { renderAi() }; true }

        onBack { /* a launcher has nowhere to go back to */ }
        repo.addListener(onAppsChanged)

        if (!prefs.tipShown) {
            prefs.tipShown = true
            Toast.makeText(
                this, "Swipe up: apps · Swipe right: notes · Long-press: settings", Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()
        val show = if (prefs.showClock) View.VISIBLE else View.GONE
        clock.visibility = show
        date.visibility = show
        content.gravity = prefs.homeAlignment
        renderHomeApps()
        renderAi()
    }

    override fun onDestroy() {
        repo.removeListener(onAppsChanged)
        super.onDestroy()
    }

    private fun renderHomeApps() {
        val align = prefs.homeAlignment
        homeApps.removeAllViews()
        homeApps.gravity = align or Gravity.CENTER_VERTICAL
        for (slot in 0 until prefs.homeAppCount) {
            val tv = layoutInflater.inflate(R.layout.item_home_app, homeApps, false) as TextView
            val app = prefs.getApp(Prefs.homeKey(slot))?.let(repo::find)
            tv.text = app?.label ?: "Select app"
            tv.alpha = if (app == null) 0.4f else 1f
            tv.gravity = align
            tv.setOnClickListener { if (app != null) repo.launch(this, app, tv) else pickApp(Prefs.homeKey(slot)) }
            tv.setOnLongClickListener {
                if (app == null) {
                    pickApp(Prefs.homeKey(slot))
                } else {
                    dialog().setTitle(app.label)
                        .setItems(arrayOf("Change app", "Remove from home", "App info")) { _, which ->
                            when (which) {
                                0 -> pickApp(Prefs.homeKey(slot))
                                1 -> { prefs.setApp(Prefs.homeKey(slot), null); renderHomeApps() }
                                2 -> repo.openAppInfo(app)
                            }
                        }.show()
                }
                true
            }
            homeApps.addView(tv)
        }
    }

    private fun renderAi() {
        aiButton.visibility = if (prefs.showAiButton) View.VISIBLE else View.GONE
        aiButton.text = "✦  Ask ${AiAssistants.label(this)}"
    }

    private fun pickApp(key: String) {
        startActivity(Intent(this, AppDrawerActivity::class.java).putExtra(AppDrawerActivity.EXTRA_PICK, key))
        slide(R.anim.slide_up, R.anim.hold)
    }

    private fun openDrawer() {
        startActivity(Intent(this, AppDrawerActivity::class.java))
        slide(R.anim.slide_up, R.anim.hold)
    }

    private fun openNotes() {
        startActivity(Intent(this, NotesActivity::class.java))
        slide(R.anim.slide_in_left, R.anim.hold)
    }

    private fun openSwipeLeftApp() {
        val app = prefs.getApp(Prefs.KEY_SWIPE_LEFT)?.let(repo::find)
        if (app != null) repo.launch(this, app) else toast("Choose a swipe-left app in settings (long-press home)")
    }
}
