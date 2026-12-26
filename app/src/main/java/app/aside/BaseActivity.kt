package app.aside

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedDispatcher
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.Toast
import app.aside.util.DictationController
import app.aside.util.edgeToEdge

abstract class BaseActivity : Activity() {
    protected val prefs get() = launcher.prefs
    protected val repo get() = launcher.repo
    protected val notesDb get() = launcher.notes

    /** Set by subclasses to receive swipes anywhere on screen (even over child views). */
    protected var gestures: GestureDetector? = null
    protected var dictation: DictationController? = null
    private var pendingMic: (() -> Unit)? = null
    private var backHandler: (() -> Unit)? = null

    /** Custom back behaviour that works for both the back button and the Android 13+ back gesture. */
    protected fun onBack(handler: () -> Unit) {
        backHandler = handler
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { handler() }
        }
    }

    @SuppressLint("GestureBackNavigation") // only reached below API 33; newer versions use onBack()
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val h = backHandler
        if (h != null) h() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdge()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val g = gestures
        // If a fling was handled, cancel the touch for children so it doesn't also count as a tap.
        if (g != null && g.onTouchEvent(ev) && ev.actionMasked == MotionEvent.ACTION_UP) {
            ev.action = MotionEvent.ACTION_CANCEL
        }
        return super.dispatchTouchEvent(ev)
    }

    fun withMic(action: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pendingMic = action
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        val action = pendingMic
        pendingMic = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) action?.invoke()
        else toast("Microphone permission is needed for voice notes")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_SPEECH && resultCode == RESULT_OK) dictation?.onFallbackResult(data)
        else @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
    }

    fun toast(msg: CharSequence) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    fun startSafely(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: Exception) {
        toast("No app found for that")
        false
    }

    companion object {
        const val REQ_MIC = 41
        const val REQ_SPEECH = 42
    }
}
