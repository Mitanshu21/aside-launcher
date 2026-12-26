package app.aside.util

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import kotlin.math.abs

enum class Swipe { LEFT, RIGHT, UP, DOWN }

/** Fling detector tuned to ignore small scrolls/taps. [onSwipe] returns true if it handled the swipe. */
fun createSwipeDetector(ctx: Context, onSwipe: (Swipe) -> Boolean): GestureDetector {
    val d = ctx.resources.displayMetrics.density
    val minDist = 64 * d
    val minVel = 300 * d
    return GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            val start = e1 ?: return false
            val dx = e2.x - start.x
            val dy = e2.y - start.y
            return when {
                abs(dx) > abs(dy) * 1.3f && abs(dx) > minDist && abs(vx) > minVel ->
                    onSwipe(if (dx > 0) Swipe.RIGHT else Swipe.LEFT)
                abs(dy) > abs(dx) * 1.3f && abs(dy) > minDist && abs(vy) > minVel ->
                    onSwipe(if (dy > 0) Swipe.DOWN else Swipe.UP)
                else -> false
            }
        }
    })
}

/** Draw behind the system bars; views pad themselves with [padForSystemBars]. */
@Suppress("DEPRECATION")
fun Activity.edgeToEdge() {
    if (Build.VERSION.SDK_INT >= 30) {
        window.setDecorFitsSystemWindows(false)
    } else {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }
}

@Suppress("DEPRECATION")
fun View.padForSystemBars(includeIme: Boolean = true) {
    val l = paddingLeft
    val t = paddingTop
    val r = paddingRight
    val b = paddingBottom
    setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            var mask = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            if (includeIme) mask = mask or WindowInsets.Type.ime()
            val i = insets.getInsets(mask)
            v.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom)
        } else {
            v.setPadding(
                l + insets.systemWindowInsetLeft, t + insets.systemWindowInsetTop,
                r + insets.systemWindowInsetRight, b + insets.systemWindowInsetBottom,
            )
        }
        insets
    }
    requestApplyInsets()
}

@Suppress("DEPRECATION")
fun Activity.slide(enter: Int, exit: Int) = overridePendingTransition(enter, exit)

fun Context.dialog(): AlertDialog.Builder =
    AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)

@SuppressLint("WrongConstant", "PrivateApi")
fun expandNotifications(ctx: Context) {
    try {
        val sb = ctx.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
    } catch (_: Exception) {
    }
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
