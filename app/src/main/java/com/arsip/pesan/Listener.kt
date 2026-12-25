package com.arsip.pesan

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.io.File

class Listener : NotificationListenerService() {
    private var thread: HandlerThread? = null

    override fun onListenerConnected() {
        thread?.quit()
        val t = HandlerThread("backup").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        h.post(object : Runnable {
            override fun run() { runCatching { Files.backup(this@Listener) }; h.postDelayed(this, 10_000) }
        })
    }

    override fun onListenerDisconnected() { thread?.quit() }

    override fun onNotificationPosted(s: StatusBarNotification) {
        if (s.packageName != "com.whatsapp" && s.packageName != "com.whatsapp.w4b") return
        val n = s.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val x = n.extras
        val chat = (x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: x.getCharSequence(Notification.EXTRA_TITLE))?.toString()
            ?.replace(Regex(" \\(\\d+ (pesan|messages?)( baru| new)?\\).*$"), "") ?: return
        val db = Db(this)
        @Suppress("DEPRECATION")
        val list = x.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (list != null) list.filterIsInstance<Bundle>().forEach {
            val body = it.getCharSequence("text")?.toString() ?: return@forEach
            val gone = db.save(chat, it.getCharSequence("sender")?.toString()
                // Tanpa pengirim berarti balasan milik pengguna sendiri.
                ?: if (it.containsKey("sender_person")) chat else "Anda", body, it.getLong("time"))
            if (gone) Notify.chat(this, chat)
        } else x.getCharSequence(Notification.EXTRA_TEXT)?.let {
            if (db.save(chat, chat, it.toString(), n.`when`)) Notify.chat(this, chat)
        }
        db.close()
        Events.changed()
        saveAvatar(chat, n.getLargeIcon() ?: n.smallIcon)
    }

    // Foto profil kadang hanya muncul di notifikasi baru, bukan untuk semua kontak.
    private fun saveAvatar(chat: String, icon: Icon?) {
        if (icon == null) return
        runCatching {
            val d = icon.loadDrawable(this) ?: return
            if (d.intrinsicWidth < 2) return
            val bmp = Bitmap.createBitmap(d.intrinsicWidth, d.intrinsicHeight, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            d.setBounds(0, 0, c.width, c.height)
            d.draw(c)
            val out = File(Files.dir(this, "avatar"), "${chat.hashCode()}.png")
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
