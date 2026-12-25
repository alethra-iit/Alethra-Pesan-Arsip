package com.arsip.pesan

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class Updater(private val a: Activity) {
    private fun toast(s: String) = a.runOnUiThread { Toast.makeText(a, s, Toast.LENGTH_LONG).show() }

    fun check(manual: Boolean) = thread {
        runCatching {
            val c = URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest").openConnection()
            c.connectTimeout = 15000
            c.readTimeout = 15000
            val json = JSONObject(c.getInputStream().bufferedReader().use { it.readText() })
            val latest = json.getString("tag_name").removePrefix("v").toInt()
            if (latest <= BuildConfig.VERSION_CODE) {
                if (manual) toast("Sudah versi terbaru")
                return@thread
            }
            val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
            a.runOnUiThread {
                if (!a.isFinishing) AlertDialog.Builder(a).setTitle("Pembaruan tersedia (1.$latest)")
                    .setPositiveButton("Perbarui") { _, _ -> download(url) }
                    .setNegativeButton("Nanti", null).show()
            }
        }.onFailure { if (manual) toast("Gagal memeriksa pembaruan") }
    }

    private fun download(url: String) {
        if (!a.packageManager.canRequestPackageInstalls()) {
            toast("Izinkan pemasangan, lalu periksa pembaruan lagi")
            a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
            return
        }
        toast("Mengunduh pembaruan...")
        thread {
            runCatching {
                val apk = File(Files.dir(a, "update"), "update.apk")
                URL(url).openStream().use { i -> apk.outputStream().use { i.copyTo(it) } }
                val uri = FileProvider.getUriForFile(a, "com.arsip.pesan.files", apk)
                a.runOnUiThread {
                    a.startActivity(Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }.onFailure { toast("Gagal mengunduh pembaruan") }
        }
    }
}
