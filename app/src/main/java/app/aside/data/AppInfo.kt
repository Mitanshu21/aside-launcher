package app.aside.data

import android.content.ComponentName
import android.os.UserHandle
import java.text.Normalizer

/** Stable, serialisable pointer to a launchable activity in a given user profile. */
data class AppRef(val pkg: String, val cls: String, val userSerial: Long) {
    val key: String get() = "$pkg/$cls/$userSerial"

    companion object {
        fun decode(s: String?): AppRef? {
            val p = s?.split('/') ?: return null
            if (p.size != 3) return null
            return AppRef(p[0], p[1], p[2].toLongOrNull() ?: return null)
        }
    }
}

class AppInfo(val label: String, val ref: AppRef, val user: UserHandle) {
    val component: ComponentName get() = ComponentName(ref.pkg, ref.cls)

    // Pre-computed once at load so search is just string comparisons.
    private val norm = normalizeForSearch(label)
    private val words = norm.split(' ', '-', '_', '.', ':', '&').filter { it.isNotEmpty() }
    private val initials = words.joinToString("") { it.take(1) }

    /** Lower is better; -1 means no match. */
    fun matchScore(query: String): Int = when {
        norm.startsWith(query) -> 0
        words.any { it.startsWith(query) } -> 1
        query.length > 1 && initials.startsWith(query) -> 2
        norm.contains(query) -> 3
        else -> -1
    }
}

private val MARKS = Regex("\\p{Mn}+")

fun normalizeForSearch(s: CharSequence): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase().trim()
