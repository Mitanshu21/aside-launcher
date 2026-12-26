package app.aside.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Notes backup as a single .zip:
 *   notes.json        all notes (text, timestamps, recording file name)
 *   voice/<name>.m4a  voice recordings
 * Import merges into existing notes and skips duplicates, so importing twice is harmless.
 */
object NotesBackup {
    private const val FORMAT_VERSION = 1
    private const val NOTES_ENTRY = "notes.json"
    private const val VOICE_DIR = "voice/"
    private const val MAX_JSON_BYTES = 20L * 1024 * 1024
    private val SAFE_NAME = Regex("^[A-Za-z0-9._-]{1,128}$")

    data class Result(val notes: Int, val recordings: Int)

    fun export(context: Context, db: NotesDb, out: OutputStream): Result {
        val notes = db.all()
        var recordings = 0
        ZipOutputStream(BufferedOutputStream(out)).use { zip ->
            val array = JSONArray()
            for (n in notes) {
                array.put(JSONObject().apply {
                    put("text", n.text)
                    put("created", n.createdAt)
                    put("updated", n.updatedAt)
                    put("audioMs", n.audioMs)
                    n.audioPath?.let { put("audio", File(it).name) }
                })
            }
            val json = JSONObject()
                .put("app", "aside")
                .put("version", FORMAT_VERSION)
                .put("exportedAt", System.currentTimeMillis())
                .put("notes", array)
            zip.putNextEntry(ZipEntry(NOTES_ENTRY))
            zip.write(json.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            for (n in notes) {
                val file = n.audioPath?.let(::File) ?: continue
                if (!file.isFile) continue
                zip.putNextEntry(ZipEntry(VOICE_DIR + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                recordings++
            }
        }
        return Result(notes.size, recordings)
    }

    fun import(context: Context, db: NotesDb, input: InputStream): Result {
        val voiceDir = File(context.filesDir, "voice").apply { mkdirs() }
        var json: String? = null
        var recordings = 0

        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    entry.isDirectory -> Unit
                    name == NOTES_ENTRY -> json = readCapped(zip)
                    name.startsWith(VOICE_DIR) -> {
                        // Only plain file names: no paths, so a crafted zip can't write elsewhere.
                        val fileName = name.removePrefix(VOICE_DIR)
                        if (SAFE_NAME.matches(fileName)) {
                            val target = File(voiceDir, fileName)
                            if (!target.exists()) {
                                val tmp = File(voiceDir, "$fileName.part")
                                tmp.outputStream().use { zip.copyTo(it) }
                                if (tmp.renameTo(target)) recordings++ else tmp.delete()
                            }
                        }
                    }
                }
                zip.closeEntry()
            }
        }

        val root = JSONObject(json ?: throw IOException("Not an Aside backup (notes.json missing)"))
        if (root.optString("app") != "aside") throw IOException("Not an Aside backup")
        val array = root.getJSONArray("notes")
        var added = 0
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val text = o.optString("text", "")
            val created = o.optLong("created", System.currentTimeMillis())
            if (db.exists(created, text)) continue
            val audioName = o.optString("audio", "").takeIf { SAFE_NAME.matches(it) }
            val audioFile = audioName?.let { File(voiceDir, it) }?.takeIf { it.isFile }
            if (text.isBlank() && audioFile == null) continue
            db.insertRaw(
                text = text,
                audioPath = audioFile?.absolutePath,
                audioMs = if (audioFile != null) o.optLong("audioMs", 0) else 0,
                created = created,
                updated = o.optLong("updated", created),
            )
            added++
        }
        return Result(added, recordings)
    }

    private fun readCapped(input: InputStream): String {
        val buf = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            total += n
            if (total > MAX_JSON_BYTES) throw IOException("Backup file is too large")
            buf.write(chunk, 0, n)
        }
        return buf.toString(Charsets.UTF_8.name())
    }
}
