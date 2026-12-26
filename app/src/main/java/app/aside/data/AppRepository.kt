package app.aside.data

import android.app.Activity
import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import android.widget.Toast
import java.text.Collator
import java.util.concurrent.Executors

/**
 * Single in-memory cache of launchable apps (all profiles). Loaded once off the main
 * thread and refreshed only when the system reports a package/profile change, so opening
 * the drawer never re-queries the package manager.
 */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    private val usage = context.getSharedPreferences("usage", Context.MODE_PRIVATE)

    @Volatile
    var apps: List<AppInfo> = emptyList()
        private set
    var loaded = false
        private set

    init {
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
            override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
            override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
            override fun onPackagesAvailable(p: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
            override fun onPackagesUnavailable(p: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        }, main)

        // Work profile / private space being paused or resumed.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            if (Build.VERSION.SDK_INT >= 35) {
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = refresh()
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        refresh()
    }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    fun refresh() {
        executor.execute {
            val list = load()
            main.post {
                apps = list
                loaded = true
                listeners.toList().forEach { it() }
            }
        }
    }

    private fun load(): List<AppInfo> {
        val own = context.packageName
        val me = Process.myUserHandle()
        val pm = context.packageManager
        val result = ArrayList<AppInfo>(256)
        for (user in userManager.userProfiles) {
            try {
                if (user != me && userManager.isQuietModeEnabled(user)) continue
                val serial = userManager.getSerialNumberForUser(user)
                for (info in launcherApps.getActivityList(null, user)) {
                    val cn = info.componentName
                    if (cn.packageName == own) continue
                    val raw = info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName }
                    val label = if (user == me) raw else pm.getUserBadgedLabel(raw, user).toString()
                    result += AppInfo(label, AppRef(cn.packageName, cn.className, serial), user)
                }
            } catch (_: SecurityException) {
                // Profile not accessible; skip it.
            }
        }
        val collator = Collator.getInstance()
        return result.sortedWith(compareBy(collator) { it.label })
    }

    /** Most-opened apps (opened at least twice), for the drawer's "Frequent" section. */
    fun frequent(from: List<AppInfo>, limit: Int): List<AppInfo> = from
        .map { it to usage.getInt(it.ref.key, 0) }
        .filter { it.second >= 2 }
        .sortedByDescending { it.second }
        .take(limit)
        .map { it.first }

    fun find(ref: AppRef): AppInfo? = apps.firstOrNull { it.ref == ref }

    fun findByPackage(pkg: String): AppInfo? = apps.firstOrNull { it.ref.pkg == pkg }

    fun launch(activity: Activity, app: AppInfo, from: View? = null) {
        val bounds = from?.let { v -> Rect().also { v.getGlobalVisibleRect(it) } }
        val opts = from?.let {
            ActivityOptions.makeClipRevealAnimation(it, 0, 0, it.width, it.height).toBundle()
        }
        try {
            launcherApps.startMainActivity(app.component, app.user, bounds, opts)
            usage.edit().putInt(app.ref.key, usage.getInt(app.ref.key, 0) + 1).apply()
        } catch (e: Exception) {
            Toast.makeText(activity, "Can't open ${app.label}", Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    fun openAppInfo(app: AppInfo) {
        try {
            launcherApps.startAppDetailsActivity(app.component, app.user, null, null)
        } catch (_: Exception) {
        }
    }

    fun isMainProfile(app: AppInfo) = app.user == Process.myUserHandle()
}
