package app.aside.ui

import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.data.AppRef
import app.aside.data.Prefs
import app.aside.util.AiAssistants
import app.aside.util.dialog
import app.aside.util.padForSystemBars

class SettingsActivity : BaseActivity() {
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<View>(R.id.root).padForSystemBars()
        container = findViewById(R.id.container)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        container.removeAllViews()
        container.addView(TextView(this).apply {
            text = "Settings"
            textSize = 32f
            setTextColor(getColor(R.color.text))
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        })

        section("General")
        row("Default launcher", if (isDefaultLauncher()) "Aside Launcher is your home app · tap to change" else "Not set · tap to make Aside your home app") {
            requestDefaultLauncher()
        }

        section("Home screen")
        row("Number of apps", "${prefs.homeAppCount}") {
            val options = (0..Prefs.MAX_HOME_APPS).map { it.toString() }.toTypedArray()
            dialog().setTitle("Apps on home").setSingleChoiceItems(options, prefs.homeAppCount) { d, w ->
                prefs.homeAppCount = w; d.dismiss(); build()
            }.show()
        }
        val aligns = listOf(Gravity.START to "Left", Gravity.CENTER_HORIZONTAL to "Center", Gravity.END to "Right")
        row("Alignment", aligns.firstOrNull { it.first == prefs.homeAlignment }?.second ?: "Left") {
            dialog().setTitle("Alignment")
                .setSingleChoiceItems(aligns.map { it.second }.toTypedArray(), aligns.indexOfFirst { it.first == prefs.homeAlignment }) { d, w ->
                    prefs.homeAlignment = aligns[w].first; d.dismiss(); build()
                }.show()
        }
        toggle("Show clock & date", prefs.showClock) { prefs.showClock = it }
        toggle("Show time left today", prefs.showDayProgress) { prefs.showDayProgress = it }
        toggle("Show latest note on home", prefs.showLatestNote) { prefs.showLatestNote = it }
        row("Swipe left opens", appLabel(prefs.getApp(Prefs.KEY_SWIPE_LEFT)) ?: "Nothing") {
            dialog().setTitle("Swipe left opens")
                .setItems(arrayOf("Choose app…", "Nothing")) { _, w ->
                    if (w == 0) pick(Prefs.KEY_SWIPE_LEFT) else { prefs.setApp(Prefs.KEY_SWIPE_LEFT, null); build() }
                }.show()
        }

        section("AI assistant")
        row("Assistant", AiAssistants.label(this)) { AiAssistants.choose(this) { build() } }
        toggle("Show capture bar on home", prefs.showAiButton) { prefs.showAiButton = it }

        section("App drawer")
        toggle("Auto-open when only one app matches", prefs.autoLaunch) { prefs.autoLaunch = it }
        toggle("Show keyboard when opened", prefs.drawerKeyboard) { prefs.drawerKeyboard = it }
        val hidden = prefs.hiddenApps.toList()
        row("Hidden apps", if (hidden.isEmpty()) "None (long-press an app in the drawer to hide it)" else "${hidden.size} hidden · tap to unhide") {
            if (hidden.isEmpty()) return@row
            val labels = hidden.map { appLabel(AppRef.decode(it)) ?: it }.toTypedArray()
            dialog().setTitle("Tap to unhide").setItems(labels) { _, w ->
                prefs.hiddenApps = prefs.hiddenApps - hidden[w]; build()
            }.show()
        }

        section("Notes")
        toggle("Open keyboard instantly", prefs.notesKeyboard) { prefs.notesKeyboard = it }

        section("Gestures")
        row(
            "How to use",
            "Capture bar — type or speak, then Ask AI or Save note\n" +
                "Swipe up — apps (type anything to ask AI, note or search)\nSwipe right — notes\n" +
                "Swipe left — your chosen app\nSwipe down — notifications\n" +
                "Long-press empty space — settings\nLong-press a home app — change it\n" +
                "Long-press capture bar — change assistant\nTap clock / date — alarms / calendar",
            null,
        )
    }

    private fun appLabel(ref: AppRef?) = ref?.let { repo.find(it)?.label }

    private fun pick(key: String) {
        startActivity(Intent(this, AppDrawerActivity::class.java).putExtra(AppDrawerActivity.EXTRA_PICK, key))
    }

    private fun section(title: String) {
        val tv = layoutInflater.inflate(R.layout.item_section, container, false) as TextView
        tv.text = title
        container.addView(tv)
    }

    private fun row(title: String, value: String?, onClick: (() -> Unit)?) {
        val v = layoutInflater.inflate(R.layout.item_setting, container, false)
        v.findViewById<TextView>(R.id.title).text = title
        val tv = v.findViewById<TextView>(R.id.value)
        if (value == null) tv.visibility = View.GONE else tv.text = value
        if (onClick != null) v.setOnClickListener { onClick() } else v.background = null
        container.addView(v)
    }

    private fun toggle(title: String, value: Boolean, set: (Boolean) -> Unit) =
        row(title, if (value) "On" else "Off") { set(!value); build() }

    @Suppress("DEPRECATION")
    private fun isDefaultLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            return getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
    }

    @Suppress("DEPRECATION")
    private fun requestDefaultLauncher() {
        if (isDefaultLauncher()) {
            // Already home: let the user switch away if they want to.
            openHomeSettings()
            return
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                try {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME_ROLE)
                    return
                } catch (_: Exception) {
                }
            }
        }
        openHomeSettings()
    }

    /**
     * Some OEM skins (ColorOS/OxygenOS, MIUI, One UI) silently decline the role dialog.
     * If we still aren't home afterwards, send the user to the system picker instead.
     */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_HOME_ROLE) {
            if (isDefaultLauncher()) toast("Aside is now your home app")
            else openHomeSettings()
            build()
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun openHomeSettings() {
        val candidates = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            try {
                startActivity(intent)
                if (intent.action != Settings.ACTION_HOME_SETTINGS) {
                    toast("Open Default apps → Home app and choose Aside Launcher")
                }
                return
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val REQ_HOME_ROLE = 7
    }
}
