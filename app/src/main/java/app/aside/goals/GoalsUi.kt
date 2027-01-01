package app.aside.goals

import android.app.Activity
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.aside.R
import java.time.LocalDate

/* Small view builders so the Goals screens match the rest of Aside without a pile of XML. */

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

fun Context.toneColor(t: Tone): Int = getColor(
    when (t) {
        Tone.GOOD -> R.color.good
        Tone.WARN -> R.color.warn
        Tone.BAD -> R.color.bad
    }
)

fun Context.text(s: CharSequence, size: Float = 16f, color: Int = R.color.text, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(getColor(color))
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

fun Context.label(s: String): TextView = text(s.uppercase(), 12f, R.color.accent).apply {
    letterSpacing = 0.08f
    setPadding(0, dp(22), 0, dp(6))
}

enum class Btn { PRIMARY, SOFT, LINK, DANGER }

fun Context.button(s: String, kind: Btn = Btn.SOFT, onClick: () -> Unit): TextView = text(
    s, 15f,
    when (kind) {
        Btn.PRIMARY -> R.color.accent_ink
        Btn.SOFT -> R.color.text
        Btn.LINK -> R.color.text_dim
        Btn.DANGER -> R.color.bad
    },
).apply {
    gravity = Gravity.CENTER
    minHeight = dp(46)
    // Link buttons line up with the text above them; the others are pills.
    if (kind == Btn.LINK || kind == Btn.DANGER) setPadding(0, dp(10), 0, dp(10)) else setPadding(dp(18), dp(10), dp(18), dp(10))
    when (kind) {
        Btn.PRIMARY -> setBackgroundResource(R.drawable.bg_pill_accent)
        Btn.SOFT -> setBackgroundResource(R.drawable.bg_pill)
        else -> {}
    }
    setOnClickListener { onClick() }
}

fun Context.chip(s: String, selected: Boolean, onClick: () -> Unit): TextView = text(s, 14f, if (selected) R.color.accent_ink else R.color.text).apply {
    setBackgroundResource(if (selected) R.drawable.bg_pill_accent else R.drawable.bg_pill)
    setPadding(dp(14), dp(8), dp(14), dp(8))
    setOnClickListener { onClick() }
}

fun Context.row(vararg views: View, gap: Int = 8): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    views.forEachIndexed { i, v ->
        addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (i > 0) marginStart = dp(gap)
        })
    }
}

fun Context.field(hint: String, value: String = "", number: Boolean = false): EditText = EditText(this).apply {
    setText(value)
    this.hint = hint
    setBackgroundResource(R.drawable.bg_field)
    setPadding(dp(14), dp(12), dp(14), dp(12))
    setTextColor(getColor(R.color.text))
    setHintTextColor(getColor(R.color.text_faint))
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    isSingleLine = true
}

fun LinearLayout.add(v: View, top: Int = 0, fill: Boolean = true): View {
    addView(v, LinearLayout.LayoutParams(if (fill) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = context.dp(top)
    })
    return v
}

fun Activity.pickDate(current: String, min: String? = null, onPick: (String) -> Unit) {
    val d = GoalDates.date(current)
    DatePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert, { _, y, m, day ->
        onPick(LocalDate.of(y, m + 1, day).toString())
    }, d.year, d.monthValue - 1, d.dayOfMonth).apply {
        if (min != null) datePicker.minDate = GoalDates.date(min).toEpochDay() * 86_400_000L
    }.show()
}

fun Activity.pickTime(current: String?, onPick: (String) -> Unit) {
    val (h, m) = (current ?: "09:00").split(":").map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
    TimePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert, { _, hh, mm ->
        onPick("%02d:%02d".format(hh, mm))
    }, h, m, android.text.format.DateFormat.is24HourFormat(this)).show()
}

/**
 * A bottom sheet. [top] stays put (put text fields there so typing isn't interrupted);
 * [body] is rebuilt by [render] whenever the data changes.
 */
class Sheet(private val activity: Activity, private val render: (Sheet) -> Unit) {
    val dialog = Dialog(activity, android.R.style.Theme_Material_Dialog_NoActionBar)
    val top: LinearLayout
    val body: LinearLayout
    private val store = GoalsHolder.get(activity)
    private val onChange: () -> Unit = { refresh() }
    /** Runs once when the sheet goes away, however it was closed. */
    var onDismiss: (() -> Unit)? = null

    init {
        val ctx = activity
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet_solid)
            setPadding(ctx.dp(22), ctx.dp(22), ctx.dp(22), ctx.dp(18))
        }
        top = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        column.add(top)
        column.add(body)
        val scroll = ScrollView(ctx).apply { addView(column); isVerticalScrollBarEnabled = false }
        dialog.setContentView(scroll)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0.55f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            @Suppress("DEPRECATION")
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
            attributes = attributes.apply { windowAnimations = android.R.style.Animation_InputMethod }
        }
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener { open -= dialog; store.removeListener(onChange); onDismiss?.invoke() }
    }

    fun show(): Sheet {
        open += dialog
        store.addListener(onChange)
        refresh()
        dialog.show()
        return this
    }

    fun refresh() {
        if (activity.isFinishing) return
        body.removeAllViews()
        render(this)
    }

    fun close() = dialog.dismiss()

    companion object {
        private val open = LinkedHashSet<Dialog>()

        /** Called when the page goes away (Home pressed with a sheet open): saves edits and unhooks listeners. */
        fun closeAll() = open.toList().forEach { runCatching { it.dismiss() } }
    }

    fun title(s: String, action: TextView? = null) {
        val t = activity.text(s, 24f).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
        if (action == null) top.add(t) else {
            val r = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(action)
            top.add(r)
        }
    }
}

/**
 * Track with a fill and an optional pace tick, or [segments] dots for "do it often" goals.
 */
class GoalBar(ctx: Context, private val thick: Boolean = false) : View(ctx) {
    var fill = 0.0
    var pace: Double? = null
    var fillColor = ctx.getColor(R.color.text)
    var segments = 0
    var filledSegments = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val track = 0x2EFFFFFF
    private val rect = RectF()

    fun set(fill: Double, pace: Double?, color: Int) {
        this.fill = fill; this.pace = pace; fillColor = color; segments = 0; invalidate()
    }

    fun setSegments(total: Int, on: Int) {
        segments = total; filledSegments = on; invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), context.dp(if (thick) 10 else 6) + context.dp(4))
    }

    override fun onDraw(c: Canvas) {
        val h = context.dp(if (thick) 10 else 6).toFloat()
        val y = (height - h) / 2
        val r = h / 2
        if (segments > 0) {
            val gap = context.dp(4).toFloat()
            val w = (width - gap * (segments - 1)) / segments
            for (i in 0 until segments) {
                paint.color = if (i < filledSegments) fillColor else track
                val x = i * (w + gap)
                rect.set(x, y, x + w, y + h)
                c.drawRoundRect(rect, r, r, paint)
            }
            return
        }
        paint.color = track
        rect.set(0f, y, width.toFloat(), y + h)
        c.drawRoundRect(rect, r, r, paint)
        val f = (fill.coerceIn(0.0, 100.0) / 100 * width).toFloat()
        if (f > 0) {
            paint.color = fillColor
            rect.set(0f, y, maxOf(f, h), y + h)
            c.drawRoundRect(rect, r, r, paint)
        }
        pace?.let { p ->
            val x = (p.coerceIn(0.0, 100.0) / 100 * width).toFloat().coerceIn(1f, width - 1f)
            paint.color = context.getColor(R.color.text_dim)
            c.drawRect(x - context.dp(1), 0f, x + context.dp(1), height.toFloat(), paint)
        }
    }
}

fun EditText.onText(f: (String) -> Unit) = addTextChangedListener(object : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun afterTextChanged(s: android.text.Editable?) = f(s?.toString() ?: "")
})

/** One store for the whole app, opened on first use. */
object GoalsHolder {
    @Volatile private var store: GoalsStore? = null
    fun get(ctx: Context): GoalsStore = store ?: synchronized(this) {
        store ?: GoalsStore(ctx.applicationContext).also { store = it }
    }
}
