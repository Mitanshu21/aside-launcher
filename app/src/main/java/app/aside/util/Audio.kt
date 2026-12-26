package app.aside.util

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File

/** Records AAC voice notes (~64 kbps, ≈0.5 MB/min) into filesDir/voice. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val isRecording get() = recorder != null
    val elapsedMs get() = if (isRecording) SystemClock.elapsedRealtime() - startedAt else 0L

    fun start(): Boolean {
        if (isRecording) return true
        val dir = File(context.filesDir, "voice").apply { mkdirs() }
        val f = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = f
            startedAt = SystemClock.elapsedRealtime()
            true
        } catch (e: Exception) {
            r.release()
            f.delete()
            false
        }
    }

    /** Stops and returns the file and its duration, or null if nothing usable was recorded. */
    fun stop(): Pair<File, Long>? {
        val r = recorder ?: return null
        val ms = elapsedMs
        val f = file
        recorder = null
        file = null
        return try {
            r.stop()
            if (f != null) f to ms else null
        } catch (e: RuntimeException) { // thrown when stopped too quickly
            f?.delete()
            null
        } finally {
            r.release()
        }
    }

    fun cancel() {
        stop()?.first?.delete()
    }
}

class AudioPlayer {
    private var player: MediaPlayer? = null
    var currentPath: String? = null
        private set

    fun isPlaying(path: String?) = path != null && path == currentPath

    fun play(path: String, onDone: () -> Unit): Boolean {
        stop()
        return try {
            player = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { stop(); onDone() }
                prepare()
                start()
            }
            currentPath = path
            true
        } catch (e: Exception) {
            stop()
            false
        }
    }

    fun stop() {
        player?.release()
        player = null
        currentPath = null
    }
}
