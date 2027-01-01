package app.aside.goals

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/*
 * Tasks and goals, stored on the phone as one JSON file in the same shape as the Goals web app
 * (so a Goals export can be imported here and the other way round). Every record has an id and
 * an updatedAt, deletes are tombstones, and fields this version doesn't know are passed through
 * untouched, so nothing is ever dropped.
 */

data class Task(
    val id: String,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean = false,
    /** Removed by the app itself (an unticked repeat's next copy), not by the user. */
    val auto: Boolean = false,
    val title: String,
    /** YYYY-MM-DD */
    val due: String,
    /** HH:mm, 24h */
    val time: String? = null,
    /** "daily", "weekly" or null */
    val repeat: String? = null,
    val goalId: String? = null,
    val doneAt: String? = null,
    val nextId: String? = null,
    val raw: JSONObject? = null,
)

/**
 * kind "amount": save [target] rupees between [start] and [end]
 * kind "limit":  at most [target] per calendar month
 * kind "freq":   [target] days per week
 * kind "tasks":  finish the linked tasks by [end]
 */
data class Goal(
    val id: String,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean = false,
    val title: String,
    val kind: String,
    val target: Double,
    val start: String,
    val end: String? = null,
    val completedAt: String? = null,
    val raw: JSONObject? = null,
)

/** One logged event for a goal: a saving (amount = rupees), a cigarette, a gym day. */
data class GoalLog(
    val id: String,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean = false,
    val goalId: String,
    val at: String,
    val amount: Double,
    val raw: JSONObject? = null,
)

class GoalsStore(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, FILE))
    private val listeners = LinkedHashSet<() -> Unit>()

    var tasks: List<Task> = emptyList(); private set
    var goals: List<Goal> = emptyList(); private set
    var logs: List<GoalLog> = emptyList(); private set

    /** Top-level keys we don't use ourselves (notes, settings, newer fields): written back as they were. */
    private var extra = JSONObject()

    init {
        load()
    }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    // ---------- tasks ----------

    fun addTask(title: String, due: String, time: String?, repeat: String?, goalId: String? = null): Task {
        val now = GoalDates.nowIso()
        val t = Task(id = uid(), createdAt = now, updatedAt = now, title = title, due = due, time = time, repeat = repeat, goalId = goalId)
        commit(tasks = tasks + t)
        return t
    }

    fun updateTask(id: String, change: (Task) -> Task) {
        val now = GoalDates.nowIso()
        commit(tasks = tasks.map { if (it.id == id) change(it).copy(updatedAt = now) else it })
    }

    fun deleteTask(id: String) = updateTask(id) { it.copy(deleted = true) }
    fun restoreTask(id: String) = updateTask(id) { it.copy(deleted = false, auto = false) }

    /** Ticks or unticks a task. Ticking a repeating task adds the next one. Returns (done, next). */
    fun toggleTask(id: String): Pair<Boolean, Task?> {
        val t = tasks.firstOrNull { it.id == id } ?: return false to null
        val now = GoalDates.nowIso()
        if (t.doneAt == null) {
            var list = tasks
            var next: Task? = null
            if (t.repeat != null && t.nextId == null) {
                val step = if (t.repeat == "daily") 1L else 7L
                val today = GoalDates.today()
                var due = GoalDates.addDays(t.due, step)
                while (GoalDates.diffDays(today, due) <= 0) due = GoalDates.addDays(due, step)
                next = Task(id = uid(), createdAt = now, updatedAt = now, title = t.title, due = due, time = t.time, repeat = t.repeat, goalId = t.goalId)
                list = list + next
            }
            commit(tasks = list.map { if (it.id == id) it.copy(doneAt = now, nextId = next?.id ?: it.nextId, updatedAt = now) else it })
            return true to next
        }
        var list = tasks.map { if (it.id == id) it.copy(doneAt = null, nextId = null, updatedAt = now) else it }
        if (t.nextId != null) {
            list = list.map { if (it.id == t.nextId && it.doneAt == null) it.copy(deleted = true, auto = true, updatedAt = now) else it }
        }
        commit(tasks = list)
        return false to null
    }

    // ---------- goals ----------

    fun addGoal(title: String, kind: String, target: Double, end: String?, alreadySaved: Double = 0.0): Goal {
        val now = GoalDates.nowIso()
        val g = Goal(id = uid(), createdAt = now, updatedAt = now, title = title, kind = kind, target = target, start = GoalDates.today(), end = end)
        val l = if (alreadySaved > 0) logs + GoalLog(id = uid(), createdAt = now, updatedAt = now, goalId = g.id, at = now, amount = alreadySaved) else logs
        commit(goals = goals + g, logs = l)
        return g
    }

    fun updateGoal(id: String, change: (Goal) -> Goal) {
        val now = GoalDates.nowIso()
        commit(goals = goals.map { if (it.id == id) change(it).copy(updatedAt = now) else it })
    }

    fun completeGoal(id: String) = updateGoal(id) { it.copy(completedAt = GoalDates.nowIso()) }
    fun reopenGoal(id: String) = updateGoal(id) { it.copy(completedAt = null) }
    fun deleteGoal(id: String) = updateGoal(id) { it.copy(deleted = true) }
    fun restoreGoal(id: String) = updateGoal(id) { it.copy(deleted = false) }

    // ---------- logs ----------

    fun addLog(goalId: String, amount: Double = 1.0) {
        val now = GoalDates.nowIso()
        commit(logs = logs + GoalLog(id = uid(), createdAt = now, updatedAt = now, goalId = goalId, at = now, amount = amount))
    }

    fun undoLastLog(goalId: String) {
        val last = logs.filter { it.goalId == goalId && !it.deleted }.maxByOrNull { it.at } ?: return
        val now = GoalDates.nowIso()
        commit(logs = logs.map { if (it.id == last.id) it.copy(deleted = true, updatedAt = now) else it })
    }

    /** For "do it often" goals: one tap logs today, the next tap removes it. */
    fun toggleToday(goalId: String) {
        val today = GoalDates.today()
        val mine = logs.filter { it.goalId == goalId && !it.deleted && GoalDates.isoToKey(it.at) == today }.map { it.id }.toSet()
        if (mine.isEmpty()) return addLog(goalId, 1.0)
        val now = GoalDates.nowIso()
        commit(logs = logs.map { if (it.id in mine) it.copy(deleted = true, updatedAt = now) else it })
    }

    // ---------- import / export ----------

    fun export(out: OutputStream) {
        out.write(toJson().toString(2).toByteArray())
    }

    /** Merges a Goals export (or an Aside goals export) into what's here. Never removes anything. */
    fun import(input: InputStream): Int {
        val o = JSONObject(input.readBytes().decodeToString())
        val inTasks = o.optJSONArray("tasks").records(::taskFrom)
        val inGoals = o.optJSONArray("goals").records(::goalFrom)
        val inLogs = o.optJSONArray("logs").records(::logFrom)
        val before = tasks.size + goals.size + logs.size
        val merged = JSONObject(extra.toString())
        for (k in o.keys()) if (k !in KNOWN && !merged.has(k)) merged.put(k, o.get(k))
        extra = merged
        commit(
            tasks = mergeById(tasks, inTasks, { it.id }, { it.updatedAt }),
            goals = mergeById(goals, inGoals, { it.id }, { it.updatedAt }),
            logs = mergeById(logs, inLogs, { it.id }, { it.updatedAt }),
        )
        return tasks.size + goals.size + logs.size - before
    }

    // ---------- storage ----------

    private fun commit(tasks: List<Task> = this.tasks, goals: List<Goal> = this.goals, logs: List<GoalLog> = this.logs) {
        this.tasks = tasks
        this.goals = goals
        this.logs = logs
        save()
        listeners.toList().forEach { it() }
    }

    private fun load() {
        val base = file.baseFile
        if (listOf("", ".new", ".bak").none { File(base.path + it).exists() }) return
        try {
            val o = JSONObject(file.readFully().decodeToString())
            tasks = o.optJSONArray("tasks").records(::taskFrom)
            goals = o.optJSONArray("goals").records(::goalFrom)
            logs = o.optJSONArray("logs").records(::logFrom)
            extra = JSONObject().also { e -> for (k in o.keys()) if (k !in KNOWN) e.put(k, o.get(k)) }
        } catch (e: Exception) {
            // Never write over a file we couldn't read: keep it aside so it can be recovered.
            base.copyTo(File(context.filesDir, "goals-unreadable-${System.currentTimeMillis()}.json"), overwrite = true)
        }
    }

    private fun save() {
        snapshotOncePerDay()
        val out = file.startWrite()
        try {
            out.write(toJson().toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
        }
    }

    /** Before the first change of each day, keep yesterday's file (last 14 days kept). */
    private fun snapshotOncePerDay() {
        val base = file.baseFile
        if (!base.exists()) return
        val dir = File(context.filesDir, "goals-backups").apply { mkdirs() }
        val today = File(dir, "goals-${GoalDates.today()}.json")
        if (today.exists()) return
        runCatching { base.copyTo(today, overwrite = true) }
        dir.listFiles()?.sortedByDescending { it.name }?.drop(14)?.forEach { it.delete() }
    }

    private fun toJson(): JSONObject {
        val o = JSONObject(extra.toString())
        o.put("version", extra.optInt("version", 1).coerceAtLeast(1))
        o.put("tasks", JSONArray().apply { tasks.forEach { put(it.toJson()) } })
        o.put("goals", JSONArray().apply { goals.forEach { put(it.toJson()) } })
        o.put("logs", JSONArray().apply { logs.forEach { put(it.toJson()) } })
        return o
    }

    companion object {
        private const val FILE = "goals.json"
        private val KNOWN = setOf("version", "tasks", "goals", "logs")

        private fun uid() = UUID.randomUUID().toString()

        private fun <T> mergeById(a: List<T>, b: List<T>, id: (T) -> String, updated: (T) -> String): List<T> {
            val m = LinkedHashMap<String, T>()
            a.forEach { m[id(it)] = it }
            b.forEach { x -> val y = m[id(x)]; if (y == null || updated(x) > updated(y)) m[id(x)] = x }
            return m.values.toList()
        }

        private fun <T> JSONArray?.records(parse: (JSONObject) -> T?): List<T> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { i -> optJSONObject(i)?.let { runCatching { parse(it) }.getOrNull() } }
        }

        private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)

        private fun taskFrom(o: JSONObject) = Task(
            id = o.getString("id"), createdAt = o.optString("createdAt"), updatedAt = o.optString("updatedAt"),
            deleted = o.optBoolean("deleted"), auto = o.optBoolean("auto"),
            title = o.optString("title"), due = o.str("due") ?: GoalDates.today(), time = o.str("time"),
            repeat = o.str("repeat")?.takeIf { it == "daily" || it == "weekly" },
            goalId = o.str("goalId"), doneAt = o.str("doneAt"), nextId = o.str("nextId"), raw = o,
        )

        private fun goalFrom(o: JSONObject) = Goal(
            id = o.getString("id"), createdAt = o.optString("createdAt"), updatedAt = o.optString("updatedAt"),
            deleted = o.optBoolean("deleted"), title = o.optString("title"), kind = o.optString("kind", "tasks"),
            target = o.optDouble("target", 0.0), start = o.str("start") ?: GoalDates.today(), end = o.str("end"),
            completedAt = o.str("completedAt"), raw = o,
        )

        private fun logFrom(o: JSONObject) = GoalLog(
            id = o.getString("id"), createdAt = o.optString("createdAt"), updatedAt = o.optString("updatedAt"),
            deleted = o.optBoolean("deleted"), goalId = o.getString("goalId"), at = o.optString("at"),
            amount = o.optDouble("amount", 1.0), raw = o,
        )

        /** Start from the record as it was read, so fields we don't know survive. */
        private fun base(raw: JSONObject?) = if (raw == null) JSONObject() else JSONObject(raw.toString())
        private fun JSONObject.putOrNull(k: String, v: Any?) = put(k, v ?: JSONObject.NULL)
        private fun JSONObject.putNum(k: String, v: Double) = put(k, if (v == Math.floor(v) && !v.isInfinite()) v.toLong() else v)

        private fun Task.toJson() = base(raw).apply {
            put("id", id); put("createdAt", createdAt); put("updatedAt", updatedAt)
            if (deleted) put("deleted", true) else remove("deleted")
            if (auto) put("auto", true) else remove("auto")
            put("title", title); put("due", due); putOrNull("time", time); putOrNull("repeat", repeat)
            putOrNull("goalId", goalId); putOrNull("doneAt", doneAt); putOrNull("nextId", nextId)
        }

        private fun Goal.toJson() = base(raw).apply {
            put("id", id); put("createdAt", createdAt); put("updatedAt", updatedAt)
            if (deleted) put("deleted", true) else remove("deleted")
            put("title", title); put("kind", kind); putNum("target", target); put("start", start)
            putOrNull("end", end); putOrNull("completedAt", completedAt)
        }

        private fun GoalLog.toJson() = base(raw).apply {
            put("id", id); put("createdAt", createdAt); put("updatedAt", updatedAt)
            if (deleted) put("deleted", true) else remove("deleted")
            put("goalId", goalId); put("at", at); putNum("amount", amount)
        }
    }
}
