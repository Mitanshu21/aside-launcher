package app.aside.goals

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.aside.R
import app.aside.ui.GoalsActivity
import app.aside.util.dialog
import kotlin.math.max

/** The bottom sheets of the Goals page: goal detail, its tasks, new goal, year. */
object GoalSheets {

    // ------------------------------------------------------------ edit task

    fun task(a: GoalsActivity, id: String) {
        val store = a.store
        var title = store.tasks.firstOrNull { it.id == id }?.title ?: return
        var confirm = false
        val field = a.field("Task", title).apply { onText { title = it } }
        fun saveTitle() {
            val t = title.trim()
            val cur = store.tasks.firstOrNull { it.id == id && !it.deleted } ?: return
            if (t.isNotEmpty() && t != cur.title) store.updateTask(id) { it.copy(title = t) }
        }
        val sheet = Sheet(a) { s ->
            val task = store.tasks.firstOrNull { it.id == id && !it.deleted } ?: return@Sheet s.close()
            val today = a.today
            val b = s.body
            b.add(a.label("When"))
            b.add(a.row(*listOf("Today" to today, "Tomorrow" to GoalDates.addDays(today, 1), "Next week" to GoalDates.addDays(today, 7))
                .map { (l, d) -> a.chip(l, task.due == d) { store.updateTask(id) { it.copy(due = d) } } }.toTypedArray()))
            b.add(a.row(
                a.chip("📅  " + GoalDates.fmtLong(task.due), false) {
                    a.pickDate(task.due) { d -> store.updateTask(id) { it.copy(due = d) } }
                },
                a.chip(task.time?.let { "⏰  " + GoalDates.fmtTime(it) } ?: "Add time", false) {
                    a.pickTime(task.time) { t -> store.updateTask(id) { it.copy(time = t) } }
                },
                *(if (task.time != null) arrayOf(a.button("No time", Btn.LINK) { store.updateTask(id) { it.copy(time = null) } }) else emptyArray()),
            ), top = 10)

            b.add(a.label("Repeat"))
            b.add(a.row(*listOf("Never" to null, "Daily" to "daily", TaskParser.repeatLabel("weekly", task.due) to "weekly")
                .map { (l, r) -> a.chip(l, task.repeat == r) { store.updateTask(id) { it.copy(repeat = r) } } }.toTypedArray()))

            // Tasks only show inside their goal, so a task can move to another goal but never to none.
            val goals = GoalMath.active(store).filter { it.kind == "tasks" }
            if (goals.size > 1) {
                b.add(a.label("Goal"))
                val current = goals.firstOrNull { it.id == task.goalId }?.title ?: "Choose"
                b.add(a.chip("$current  ▾", false) {
                    a.dialog().setItems(goals.map { it.title }.toTypedArray()) { _, w ->
                        store.updateTask(id) { it.copy(goalId = goals[w].id) }
                    }.show()
                }, fill = false)
            }

            b.add(a.button("Done", Btn.PRIMARY) { s.close() }, top = 26)
            b.add(a.button(if (confirm) "Tap again to delete" else "Delete task", Btn.DANGER) {
                if (!confirm) { confirm = true; s.refresh() } else {
                    store.deleteTask(id)
                    a.showUndo("Task deleted") { store.restoreTask(id) }
                }
            }, top = 4)
        }
        sheet.title("Edit task")
        sheet.top.add(field, top = 16)
        sheet.onDismiss = { saveTitle() }
        sheet.show()
    }

    // ------------------------------------------------------------ goal detail

    fun goal(a: GoalsActivity, id: String) {
        val store = a.store
        var editing = false
        lateinit var sheet: Sheet
        val editBtn = a.button("Edit", Btn.LINK) { editing = !editing; sheet.refresh() }
        sheet = Sheet(a) { s ->
            val g = store.goals.firstOrNull { it.id == id && !it.deleted } ?: return@Sheet s.close()
            editBtn.text = if (editing) "Cancel" else "Edit"
            (s.top.getChildAt(0) as? LinearLayout)?.let { (it.getChildAt(0) as? TextView)?.text = g.title }
            if (editing) return@Sheet editGoal(a, s, g) { editing = false; s.refresh() }
            val i = GoalMath.info(g, store, a.today)
            when (g.kind) {
                "amount" -> amount(a, s.body, g, i)
                "limit" -> limit(a, s.body, g, i)
                "freq" -> freq(a, s.body, g, i)
                else -> tasks(a, s.body, g, i)
            }
            s.body.add(a.button("Close") { s.close() }, top = 22)
            s.body.add(a.button("Mark goal as complete", Btn.LINK) {
                store.completeGoal(g.id)
                s.close()
                a.showUndo("Goal complete: ${g.title}") { store.reopenGoal(g.id) }
            }, top = 4)
        }
        sheet.title(store.goals.firstOrNull { it.id == id }?.title ?: "", editBtn)
        sheet.show()
    }

    private fun bigNum(a: GoalsActivity, main: String, small: String?, i: GoalInfo): View {
        val r = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        r.addView(a.text(main, 34f).apply { typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL) })
        if (small != null) r.addView(a.text(" / $small", 16f, R.color.text_dim).apply { setPadding(0, 0, 0, a.dp(6)) })
        r.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        r.addView(a.text(i.status, 14f).apply { setTextColor(a.toneColor(i.tone)); setPadding(0, 0, 0, a.dp(8)) })
        return r
    }

    private fun scale(a: GoalsActivity, left: String, right: String): View {
        val r = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(a.text(left, 12f, R.color.text_dim), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(a.text(right, 12f, R.color.text_dim))
        return r
    }

    private fun say(a: GoalsActivity, s: String) = a.text(s, 15f).apply { setLineSpacing(a.dp(3).toFloat(), 1f) }
    private fun small(a: GoalsActivity, s: String) = a.text(s, 13f, R.color.text_dim)

    private fun amount(a: GoalsActivity, b: LinearLayout, g: Goal, i: GoalInfo) {
        val store = a.store
        val end = g.end ?: a.today
        b.add(small(a, "Save ${Money.inr(g.target)} by ${GoalDates.fmtDate(end)}"), top = 4)
        b.add(bigNum(a, Money.inr(i.saved), null, i), top = 8)
        b.add(GoalBar(a, thick = true).apply { set(i.fill, i.pace, a.getColor(R.color.text)) }, top = 6)
        b.add(scale(a, "${i.pct}% saved", "should be ${Money.lakh(i.expected)} by now"), top = 4)
        if (i.status != "Reached") {
            val behind = i.expected - i.saved
            val lead = if (behind > 0 && i.tone != Tone.GOOD) "You're ${Money.inr(behind)} behind. " else ""
            b.add(say(a, lead + "Save ${Money.inr(i.perMonth)} a month to reach ${Money.lakh(g.target)} by ${GoalDates.fmtDate(end)}."), top = 14)
        }
        b.add(a.row(*listOf(1000.0, 5000.0, 10000.0).map { n -> a.button("+ ${Money.lakh(n)}") { store.addLog(g.id, n) } }.toTypedArray()), top = 16)
        var custom = ""
        val f = a.field("Other amount, e.g. 25000 or -2000", number = true).apply { onText { custom = it } }
        val add = a.button("Add", Btn.PRIMARY) {
            val n = custom.replace(Regex("[^\\d.-]"), "").toDoubleOrNull()
            if (n != null && n != 0.0) store.addLog(g.id, n)
        }
        b.add(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(f, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(add, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = a.dp(8) })
        }, top = 10)
        if (GoalMath.logsOf(store, g.id).isNotEmpty()) {
            b.add(a.button("Undo last", Btn.LINK) { store.undoLastLog(g.id) }, fill = false)
        }
    }

    private fun limit(a: GoalsActivity, b: LinearLayout, g: Goal, i: GoalInfo) {
        val store = a.store
        val used = i.used
        val target = g.target.toInt()
        val daysLeft = GoalDates.daysInMonth(a.today) - GoalDates.date(a.today).dayOfMonth
        b.add(small(a, "At most ${Money.num(g.target)} a month · a new month starts on the 1st"), top = 4)
        b.add(bigNum(a, "$used", Money.num(g.target), i), top = 8)
        b.add(GoalBar(a, thick = true).apply {
            fillColor = if (i.tone == Tone.GOOD) a.getColor(R.color.text) else a.toneColor(i.tone)
            setSegments(max(target, used).coerceIn(1, 40), used)
        }, top = 6)
        var line = if (used > target) "You're ${used - target} over this month. A fresh month starts soon."
        else "${i.left} left for the last ${Money.plural(daysLeft, "day")} of this month."
        if (i.clean > 0) line += " You've gone ${Money.plural(i.clean, "day")} without one."
        b.add(say(a, line), top = 14)
        b.add(a.button("+  Log one", Btn.PRIMARY) { store.addLog(g.id, 1.0) }, top = 16)
        if (used > 0) b.add(a.button("Undo last", Btn.LINK) { store.undoLastLog(g.id) }, top = 2)
        if (i.hist.size >= 2) {
            b.add(a.label("Per month"))
            val most = max(1, max(target, i.hist.maxOf { it.second }))
            i.hist.forEachIndexed { k, (m, v) ->
                val cur = k == i.hist.size - 1
                val r = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                r.addView(a.text(m, 12f, if (cur) R.color.text else R.color.text_dim), LinearLayout.LayoutParams(a.dp(36), ViewGroup.LayoutParams.WRAP_CONTENT))
                r.addView(GoalBar(a).apply { set(v * 100.0 / most, null, a.getColor(if (cur) R.color.text else R.color.text_dim)) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(a.text("$v", 12f, R.color.text_dim).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(a.dp(30), ViewGroup.LayoutParams.WRAP_CONTENT))
                b.add(r, top = 4)
            }
        }
    }

    private fun freq(a: GoalsActivity, b: LinearLayout, g: Goal, i: GoalInfo) {
        val store = a.store
        val dow = GoalDates.dowMon(a.today)
        val target = g.target.toInt()
        b.add(small(a, "${Money.plural(target, "time")} a week"), top = 4)
        b.add(bigNum(a, "${i.count}", Money.num(g.target), i), top = 8)
        val wk = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { k, d ->
            val on = i.week.getOrElse(k) { false }
            wk.addView(a.text("$d\n${if (on) "●" else "○"}", 14f, when {
                on -> R.color.accent
                k == dow -> R.color.text
                else -> R.color.text_faint
            }).apply { gravity = Gravity.CENTER; setLineSpacing(a.dp(4).toFloat(), 1f) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        b.add(wk, top = 10)
        b.add(say(a, if (i.count >= target) "Target hit this week. Nice work."
        else "${target - i.count} more this week. ${Money.plural(6 - dow, "day")} left after today."), top = 14)
        b.add(a.button(
            if (i.loggedToday) "Logged today (${GoalDates.DAY[GoalDates.dow(a.today)]}) · tap to undo" else "Log today",
            if (i.loggedToday) Btn.SOFT else Btn.PRIMARY,
        ) { store.toggleToday(g.id) }, top = 16)
        if (i.weeks.isNotEmpty()) {
            val hits = i.weeks.count { it >= target }
            b.add(small(a, "Past weeks   " + i.weeks.joinToString(" ") { if (it >= target) "●" else "○" } + "   $hits of ${i.weeks.size} hit"), top = 14)
        }
    }

    private fun tasks(a: GoalsActivity, b: LinearLayout, g: Goal, i: GoalInfo) {
        val store = a.store
        val end = g.end ?: a.today
        b.add(small(a, "Due ${GoalDates.fmtDate(end)} · ${Money.plural(max(0L, GoalDates.diffDays(a.today, end)), "day")} left"), top = 4)
        b.add(bigNum(a, "${i.pct}%", null, i), top = 8)
        b.add(GoalBar(a, thick = true).apply { set(i.fill, i.pace, a.getColor(R.color.text)) }, top = 6)
        b.add(scale(a, "${i.done} of ${i.linked.size} tasks", "${(i.elapsed * 100).toInt()}% of time used"), top = 4)
        i.linked.sortedWith(compareBy<Task>({ it.doneAt != null }, { it.due })).forEach { b.add(a.taskRow(it)) }
        var v = ""
        val f = a.field("Add a task for this goal…").apply { onText { v = it } }
        val add = a.button("Add", Btn.PRIMARY) {
            val raw = v.trim()
            if (raw.isEmpty()) return@button
            val p = TaskParser.parse(raw, a.today)
            store.addTask(p.title.ifEmpty { raw }, p.due ?: a.today, p.time, p.repeat, g.id)
        }
        b.add(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(f, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(add, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = a.dp(8) })
        }, top = 12)
    }

    private fun editGoal(a: GoalsActivity, s: Sheet, g: Goal, done: () -> Unit) {
        val store = a.store
        val b = s.body
        var title = g.title
        var target = Money.num(g.target)
        var end = g.end ?: a.today
        var confirm = false
        val targetLabel = when (g.kind) {
            "amount" -> "Amount to save (₹)"
            "limit" -> "At most, per month"
            "freq" -> "Times per week"
            else -> null
        }
        b.add(a.label("Name"))
        b.add(a.field("Name", title).apply { onText { title = it } })
        if (targetLabel != null) {
            b.add(a.label(targetLabel))
            b.add(a.field(targetLabel, target, number = true).apply { onText { target = it } })
        }
        var endChip: TextView? = null
        fun endText() = if (g.kind == "amount") "By  " + GoalDates.MON[GoalDates.date(end).monthValue - 1] + " " + GoalDates.date(end).year
        else "Deadline  " + GoalDates.fmtLong(end)
        if (g.kind == "amount" || g.kind == "tasks") {
            b.add(a.label(if (g.kind == "amount") "By" else "Deadline"))
            endChip = a.chip(endText(), false) {
                a.pickDate(end) { d -> end = if (g.kind == "amount") GoalDates.endOfMonth(d) else d; endChip?.text = endText() }
            }
            b.add(endChip, fill = false)
        }
        b.add(a.button("Save", Btn.PRIMARY) {
            val t = target.toDoubleOrNull()
            store.updateGoal(g.id) {
                var n = it.copy(title = title.trim().ifEmpty { it.title })
                if (targetLabel != null && t != null && t > 0) n = n.copy(target = if (g.kind == "freq") Math.round(t).toDouble().coerceIn(1.0, 7.0) else t)
                if (g.kind == "amount" || g.kind == "tasks") n = n.copy(end = end)
                n
            }
            done()
        }, top = 24)
        lateinit var del: TextView
        del = a.button("Delete goal", Btn.DANGER) {
            if (!confirm) { confirm = true; del.text = "Tap again to delete this goal" } else {
                store.deleteGoal(g.id)
                s.close()
                a.showUndo("Goal deleted") { store.restoreGoal(g.id) }
            }
        }
        b.add(del, top = 4)
    }

    // ------------------------------------------------------------ new goal

    private val KINDS = listOf(
        Triple("amount", "Save money", "Car, house, trip"),
        Triple("limit", "Stay under", "Smoke ≤ 10 a month"),
        Triple("freq", "Do it often", "Gym 4× a week"),
        Triple("tasks", "Finish by a date", "Course, project"),
    )

    fun newGoal(a: GoalsActivity) {
        val store = a.store
        var name = ""
        var kind = "amount"
        var target = ""
        var saved = ""
        var month = GoalDates.endOfMonth(GoalDates.addDays(a.today, 365))
        var date = GoalDates.addDays(a.today, 30)
        var error = ""
        val nameField = a.field("e.g. Buy a car").apply { onText { name = it } }
        val sheet = Sheet(a) { s ->
            val b = s.body
            b.add(a.label("What kind?"))
            KINDS.chunked(2).forEach { pair ->
                val r = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { idx, (k, title, hint) ->
                    val on = k == kind
                    val card = LinearLayout(a).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(if (on) R.drawable.bg_card_on else R.drawable.bg_card)
                        setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12))
                        setOnClickListener { kind = k; target = ""; error = ""; s.refresh() }
                    }
                    card.addView(a.text(title, 15f, if (on) R.color.accent_ink else R.color.text, bold = true))
                    card.addView(a.text(hint, 12f, if (on) R.color.accent_ink else R.color.text_dim))
                    r.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx > 0) marginStart = a.dp(8) })
                }
                b.add(r, top = 8)
            }

            when (kind) {
                "amount" -> {
                    b.add(a.label("Amount to save (₹)"))
                    b.add(a.field("400000", target, number = true).apply { onText { target = it } })
                    b.add(a.label("Already saved (₹)"))
                    b.add(a.field("0", saved, number = true).apply { onText { saved = it } })
                    b.add(a.label("By"))
                    b.add(a.chip(GoalDates.MON[GoalDates.date(month).monthValue - 1] + " " + GoalDates.date(month).year, false) {
                        a.pickDate(month, GoalDates.addDays(a.today, 1)) { d -> month = GoalDates.endOfMonth(d); s.refresh() }
                    }, fill = false)
                }
                "limit" -> {
                    b.add(a.label("At most, per month"))
                    b.add(a.field("10", target, number = true).apply { onText { target = it } })
                }
                "freq" -> {
                    b.add(a.label("Times a week (1–7)"))
                    b.add(a.field("4", target, number = true).apply { onText { target = it } })
                }
                else -> {
                    b.add(a.label("Deadline"))
                    b.add(a.chip(GoalDates.fmtLong(date), false) {
                        a.pickDate(date, a.today) { d -> date = d; s.refresh() }
                    }, fill = false)
                    b.add(small(a, "After creating it, add tasks to this goal from its page or when you edit a task."), top = 10)
                }
            }

            if (error.isNotEmpty()) b.add(a.text(error, 14f, R.color.bad), top = 14)
            b.add(a.button("Create goal", Btn.PRIMARY) {
                val title = name.trim()
                val n = target.toDoubleOrNull() ?: 0.0
                error = when {
                    title.isEmpty() -> "Give your goal a name."
                    kind != "tasks" && n <= 0 -> if (kind == "amount") "Enter the amount you want to save." else "Enter a number."
                    kind == "amount" && month <= a.today -> "Pick a month in the future."
                    kind == "tasks" && date < a.today -> "Pick a deadline from today on."
                    else -> ""
                }
                if (error.isNotEmpty()) return@button s.refresh()
                store.addGoal(
                    title, kind,
                    when (kind) { "freq" -> Math.round(n).toDouble().coerceIn(1.0, 7.0); "tasks" -> 0.0; else -> n },
                    when (kind) { "amount" -> month; "tasks" -> date; else -> null },
                    if (kind == "amount") saved.toDoubleOrNull() ?: 0.0 else 0.0,
                )
                s.close()
            }, top = 24)
            b.add(a.button("Cancel", Btn.LINK) { s.close() }, top = 4)
        }
        sheet.title("New goal")
        sheet.top.add(a.label("Goal"))
        sheet.top.add(nameField)
        sheet.show()
    }

    // ------------------------------------------------------------ year

    fun year(a: GoalsActivity) {
        val store = a.store
        val sheet = Sheet(a) { s ->
            val st = GoalMath.stats(store, a.today)
            val b = s.body
            b.add(small(a, "${st.yDone} of ${st.yTotal} goals done this year · ${st.qDone} of ${st.qTotal} in Q${st.quarter}"), top = 4)
            fun line(name: String, right: String, action: TextView?, dim: Boolean = false) {
                val r = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, a.dp(6), 0, a.dp(6)) }
                r.addView(a.text(name, 15f, if (dim) R.color.text_dim else R.color.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(a.text(right, 13f, R.color.text_dim))
                if (action != null) r.addView(action)
                b.add(r)
            }
            val done = st.done.sortedByDescending { it.completedAt }
            b.add(a.label("Completed · ${done.size}"))
            if (done.isEmpty()) b.add(small(a, "No goals finished yet this year. Mark a goal complete from its page."))
            done.forEach { g ->
                val k = GoalDates.isoToKey(g.completedAt!!)
                val m = GoalDates.date(k).monthValue - 1
                line(g.title, GoalDates.MON[m] + if (m / 3 + 1 == st.quarter) " · Q${st.quarter}" else "",
                    a.button("Reopen", Btn.LINK) { store.reopenGoal(g.id) })
            }
            if (st.yDue.isNotEmpty()) {
                b.add(a.label("Still to finish this year · ${st.yDue.size}"))
                st.yDue.forEach { line(it.title, "due ${GoalDates.fmtDate(it.end!!)}", null) }
            }
            val deleted = store.goals.filter { it.deleted }.sortedByDescending { it.updatedAt }
            if (deleted.isNotEmpty()) {
                b.add(a.label("Deleted goals · ${deleted.size}"))
                deleted.forEach { g ->
                    line(g.title, "deleted ${GoalDates.fmtLong(GoalDates.isoToKey(g.updatedAt))}",
                        a.button("Restore", Btn.LINK) { store.restoreGoal(g.id) }, dim = true)
                }
            }
            b.add(a.button("Close") { s.close() }, top = 22)
        }
        sheet.title(GoalDates.date(a.today).year.toString())
        sheet.show()
    }
}
