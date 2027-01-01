package app.aside.util

import android.app.Activity
import app.aside.launcher
import com.google.android.play.core.review.ReviewManagerFactory
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Asks for a Google Play rating exactly once, after the launcher has been used on
 * [STREAK_DAYS] consecutive days. Uses Play's in-app review sheet, so the user rates
 * without leaving Aside. Google has the final say and may skip showing it (quota);
 * either way we never ask again once the sheet has been launched.
 */
object PlayReview {
    private const val STREAK_DAYS = 3

    /** A request is in flight; stops quick repeated home presses from asking twice. */
    private var requesting = false

    fun onHomeOpened(activity: Activity) {
        val prefs = activity.launcher.prefs
        if (prefs.reviewAsked || requesting) return

        // Count consecutive days. Only touches storage once a day, not on every resume.
        val today = localDay()
        val last = prefs.lastUseDay
        if (today != last) {
            prefs.useStreak = if (today == last + 1) prefs.useStreak + 1 else 1 // gap or clock change: restart
            prefs.lastUseDay = today
        }
        if (prefs.useStreak >= STREAK_DAYS) request(activity)
    }

    private fun request(activity: Activity) {
        requesting = true
        // Let the home screen settle (and gain focus) before asking Play.
        activity.window.decorView.postDelayed({ ask(activity) }, 1000)
    }

    private fun ask(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) { requesting = false; return }
        val manager = ReviewManagerFactory.create(activity.applicationContext)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            requesting = false
            val prefs = activity.launcher.prefs
            when {
                // No Play Store (or Play refused): nothing can ever show, so stop trying.
                !task.isSuccessful -> prefs.reviewAsked = true
                // The user already left the home screen: try again next time it opens,
                // so the sheet never pops up over another app.
                activity.isFinishing || activity.isDestroyed || !activity.hasWindowFocus() -> Unit
                else -> {
                    prefs.reviewAsked = true // mark before launching, so it can never show twice
                    manager.launchReviewFlow(activity, task.result)
                }
            }
        }
    }

    private fun localDay(): Long {
        val c = Calendar.getInstance()
        val offset = c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)
        return TimeUnit.MILLISECONDS.toDays(c.timeInMillis + offset)
    }
}
