package com.arsip.pesan

import android.app.Notification
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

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
            ?: x.getCharSequence(Notification.EXTRA_TITLE))?.toString() ?.replace(Regex(" \\(\\d+ (pesan|messages?)( baru| new)?\\).*$"), "") ?: return
        val db = Db(this)
        @Suppress("DEPRECATION")
        val list = x.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (list != null) list.filterIsInstance<Bundle>().forEach {
            val body = it.getCharSequence("text")?.toString() ?: return@forEach
            db.save(chat, it.getCharSequence("sender")?.toString() ?: chat, body, it.getLong("time"))
        } else x.getCharSequence(Notification.EXTRA_TEXT)?.let { db.save(chat, chat, it.toString(), n.`when`) }
        db.close()
    }
}
