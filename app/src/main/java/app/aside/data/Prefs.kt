package app.aside.data

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)

    private inline fun edit(block: SharedPreferences.Editor.() -> Unit) = sp.edit().apply(block).apply()

    var homeAppCount: Int
        get() = sp.getInt("home_count", 4)
        set(v) = edit { putInt("home_count", v) }

    /** Gravity.START, Gravity.CENTER_HORIZONTAL or Gravity.END */
    var homeAlignment: Int
        get() = sp.getInt("home_align", Gravity.START)
        set(v) = edit { putInt("home_align", v) }

    var showClock: Boolean
        get() = sp.getBoolean("show_clock", true)
        set(v) = edit { putBoolean("show_clock", v) }

    var showAiButton: Boolean
        get() = sp.getBoolean("show_ai", true)
        set(v) = edit { putBoolean("show_ai", v) }

    var showDayProgress: Boolean
        get() = sp.getBoolean("show_day", true)
        set(v) = edit { putBoolean("show_day", v) }

    var showLatestNote: Boolean
        get() = sp.getBoolean("show_latest_note", true)
        set(v) = edit { putBoolean("show_latest_note", v) }

    /** Unsent text in the capture sheet. */
    var captureDraft: String
        get() = sp.getString("capture_draft", "") ?: ""
        set(v) = edit { putString("capture_draft", v) }

    var lastNotesExport: Long
        get() = sp.getLong("last_export", 0)
        set(v) = edit { putLong("last_export", v) }

    var aiAssistant: String
        get() = sp.getString("ai", "gemini") ?: "gemini"
        set(v) = edit { putString("ai", v) }

    var autoLaunch: Boolean
        get() = sp.getBoolean("auto_launch", true)
        set(v) = edit { putBoolean("auto_launch", v) }

    var drawerKeyboard: Boolean
        get() = sp.getBoolean("drawer_keyboard", true)
        set(v) = edit { putBoolean("drawer_keyboard", v) }

    var notesKeyboard: Boolean
        get() = sp.getBoolean("notes_keyboard", true)
        set(v) = edit { putBoolean("notes_keyboard", v) }

    /** Day (days since epoch, local time) the home screen was last opened, for the rating streak. */
    var lastUseDay: Long
        get() = sp.getLong("last_use_day", -1)
        set(v) = edit { putLong("last_use_day", v) }

    /** Consecutive days the home screen has been opened. */
    var useStreak: Int
        get() = sp.getInt("use_streak", 0)
        set(v) = edit { putInt("use_streak", v) }

    /** The Play rating popup has been requested once; never ask again. */
    var reviewAsked: Boolean
        get() = sp.getBoolean("review_asked", false)
        set(v) = edit { putBoolean("review_asked", v) }

    /** Android's "set as default home app" dialog was offered on first launch. */
    var defaultHomeAsked: Boolean
        get() = sp.getBoolean("default_home_asked", false)
        set(v) = edit { putBoolean("default_home_asked", v) }

    /**
     * What a left swipe on home opens: SWIPE_GOALS, SWIPE_APP or SWIPE_NONE. Anyone who had
     * already picked an app keeps it; everyone else gets the Goals page.
     */
    var swipeLeft: String
        get() = sp.getString("swipe_left_mode", null) ?: if (getApp(KEY_SWIPE_LEFT) != null) SWIPE_APP else SWIPE_GOALS
        set(v) = edit { putString("swipe_left_mode", v) }

    var tipShown: Boolean
        get() = sp.getBoolean("tip_shown", false)
        set(v) = edit { putBoolean("tip_shown", v) }

    /** Unsaved text in the quick-note box, so nothing is lost if the process dies. */
    var noteDraft: String
        get() = sp.getString("note_draft", "") ?: ""
        set(v) = edit { putString("note_draft", v) }

    var hiddenApps: Set<String>
        get() = sp.getStringSet("hidden", null)?.toSet() ?: emptySet()
        set(v) = edit { putStringSet("hidden", HashSet(v)) }

    fun getApp(key: String): AppRef? = AppRef.decode(sp.getString("app_$key", null))

    fun setApp(key: String, ref: AppRef?) = edit {
        if (ref == null) remove("app_$key") else putString("app_$key", ref.key)
        // Picking a swipe-left app is what switches swipe left over to it.
        if (key == KEY_SWIPE_LEFT && ref != null) putString("swipe_left_mode", SWIPE_APP)
    }

    companion object {
        const val KEY_SWIPE_LEFT = "swipe_left"
        const val SWIPE_GOALS = "goals"
        const val SWIPE_APP = "app"
        const val SWIPE_NONE = "none"
        const val MAX_HOME_APPS = 8
        fun homeKey(slot: Int) = "home_$slot"
    }
}
