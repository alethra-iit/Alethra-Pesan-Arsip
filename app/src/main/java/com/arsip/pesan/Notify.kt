package com.arsip.pesan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notify {
    fun chat(c: Context, chat: String) = post(c, "chat", "Pesan dihapus", chat.hashCode(),
        "Pesan dihapus", "$chat menghapus pesan. Ketuk untuk melihat.") { putExtra("chat", chat) }

    fun file(c: Context, type: String, name: String) {
        val status = type == "status"
        val what = if (status) "Status" else "Media"
        post(c, type, "$what dihapus", name.hashCode(), "$what dihapus",
            "${name.substringAfter('_')} sudah tidak ada di WhatsApp. Salinannya tersimpan.") {
            putExtra("tab", if (status) 2 else 1)
        }
    }

    private fun post(c: Context, channel: String, label: String, id: Int, title: String, body: String,
                     extras: Intent.() -> Unit) {
        val manager = c.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(channel, label, NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        intent.extras()
        val open = PendingIntent.getActivity(c, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(channel, id, Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title).setContentText(body).setContentIntent(open).setAutoCancel(true).build())
    }
}
