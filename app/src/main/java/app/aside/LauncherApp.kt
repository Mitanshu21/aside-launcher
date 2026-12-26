package app.aside

import android.app.Application
import android.content.Context
import app.aside.data.AppRepository
import app.aside.data.NotesDb
import app.aside.data.Prefs

class LauncherApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var repo: AppRepository
        private set
    val notes: NotesDb by lazy { NotesDb(this) }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        repo = AppRepository(this) // starts loading the app list in the background immediately
    }
}

val Context.launcher: LauncherApp get() = applicationContext as LauncherApp
