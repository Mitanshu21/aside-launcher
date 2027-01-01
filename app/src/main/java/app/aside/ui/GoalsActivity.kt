package app.aside.ui

import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.goals.Goal
import app.aside.goals.GoalBar
import app.aside.goals.GoalDates
import app.aside.goals.GoalInfo
import app.aside.goals.GoalMath
import app.aside.goals.GoalSheets
import app.aside.goals.GoalsHolder
import app.aside.goals.GoalsStore
import app.aside.goals.Task
import app.aside.goals.Tone
import app.aside.goals.add
import app.aside.goals.button
import app.aside.goals.dp
import app.aside.goals.text
import app.aside.goals.toneColor
import app.aside.util.Swipe
import app.aside.util.createSwipeDetector
import app.aside.util.padForSystemBars
import app.aside.util.slide

/**
 * Opened with a left swipe on home: your goals (save money / stay under / do it often /
 * finish by a date), each saying whether you're on track, with one-tap logging.
 * Everything stays on the phone, in the same format as the Goals web app.
 */
class GoalsActivity : BaseActivity() {
    lateinit var store: GoalsStore
        private set
    private lateinit var list: LinearLayout
    private lateinit var sub: TextView
    private lateinit var undoBar: View
    private lateinit var undoText: TextView

    var today: String = GoalDates.today()
        private set
    private var nowHm = GoalDates.nowHm()
    private var undo: (() -> Unit)? = null

    private val handler = Handler(Looper.getMainLooper())
    private val hideUndo = Runnable { undoBar.visibility = View.GONE; undo = null }
    private val ticker = object : Runnable {
        override fun run() {
            val t = GoalDates.today()
            val hm = GoalDates.nowHm()
            if (t != today || hm != nowHm) { today = t; nowHm = hm; render() }
            handler.postDelayed(this, 30_000)
        }
    }
    private val onData: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_goals)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_in_right, R.anim.hold)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.hold, R.anim.slide_out_right)
        }
        store = GoalsHolder.get(this)
        findViewById<View>(R.id.root).padForSystemBars()
        list = findViewById(R.id.list)
        sub = findViewById(R.id.sub)
        undoBar = findViewById(R.id.undoBar)
        undoText = findViewById(R.id.undoText)
        findViewById<View>(R.id.undoBtn).setOnClickListener {
            undo?.invoke()
            handler.removeCallbacks(hideUndo)
            hideUndo.run()
        }

        // Swipe right goes back home, the way it came.
        gestures = createSwipeDetector(this) { dir ->
            if (dir == Swipe.RIGHT) { close(); true } else false
        }
        onBack { close() }
        store.addListener(onData)
    }

    override fun onResume() {
        super.onResume()
        today = GoalDates.today()
        nowHm = GoalDates.nowHm()
        render()
        handler.postDelayed(ticker, 30_000)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        app.aside.goals.Sheet.closeAll()
        store.removeListener(onData)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun close() {
        finish()
        slide(R.anim.hold, R.anim.slide_out_right)
    }

    fun showUndo(msg: String, action: (() -> Unit)?) {
        undoText.text = msg
        undo = action
        findViewById<View>(R.id.undoBtn).visibility = if (action == null) View.GONE else View.VISIBLE
        undoBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideUndo)
        handler.postDelayed(hideUndo, 4500)
    }

    private fun render() {
        if (isFinishing) return
        val goals = GoalMath.active(store)
        val off = goals.count { GoalMath.info(it, store, today).tone != Tone.GOOD }
        sub.text = if (goals.isEmpty()) "No goals yet"
        else "${goals.size - off} on track · $off need${if (off == 1) "s" else ""} attention"
        list.removeAllViews()
        renderGoals()
    }

    /** One task of a "finish by a date" goal: tick circle, title, when. */
    fun taskRow(t: Task): View {
        val late = GoalMath.isOverdue(t, today, nowHm)
        val done = t.doneAt != null
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
        }

        val check = text(if (done) "✓" else "", 14f, R.color.accent_ink).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(if (done) R.drawable.bg_check_done else R.drawable.bg_check)
            contentDescription = (if (done) "Mark not done: " else "Mark done: ") + t.title
            setOnClickListener { tick(t) }
        }
        // A bigger touch target around the small circle.
        val checkWrap = android.widget.FrameLayout(this).apply {
            setPadding(0, dp(10), dp(14), dp(10))
            addView(check, android.widget.FrameLayout.LayoutParams(dp(24), dp(24)))
            setOnClickListener { tick(t) }
        }
        row.addView(checkWrap)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), dp(8), dp(8))
            setOnClickListener { GoalSheets.task(this@GoalsActivity, t.id) }
        }
        col.addView(text(t.title, 16f, if (done) R.color.text_dim else R.color.text).apply {
            if (done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val right = listOfNotNull(
            GoalDates.whenLabel(t.due, today),
            t.time?.let(GoalDates::fmtTime),
            if (t.repeat != null) "↻" else null,
        ).joinToString(" · ")
        if (right.isNotEmpty() || late) {
            row.addView(text((if (late && !done) "⏰ " else "") + right, 13f, if (late) R.color.bad else R.color.text_dim).apply {
                contentDescription = (if (late) "Overdue: " else "") + right
            })
        }
        return row
    }

    private fun tick(t: Task) {
        val (done, next) = store.toggleTask(t.id)
        if (done) {
            showUndo("Done: ${t.title}" + (next?.let { " · next ${GoalDates.whenLabel(it.due, today)}" } ?: "")) {
                store.toggleTask(t.id)
            }
        }
    }

    /** The round + that logs one cigarette / one gym day in a single tap. */
    fun logButton(g: Goal, info: GoalInfo): View {
        val on = g.kind == "freq" && info.loggedToday
        return text(if (on) "✓" else "+", 18f, R.color.accent_ink).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(if (on) R.drawable.bg_pill_accent else R.drawable.bg_plus)
            if (g.kind == "limit" && info.tone != Tone.GOOD) backgroundTintList = android.content.res.ColorStateList.valueOf(toneColor(info.tone))
            contentDescription = if (on) "Undo today for ${g.title}" else "Log one for ${g.title}"
            setOnClickListener {
                if (g.kind == "freq") store.toggleToday(g.id) else store.addLog(g.id, 1.0)
            }
        }
    }

    private fun renderGoals() {
        val s = GoalMath.stats(store, today)
        val goals = GoalMath.active(store)
            .map { it to GoalMath.info(it, store, today) }
            .sortedWith(compareBy<Pair<Goal, GoalInfo>>({ it.second.tone.ordinal }, { it.first.createdAt }))

        // This year at a glance; tap for the list of finished goals.
        val year = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { GoalSheets.year(this@GoalsActivity) }
        }
        year.addView(text("${s.yDone} of ${s.yTotal} done in ${s.year} · ${s.qDone} of ${s.qTotal} this quarter", 14f))
        val months = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        GoalDates.MON.forEachIndexed { k, m ->
            val color = when {
                s.months[k] > 0 -> R.color.accent
                k == s.month -> R.color.text
                k > s.month -> R.color.text_faint
                else -> R.color.text_dim
            }
            months.addView(text((if (s.months[k] > 0) "●\n" else "·\n") + m.first(), 11f, color).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        year.addView(months)
        list.add(year, top = 8)

        if (goals.isEmpty()) {
            list.add(text(
                "Add your first goal. It can be saving for a car, smoking at most 10 a month, going to the gym 4 times a week, or finishing something by a date.",
                14.5f, R.color.text_dim,
            ).apply { setPadding(0, dp(24), 0, 0); setLineSpacing(dp(3).toFloat(), 1f) })
        }

        for ((g, i) in goals) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14), 0, dp(14))
                isClickable = true
                setBackgroundResource(R.drawable.bg_row)
                contentDescription = "${g.title}: ${i.status}"
                setOnClickListener { GoalSheets.goal(this@GoalsActivity, g.id) }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(text(g.title, 17f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(text(i.status, 13f).apply { setTextColor(toneColor(i.tone)); setPadding(dp(8), 0, 0, 0) })
            col.addView(head)
            val bar = GoalBar(this)
            if (g.kind == "freq") bar.setSegments(g.target.toInt().coerceIn(1, 7), i.count)
            else bar.set(i.fill, i.pace, if (g.kind == "limit" && i.tone != Tone.GOOD) toneColor(i.tone) else getColor(R.color.text))
            col.add(bar, top = 8)
            col.add(text(i.line, 13f, R.color.text_dim), top = 6)
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (g.kind == "limit" || g.kind == "freq") {
                row.addView(logButton(g, i), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(14) })
            }
            list.add(row)
        }

        list.add(button("+  New goal") { GoalSheets.newGoal(this) }, top = 18, fill = false)
    }
}
