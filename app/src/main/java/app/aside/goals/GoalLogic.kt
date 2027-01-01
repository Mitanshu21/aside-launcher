package app.aside.goals

import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Day keys are local dates as YYYY-MM-DD; timestamps are UTC ISO strings, like the web app. */
object GoalDates {
    val DAY = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val MON = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun today(): String = LocalDate.now().toString()
    fun nowIso(): String = ISO.format(Instant.now())
    fun nowHm(): String = LocalTime.now().let { "%02d:%02d".format(it.hour, it.minute) }

    fun date(k: String): LocalDate = try { LocalDate.parse(k.take(10)) } catch (_: Exception) { LocalDate.now() }
    fun addDays(k: String, n: Long): String = date(k).plusDays(n).toString()
    /** Whole days from a to b (positive when b is later). */
    fun diffDays(a: String, b: String): Long = ChronoUnit.DAYS.between(date(a), date(b))

    fun isoToKey(iso: String): String = try {
        Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    } catch (_: Exception) {
        iso.take(10)
    }

    /** 0 = Sunday … 6 = Saturday, like JS getDay(). */
    fun dow(k: String): Int = date(k).dayOfWeek.value % 7
    /** Monday = 0 … Sunday = 6 */
    fun dowMon(k: String): Int = date(k).dayOfWeek.value - 1
    fun weekStart(k: String): String = date(k).with(DayOfWeek.MONDAY).toString()
    fun monthKey(k: String): String = k.take(7)
    fun daysInMonth(k: String): Int = date(k).lengthOfMonth()
    fun endOfMonth(k: String): String = date(k).withDayOfMonth(date(k).lengthOfMonth()).toString()
    fun monthsBetween(a: String, b: String): Int {
        val x = date(a); val y = date(b)
        return (y.year - x.year) * 12 + (y.monthValue - x.monthValue)
    }

    fun fmtDate(k: String): String {
        val d = date(k)
        return if (d.year == LocalDate.now().year) "${d.dayOfMonth} ${MON[d.monthValue - 1]}" else "${MON[d.monthValue - 1]} ${d.year}"
    }

    fun fmtLong(k: String): String {
        val d = date(k)
        return "${DAY[dow(k)]} ${d.dayOfMonth} ${MON[d.monthValue - 1]}"
    }

    fun fmtTime(t: String): String {
        val (h, m) = t.split(":").map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
        val ap = if (h >= 12) "pm" else "am"
        val h12 = if (h % 12 == 0) 12 else h % 12
        return if (m != 0) "$h12:%02d $ap".format(m) else "$h12 $ap"
    }

    /** "6:12 pm" for an ISO timestamp, in local time. */
    fun plainTime(iso: String): String = try {
        val t = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalTime()
        fmtTime("%02d:%02d".format(t.hour, t.minute))
    } catch (_: Exception) { "" }

    /** "Today", "Tomorrow", "Fri", "3d late", "12 Dec" … */
    fun whenLabel(due: String, today: String): String {
        val o = diffDays(today, due)
        return when {
            o < -1 -> "${-o}d late"
            o == -1L -> "Yesterday"
            o == 0L -> "Today"
            o == 1L -> "Tomorrow"
            o < 7 -> DAY[dow(due)]
            else -> fmtDate(due)
        }
    }
}

object Money {
    private val fmt = NumberFormat.getIntegerInstance(Locale("en", "IN"))
    fun inr(n: Double): String = "₹" + fmt.format(n.roundToLong())

    /** Short rupee amounts: ₹4L, ₹1.4L, ₹2.5Cr, ₹25,000 */
    fun lakh(n: Double): String {
        val a = abs(n)
        fun one(x: Double) = "%.1f".format(Locale.US, x).removeSuffix(".0")
        return when {
            a >= 1e7 -> "₹" + one(n / 1e7) + "Cr"
            a >= 1e5 -> "₹" + one(n / 1e5) + "L"
            else -> inr(n)
        }
    }

    fun plural(n: Number, one: String, many: String = one + "s") = "$n ${if (n.toLong() == 1L) one else many}"
    fun num(n: Double): String = if (n == Math.floor(n)) n.toLong().toString() else "%.1f".format(Locale.US, n)
}

// ---------------------------------------------------------------- parsing

data class Parsed(val title: String, val due: String?, val time: String?, val repeat: String?)

object TaskParser {
    private val WD = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")
    private val I = RegexOption.IGNORE_CASE

    private val DAILY = Regex("""\s(every\s?day|daily)\b""", I)
    private val EVERY_WD = Regex("""\severy\s(sun|mon|tue|wed|thu|fri|sat)[a-z]*\b""", I)
    private val WEEKLY = Regex("""\s(every\s?week|weekly)\b""", I)
    private val AMPM = Regex("""\s(?:at\s)?(\d{1,2})(?::(\d{2}))?\s?(am|pm)\b""", I)
    private val H24 = Regex("""\s(?:at\s)?([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val TODAY = Regex("""\s(today|tonight)\b""", I)
    private val TOMORROW = Regex("""\s(tomorrow|tmrw|tmr)\b""", I)
    private val NEXT_WEEK = Regex("""\snext\sweek\b""", I)
    private val WEEKDAY = Regex("""(\s\S+)?\s(?:on\s)?(sun|mon|tue|wed|thu|fri|sat)(?:day|sday|nesday|rsday|urday)?\b""", I)
    private val TOPIC = Regex("""^\s(about|for|re|regarding|of|from|since|last)$""", I)

    /** Replaces the first match (like JS String.replace without /g). */
    private fun String.sub(r: Regex, f: (MatchResult) -> String): String {
        val m = r.find(this) ?: return this
        return replaceRange(m.range, f(m))
    }

    /**
     *   "Call mom tomorrow 6pm"     → Call mom · tomorrow · 18:00
     *   "Text Sam friday at 7:30pm" → Text Sam · next Friday · 19:30
     *   "Call dad every sunday"     → Call dad · next Sunday · weekly
     */
    fun parse(input: String, today: String): Parsed {
        var s = " $input "
        var due: String? = null
        var time: String? = null
        var repeat: String? = null
        val todayDow = GoalDates.dow(today)
        fun nextDow(k: Int): String = GoalDates.addDays(today, ((k - todayDow + 7) % 7).let { if (it == 0) 7 else it }.toLong())

        s = s.sub(DAILY) { repeat = "daily"; " " }
        s = s.sub(EVERY_WD) { m ->
            val k = WD.indexOf(m.groupValues[1].lowercase())
            repeat = "weekly"
            due = if (k == todayDow) today else nextDow(k)
            " "
        }
        s = s.sub(WEEKLY) { repeat = "weekly"; " " }

        s = s.sub(AMPM) { m ->
            var hh = (m.groupValues[1].toIntOrNull() ?: 0) % 12
            if (m.groupValues[3].equals("pm", true)) hh += 12
            time = "%02d:%s".format(hh, m.groupValues[2].ifEmpty { "00" })
            " "
        }
        s = s.sub(H24) { m -> time = "${m.groupValues[1].padStart(2, '0')}:${m.groupValues[2]}"; " " }

        s = s.sub(TODAY) { m ->
            due = today
            if (m.groupValues[1].equals("tonight", true) && time == null) time = "20:00"
            " "
        }
        s = s.sub(TOMORROW) { due = GoalDates.addDays(today, 1); " " }
        s = s.sub(NEXT_WEEK) { due = GoalDates.addDays(today, 7); " " }
        // A weekday is a date ("Text Sam friday"), unless it's the topic ("Text Sam about Saturday").
        s = s.sub(WEEKDAY) { m ->
            val prev = m.groups[1]?.value
            if (prev != null && TOPIC.matches(prev)) return@sub m.value
            due = nextDow(WD.indexOf(m.groupValues[2].lowercase()))
            if (prev != null) "$prev " else " "
        }

        if (repeat != null && due == null) due = today
        return Parsed(s.replace(Regex("""\s+"""), " ").trim(), due, time, repeat)
    }

    fun repeatLabel(repeat: String?, due: String): String = when (repeat) {
        "daily" -> "Daily"
        "weekly" -> "Every ${GoalDates.DAY[GoalDates.dow(due)]}"
        else -> ""
    }
}

// ---------------------------------------------------------------- goal maths

enum class Tone { BAD, WARN, GOOD }

class GoalInfo(
    val tone: Tone,
    val status: String,
    /** One-line summary under the goal name. */
    val line: String,
    /** 0–100, bar fill. */
    val fill: Double,
    /** 0–100, where you should be by now; null when there's no pace. */
    val pace: Double?,
    val saved: Double = 0.0, val expected: Double = 0.0, val perMonth: Double = 0.0, val pct: Int = 0, val elapsed: Double = 0.0,
    val used: Int = 0, val left: Int = 0, val clean: Long = 0, val hist: List<Pair<String, Int>> = emptyList(),
    val count: Int = 0, val week: List<Boolean> = emptyList(), val loggedToday: Boolean = false, val weeks: List<Int> = emptyList(),
    val linked: List<Task> = emptyList(), val done: Int = 0,
)

class GoalStats(
    val year: Int, val quarter: Int, val month: Int,
    val yDone: Int, val yTotal: Int, val qDone: Int, val qTotal: Int,
    val months: List<Int>, val done: List<Goal>, val yDue: List<Goal>,
)

object GoalMath {
    fun active(s: GoalsStore) = s.goals.filter { !it.deleted && it.completedAt == null }
    fun logsOf(s: GoalsStore, id: String) = s.logs.filter { !it.deleted && it.goalId == id }

    private fun elapsed(start: String, end: String, today: String): Double {
        val total = GoalDates.diffDays(start, end)
        return if (total <= 0) 1.0 else min(1.0, max(0.0, GoalDates.diffDays(start, today).toDouble() / total))
    }

    private fun paceTone(pct: Double, el: Double): Pair<Tone, String> {
        val d = pct - el * 100
        return when {
            d >= 10 -> Tone.GOOD to "Ahead"
            d >= -5 -> Tone.GOOD to "On track"
            else -> Tone.WARN to "Behind"
        }
    }

    fun info(g: Goal, s: GoalsStore, today: String): GoalInfo {
        val logs = logsOf(s, g.id)
        when (g.kind) {
            "amount" -> {
                val saved = logs.sumOf { it.amount }
                val end = g.end ?: today
                val el = elapsed(g.start, end, today)
                val pct = if (g.target > 0) min(100, ((saved / g.target) * 100).roundToInt()) else 0
                val perMonth = ceil(max(0.0, g.target - saved) / max(1, GoalDates.monthsBetween(today, end)) / 100) * 100
                val (tone, status) = if (saved >= g.target) Tone.GOOD to "Reached"
                else paceTone(if (g.target > 0) saved / g.target * 100 else 0.0, el)
                return GoalInfo(
                    tone, status, "${Money.lakh(saved)} of ${Money.lakh(g.target)} · by ${GoalDates.fmtDate(end)}",
                    pct.toDouble(), el * 100, saved = saved, expected = g.target * el, perMonth = perMonth, pct = pct, elapsed = el,
                )
            }
            "limit" -> {
                val mk = GoalDates.monthKey(today)
                val used = logs.count { GoalDates.monthKey(GoalDates.isoToKey(it.at)) == mk }
                val allowed = g.target * GoalDates.date(today).dayOfMonth / GoalDates.daysInMonth(today)
                val last = logs.maxOfOrNull { it.at }
                val clean = max(0L, GoalDates.diffDays(GoalDates.isoToKey(last ?: g.createdAt), today))
                val (tone, status) = when {
                    used > g.target -> Tone.BAD to "Over limit"
                    used > allowed + 0.5 -> Tone.WARN to "Slow down"
                    else -> Tone.GOOD to "On track"
                }
                val startMonth = GoalDates.monthKey(g.start)
                val first = GoalDates.date(today).withDayOfMonth(1)
                val hist = (5 downTo 0).map { k ->
                    val d = first.minusMonths(k.toLong())
                    val key = d.toString().take(7)
                    Triple(key, GoalDates.MON[d.monthValue - 1], logs.count { GoalDates.monthKey(GoalDates.isoToKey(it.at)) == key })
                }.filter { it.first >= startMonth }.map { it.second to it.third }
                val target = max(1.0, g.target)
                return GoalInfo(
                    tone, status,
                    "$used of ${Money.num(g.target)} this month" + if (clean > 0) " · ${Money.plural(clean, "day")} clean" else "",
                    min(100.0, used / target * 100), allowed / target * 100,
                    used = used, left = (g.target - used).toInt(), clean = clean, hist = hist,
                )
            }
            "freq" -> {
                val ws = GoalDates.weekStart(today)
                val days = logs.map { GoalDates.isoToKey(it.at) }.toSet()
                val week = (0 until 7).map { days.contains(GoalDates.addDays(ws, it.toLong())) }
                val count = week.count { it }
                // Only count the days of this week since the goal existed.
                val counted = min(GoalDates.dowMon(today).toLong(), max(0L, GoalDates.diffDays(g.start, today))) + 1
                val expected = Math.floorDiv((g.target * counted).toLong(), 7L)
                val firstWeek = GoalDates.weekStart(g.start)
                val weeks = (0 until 8).map { k -> GoalDates.addDays(ws, -7L * (8 - k)) }
                    .filter { it >= firstWeek }
                    .map { st -> (0 until 7).count { days.contains(GoalDates.addDays(st, it.toLong())) } }
                val (tone, status) = when {
                    count >= g.target -> Tone.GOOD to "Done this week"
                    count >= expected -> Tone.GOOD to "On track"
                    else -> Tone.WARN to "Behind"
                }
                return GoalInfo(
                    tone, status, "$count of ${Money.num(g.target)} this week",
                    min(100.0, if (g.target > 0) count / g.target * 100 else 0.0), null,
                    count = count, week = week, loggedToday = days.contains(today), weeks = weeks,
                )
            }
            else -> {
                val linked = s.tasks.filter { !it.deleted && it.goalId == g.id }
                val done = linked.count { it.doneAt != null }
                val pct = if (linked.isNotEmpty()) (done * 100.0 / linked.size).roundToInt() else 0
                val end = g.end ?: today
                val el = elapsed(g.start, end, today)
                val (tone, status) = when {
                    linked.isEmpty() -> Tone.GOOD to "Add tasks"
                    pct == 100 -> Tone.GOOD to "Ready to finish"
                    else -> paceTone(pct.toDouble(), el)
                }
                return GoalInfo(
                    tone, status, "$done of ${linked.size} tasks · by ${GoalDates.fmtDate(end)}",
                    pct.toDouble(), el * 100, pct = pct, elapsed = el, linked = linked, done = done,
                )
            }
        }
    }

    /** Goals finished this year and this quarter, plus how many are still due in each. */
    fun stats(s: GoalsStore, today: String): GoalStats {
        val year = today.take(4)
        val month = today.substring(5, 7).toInt() - 1
        val quarter = month / 3
        fun inQ(k: String) = k.startsWith(year) && (k.substring(5, 7).toInt() - 1) / 3 == quarter
        val goals = s.goals.filter { !it.deleted }
        val done = goals.filter { it.completedAt != null && GoalDates.isoToKey(it.completedAt).startsWith(year) }
        val active = goals.filter { it.completedAt == null }
        val qDone = done.count { inQ(GoalDates.isoToKey(it.completedAt!!)) }
        val yDue = active.filter { it.end != null && it.end.startsWith(year) }
        val qDue = active.count { it.end != null && inQ(it.end) }
        val months = (0 until 12).map { i -> done.count { GoalDates.isoToKey(it.completedAt!!).substring(5, 7).toInt() - 1 == i } }
        return GoalStats(year.toInt(), quarter + 1, month, done.size, done.size + yDue.size, qDone, qDone + qDue, months, done, yDue)
    }

    /** Open, and either from an earlier day or due today at a time that has passed. */
    fun isOverdue(t: Task, today: String, nowHm: String) =
        t.doneAt == null && (t.due < today || (t.due == today && t.time != null && t.time <= nowHm))
}
