package app.aside.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import app.aside.util.DefaultHome
import app.aside.util.PlayReview
import app.aside.util.Swipe
import app.aside.util.createSwipeDetector
import app.aside.util.dialog
import app.aside.util.expandNotifications
import app.aside.util.formatDuration
import app.aside.util.padForSystemBars
import app.aside.util.slide
import java.util.Calendar

/**
 * Aside's home: time and how much of the day is left at the top, everything you touch in the
 * lower (thumb) half — your latest note, your apps, and the capture bar for asking AI or jotting.
 */
class HomeActivity : BaseActivity() {
    private lateinit var content: LinearLayout
    private lateinit var homeApps: LinearLayout
    private lateinit var clock: TextClock
    private lateinit var date: TextClock
    private lateinit var dayRow: View
    private lateinit var dayFill: View
    private lateinit var dayLeft: TextView
    private lateinit var asideCard: LinearLayout
    private lateinit var asideText: TextView
    private lateinit var captureBar: View
    private lateinit var captureHint: TextView
    private lateinit var setDefault: View

    private val handler = Handler(Looper.getMainLooper())
    private val dayTicker = object : Runnable {
        override fun run() {
            renderDay()
            // Re-run at the start of the next minute.
            handler.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    private val onAppsChanged: () -> Unit = { renderHomeApps(); renderCapture() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        val root = findViewById<View>(R.id.root)
        content = findViewById(R.id.content)
        homeApps = findViewById(R.id.homeApps)
        clock = findViewById(R.id.clock)
        date = findViewById(R.id.date)
        dayRow = findViewById(R.id.dayRow)
        dayFill = findViewById(R.id.dayFill)
        dayLeft = findViewById(R.id.dayLeft)
        asideCard = findViewById(R.id.asideCard)
        asideText = findViewById(R.id.asideText)
        captureBar = findViewById(R.id.captureBar)
        captureHint = findViewById(R.id.captureHint)
        setDefault = findViewById(R.id.setDefault)
        setDefault.setOnClickListener { DefaultHome.request(this) }
        root.padForSystemBars(includeIme = false)

        gestures = createSwipeDetector(this) { dir ->
            when (dir) {
                Swipe.UP -> openDrawer()
                Swipe.DOWN -> expandNotifications(this)
                Swipe.RIGHT -> openNotes()
                Swipe.LEFT -> openSwipeLeft()
            }
            true
        }
        root.setOnLongClickListener { startActivity(Intent(this, SettingsActivity::class.java)); true }

        clock.setOnClickListener { startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        date.setOnClickListener {
            startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
        }
        asideCard.setOnClickListener { openNotes() }

        captureBar.setOnClickListener { openCapture(voice = false) }
        findViewById<View>(R.id.captureMic).setOnClickListener { openCapture(voice = true) }
        captureBar.setOnLongClickListener { AiAssistants.choose(this) { renderCapture() }; true }

        onBack { /* a launcher has nowhere to go back to */ }
        repo.addListener(onAppsChanged)

        if (!prefs.tipShown) {
            prefs.tipShown = true
            Toast.makeText(
                this, "Swipe up: apps · Right: notes · Left: goals · Long-press: settings", Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()
        val showClock = if (prefs.showClock) View.VISIBLE else View.GONE
        clock.visibility = showClock
        date.visibility = showClock
        dayRow.visibility = if (prefs.showDayProgress) View.VISIBLE else View.GONE
        content.gravity = prefs.homeAlignment
        if (prefs.showDayProgress) handler.post(dayTicker)
        renderAside()
        renderHomeApps()
        renderCapture()
        renderDefaultHome()
        PlayReview.onHomeOpened(this)
    }

    /**
     * Until Aside is the default home app, a swipe-up in recents closes it and the old
     * launcher comes back. Offer Android's one-tap dialog once on first launch, and keep a
     * small pill at the top of the screen until it's set.
     */
    private fun renderDefaultHome() {
        val isDefault = DefaultHome.isDefault(this)
        setDefault.visibility = if (isDefault) View.GONE else View.VISIBLE
        if (!isDefault && !prefs.defaultHomeAsked && DefaultHome.canAskInline(this)) {
            prefs.defaultHomeAsked = true
            DefaultHome.request(this)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == DefaultHome.REQ_ROLE) {
            DefaultHome.onResult(this)
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onPause() {
        handler.removeCallbacks(dayTicker)
        super.onPause()
    }

    override fun onDestroy() {
        repo.removeListener(onAppsChanged)
        super.onDestroy()
    }

    private fun renderDay() {
        val now = Calendar.getInstance()
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val left = 24 * 60 - minutes
        dayFill.pivotX = 0f
        dayFill.scaleX = minutes / (24f * 60f)
        dayLeft.text = if (left >= 60) "${left / 60}h ${left % 60}m left today" else "${left}m left today"
    }

    private fun renderAside() {
        val note = if (prefs.showLatestNote) notesDb.latest() else null
        if (note == null) {
            asideCard.visibility = View.GONE
            return
        }
        asideCard.visibility = View.VISIBLE
        asideCard.gravity = prefs.homeAlignment
        asideText.gravity = prefs.homeAlignment
        asideText.text = note.text.ifBlank { "🎙  Voice note · ${formatDuration(note.audioMs)}" }
    }

    private fun renderHomeApps() {
        val align = prefs.homeAlignment
        homeApps.removeAllViews()
        homeApps.gravity = align
        for (slot in 0 until prefs.homeAppCount) {
            val tv = layoutInflater.inflate(R.layout.item_home_app, homeApps, false) as TextView
            val app = prefs.getApp(Prefs.homeKey(slot))?.let(repo::find)
            tv.text = app?.label ?: "+  Add app"
            tv.alpha = if (app == null) 0.35f else 1f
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

    private fun renderCapture() {
        captureBar.visibility = if (prefs.showAiButton) View.VISIBLE else View.GONE
        captureHint.text = "Ask ${AiAssistants.label(this)} or jot…"
    }

    private fun openCapture(voice: Boolean) {
        startActivity(Intent(this, CaptureActivity::class.java).putExtra(CaptureActivity.EXTRA_VOICE, voice))
        slide(R.anim.slide_up, 0)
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

    private fun openSwipeLeft() {
        when (prefs.swipeLeft) {
            Prefs.SWIPE_GOALS -> {
                startActivity(Intent(this, GoalsActivity::class.java))
                slide(R.anim.slide_in_right, R.anim.hold)
            }
            Prefs.SWIPE_APP -> {
                val app = prefs.getApp(Prefs.KEY_SWIPE_LEFT)?.let(repo::find)
                if (app != null) repo.launch(this, app) else toast("That app isn't installed. Long-press home → Swipe left opens")
            }
            else -> {}
        }
    }
}
