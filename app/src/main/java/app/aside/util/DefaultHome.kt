package app.aside.util

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast

/** Checking for and asking to become the phone's home app (default launcher). */
object DefaultHome {
    const val REQ_ROLE = 7

    /** When the role dialog was opened, to spot OEM skins that decline it without showing it. */
    private var requestedAt = 0L

    @Suppress("DEPRECATION")
    fun isDefault(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            return ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == ctx.packageName
    }

    /** Can Android show its one-tap "set as default home app" dialog here? */
    fun canAskInline(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 29 &&
            ctx.getSystemService(RoleManager::class.java).isRoleAvailable(RoleManager.ROLE_HOME)

    /**
     * Shows Android's one-tap dialog where possible, otherwise the system Home app setting.
     * The result arrives in the activity's onActivityResult with [REQ_ROLE]; pass it to [onResult].
     */
    @Suppress("DEPRECATION")
    fun request(activity: Activity) {
        if (canAskInline(activity)) {
            try {
                requestedAt = SystemClock.elapsedRealtime()
                activity.startActivityForResult(
                    activity.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME),
                    REQ_ROLE,
                )
                return
            } catch (_: Exception) {
            }
        }
        openHomeSettings(activity)
    }

    /**
     * After the role dialog. Some OEM skins (ColorOS/OxygenOS, MIUI, One UI) decline it
     * instantly without showing anything; only then fall back to the system setting,
     * so a user who tapped "Cancel" isn't pushed into Settings.
     * @return true if Aside is now the home app.
     */
    fun onResult(activity: Activity): Boolean {
        if (isDefault(activity)) return true
        val declinedSilently = SystemClock.elapsedRealtime() - requestedAt < 600
        if (declinedSilently) openHomeSettings(activity)
        return false
    }

    fun openHomeSettings(activity: Activity) {
        val candidates = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            try {
                activity.startActivity(intent)
                if (intent.action != Settings.ACTION_HOME_SETTINGS) {
                    Toast.makeText(activity, "Open Default apps → Home app and choose Aside Launcher", Toast.LENGTH_LONG).show()
                }
                return
            } catch (_: Exception) {
            }
        }
    }
}
