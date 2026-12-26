package app.aside.ui

import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.aside.BaseActivity
import app.aside.R
import app.aside.data.AppRef
import app.aside.data.NotesBackup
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
        val last = prefs.lastNotesExport
        row(
            "Export notes",
            "Save all notes and voice recordings as one .zip · " +
                if (last == 0L) "never exported" else "last " + DateUtils.getRelativeTimeSpanString(last),
        ) { startExport() }
        row("Import notes", "Restore from an Aside .zip backup · existing notes are kept") { startImport() }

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

        section("About")
        row("Privacy policy", "No data leaves your phone · tap to read") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL)))
            } catch (_: android.content.ActivityNotFoundException) {
                android.widget.Toast.makeText(this, PRIVACY_URL, android.widget.Toast.LENGTH_LONG).show()
            }
        }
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
    @Suppress("DEPRECATION")
    private fun startExport() {
        val day = android.text.format.DateFormat.format("yyyy-MM-dd", System.currentTimeMillis())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/zip")
            .putExtra(Intent.EXTRA_TITLE, "aside-notes-$day.zip")
        try {
            startActivityForResult(intent, REQ_EXPORT)
        } catch (_: Exception) {
            toast("No file picker available")
        }
    }

    @Suppress("DEPRECATION")
    private fun startImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*") // some file managers label .zip as octet-stream
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        try {
            startActivityForResult(intent, REQ_IMPORT)
        } catch (_: Exception) {
            toast("No file picker available")
        }
    }

    /** Runs backup I/O off the main thread, then reports on it. */
    private fun runBackup(work: () -> String) {
        toast("Working…")
        Thread {
            val message = try {
                work()
            } catch (e: Exception) {
                "Failed: ${e.message ?: e.javaClass.simpleName}"
            }
            runOnUiThread {
                if (!isDestroyed) {
                    toast(message)
                    build()
                }
            }
        }.start()
    }

    private fun export(uri: Uri) = runBackup {
        val r = contentResolver.openOutputStream(uri, "wt")?.use { NotesBackup.export(this, notesDb, it) }
            ?: throw java.io.IOException("Can't write to that location")
        prefs.lastNotesExport = System.currentTimeMillis()
        "Exported ${r.notes} notes, ${r.recordings} recordings"
    }

    private fun import(uri: Uri) = runBackup {
        val r = contentResolver.openInputStream(uri)?.use { NotesBackup.import(this, notesDb, it) }
            ?: throw java.io.IOException("Can't read that file")
        if (r.notes == 0) "Nothing new to import, all notes already here"
        else "Imported ${r.notes} notes, ${r.recordings} recordings"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_EXPORT || requestCode == REQ_IMPORT) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) {
                if (requestCode == REQ_EXPORT) export(uri) else import(uri)
            }
            return
        }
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
        private const val REQ_EXPORT = 8
        private const val REQ_IMPORT = 9
        private const val PRIVACY_URL = "https://mitanshu21.github.io/aside-launcher/privacy.html"
    }
}
