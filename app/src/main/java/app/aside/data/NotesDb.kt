package app.aside.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class Note(
    val id: Long,
    val text: String,
    val audioPath: String?,
    val audioMs: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Tiny SQLite store for notes. Voice recordings live as .m4a files in filesDir/voice. */
class NotesDb(context: Context) : SQLiteOpenHelper(context, "notes.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE notes(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL DEFAULT '',
                audio TEXT,
                audio_ms INTEGER NOT NULL DEFAULT 0,
                created INTEGER NOT NULL,
                updated INTEGER NOT NULL)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun all(): List<Note> = readableDatabase
        .query("notes", null, null, null, null, null, "updated DESC")
        .use { c -> buildList { while (c.moveToNext()) add(c.toNote()) } }

    fun latest(): Note? = readableDatabase
        .query("notes", null, null, null, null, null, "updated DESC", "1")
        .use { c -> if (c.moveToFirst()) c.toNote() else null }

    fun get(id: Long): Note? = readableDatabase
        .query("notes", null, "_id=?", arrayOf(id.toString()), null, null, null)
        .use { c -> if (c.moveToFirst()) c.toNote() else null }

    fun insert(text: String, audioPath: String? = null, audioMs: Long = 0): Long {
        val now = System.currentTimeMillis()
        return writableDatabase.insert("notes", null, ContentValues().apply {
            put("text", text)
            put("audio", audioPath)
            put("audio_ms", audioMs)
            put("created", now)
            put("updated", now)
        })
    }

    /** Insert keeping original timestamps (used by import). */
    fun insertRaw(text: String, audioPath: String?, audioMs: Long, created: Long, updated: Long): Long =
        writableDatabase.insert("notes", null, ContentValues().apply {
            put("text", text)
            put("audio", audioPath)
            put("audio_ms", audioMs)
            put("created", created)
            put("updated", updated)
        })

    /** Same creation time + same text = same note (used to skip duplicates on import). */
    fun exists(created: Long, text: String): Boolean = readableDatabase
        .query("notes", arrayOf("_id"), "created=? AND text=?", arrayOf(created.toString(), text), null, null, null, "1")
        .use { it.moveToFirst() }

    fun updateText(id: Long, text: String) {
        writableDatabase.update("notes", ContentValues().apply {
            put("text", text)
            put("updated", System.currentTimeMillis())
        }, "_id=?", arrayOf(id.toString()))
    }

    fun delete(note: Note) {
        writableDatabase.delete("notes", "_id=?", arrayOf(note.id.toString()))
        note.audioPath?.let { File(it).delete() }
    }

    private fun Cursor.toNote() = Note(
        id = getLong(getColumnIndexOrThrow("_id")),
        text = getString(getColumnIndexOrThrow("text")),
        audioPath = getString(getColumnIndexOrThrow("audio")),
        audioMs = getLong(getColumnIndexOrThrow("audio_ms")),
        createdAt = getLong(getColumnIndexOrThrow("created")),
        updatedAt = getLong(getColumnIndexOrThrow("updated")),
    )
}
