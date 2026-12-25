package com.arsip.pesan

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Environment
import java.io.File

class Db(c: Context) : SQLiteOpenHelper(c, "chat.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) = d.execSQL(
        "CREATE TABLE msg(chat TEXT, sender TEXT, body TEXT, time INTEGER, deleted INTEGER DEFAULT 0, UNIQUE(chat,sender,time))")
    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}

    /** Mengembalikan true jika sebuah pesan baru saja ditandai dihapus. */
    fun save(chat: String, sender: String, body: String, time: Long): Boolean {
        val removed = listOf("Pesan ini telah dihapus", "Pesan ini dihapus", "This message was deleted")
            .any { body.contains(it, true) }
        if (removed) return writableDatabase.compileStatement(
            "UPDATE msg SET deleted=1 WHERE chat=? AND sender=? AND time=? AND deleted=0").use {
            it.bindString(1, chat); it.bindString(2, sender); it.bindLong(3, time)
            it.executeUpdateDelete() > 0
        }
        writableDatabase.execSQL("INSERT OR IGNORE INTO msg(chat,sender,time,body) VALUES(?,?,?,?)", arrayOf<Any>(chat, sender, time, body))
        return false
    }

    fun hide(chat: String) = writableDatabase.execSQL("UPDATE msg SET deleted=2, body='' WHERE chat=?", arrayOf<Any>(chat))

    fun hide(m: Msg) = writableDatabase.execSQL("UPDATE msg SET deleted=2, body='' WHERE chat=? AND sender=? AND time=?",
        arrayOf<Any>(m.chat, m.sender, m.time))

    fun all(): List<Msg> = readableDatabase.rawQuery(
        "SELECT chat,sender,body,time,deleted FROM msg WHERE deleted<2 ORDER BY time DESC LIMIT 3000", null
    ).use { c ->
        buildList { while (c.moveToNext()) add(Msg(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4) == 1)) }
    }
}

data class Msg(val chat: String, val sender: String, val body: String, val time: Long, val deleted: Boolean)

object Files {
    private val roots = listOf(
        "Android/media/com.whatsapp/WhatsApp/Media",
        "Android/media/com.whatsapp.w4b/WhatsApp Business/Media")

    fun dir(c: Context, type: String) = File(c.getExternalFilesDir(null), type).apply { mkdirs() }

    // Nama salinan memuat hash path asli; daftar path disimpan agar tahu apakah asli masih ada.
    private fun map(c: Context) = c.getSharedPreferences("asal", 0)

    @Synchronized
    fun backup(c: Context) {
        if (!Environment.isExternalStorageManager()) return
        val prefs = c.getSharedPreferences("cfg", 0)
        if (!prefs.contains("mulai")) prefs.edit().putLong("mulai", System.currentTimeMillis()).apply()
        val start = prefs.getLong("mulai", 0)
        for (r in roots) {
            val root = File(Environment.getExternalStorageDirectory(), r)
            copy(c, File(root, ".Statuses"), "status", 0)
            root.listFiles()?.filter { !it.name.startsWith(".") }?.forEach { copy(c, it, "media", start) }
        }
        checkGone(c)
        prune(c)
    }

    fun list(c: Context, type: String) = dir(c, type).listFiles().orEmpty().toList()

    // Media yang sudah hilang dari WhatsApp tidak ikut dibersihkan, karena salinan ini satu-satunya.
    // Status memang kedaluwarsa sendiri, jadi dibersihkan menurut umur saja.
    fun old(c: Context, days: Int): List<File> {
        if (days <= 0) return emptyList()
        val limit = System.currentTimeMillis() - days * 86_400_000L
        return list(c, "media").filter { it.lastModified() < limit && !isGone(c, it) } +
            list(c, "status").filter { it.lastModified() < limit }
    }

    private fun prune(c: Context) {
        val old = old(c, c.getSharedPreferences("cfg", 0).getInt("umur", 0))
        old.forEach { remove(c, it) }
        if (old.isNotEmpty()) Events.changed()
    }

    // Memberi tahu sekali untuk tiap file yang hilang dari WhatsApp.
    private fun checkGone(c: Context) {
        val seen = c.getSharedPreferences("hilang", 0)
        // Pemeriksaan pertama hanya mencatat, agar file lama tidak membanjiri pemberitahuan.
        val first = !seen.contains("siap")
        val edit = seen.edit().putBoolean("siap", true)
        for (type in listOf("media", "status")) dir(c, type).listFiles().orEmpty().forEach { f ->
            if (seen.contains(f.name) || !isGone(c, f)) return@forEach
            edit.putBoolean(f.name, true)
            Events.changed()
            // Status yang sudah sekitar sehari dianggap kedaluwarsa, bukan dihapus.
            val expired = type == "status" && System.currentTimeMillis() - f.lastModified() > 23 * 3_600_000L
            if (!first && !expired) Notify.file(c, type, f.name)
        }
        edit.apply()
    }

    private fun copy(c: Context, from: File, type: String, since: Long) {
        from.walk().onEnter { it.name != "Sent" && it.name != "Private" }
            .filter { it.isFile && !it.name.startsWith(".") && it.lastModified() >= since && it.length() < 100_000_000 }
            .forEach { f ->
                val out = File(dir(c, type), "${f.path.hashCode()}_${f.name}")
                if (!c.getSharedPreferences("buang", 0).contains(out.name) && out.length() != f.length()) runCatching {
                    f.copyTo(out, true)
                    out.setLastModified(f.lastModified())
                    map(c).edit().putString(out.name, f.path).apply()
                    Events.changed()
                }
            }
    }

    @Synchronized
    fun remove(c: Context, copy: File) {
        c.getSharedPreferences("buang", 0).edit().putBoolean(copy.name, true).apply()
        copy.delete()
    }

    fun isGone(c: Context, copy: File) = map(c).getString(copy.name, null)?.let { !File(it).exists() } ?: false
}
