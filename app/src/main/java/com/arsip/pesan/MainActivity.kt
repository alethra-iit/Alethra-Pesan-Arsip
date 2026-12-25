package com.arsip.pesan

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.DateUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var green = 0
    private var scale = 1f
    private val ui by lazy { getSharedPreferences("ui", 0) }
    private val red = Color.parseColor("#D93F3F")
    private var bg = 0
    private var ink = 0
    private var muted = 0
    private var tab = 0
    private var chat: String? = null
    private lateinit var title: TextView
    private lateinit var tabs: LinearLayout
    private lateinit var banner: TextView
    private lateinit var empty: TextView
    private lateinit var list: ListView
    private lateinit var search: EditText
    private var onlyDeleted = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size * scale; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun round(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        actionBar?.hide()
        scale = floatArrayOf(0.85f, 1f, 1.2f, 1.4f)[ui.getInt("huruf", 1)]
        green = Color.parseColor(arrayOf("#0B6E4F", "#1F5FA8", "#6B3FA0", "#37474F")[ui.getInt("warna", 0)])
        val dark = when (ui.getInt("mode", 0)) {
            1 -> false
            2 -> true
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        bg = Color.parseColor(if (dark) "#101816" else "#FFFFFF")
        ink = Color.parseColor(if (dark) "#E8F0ED" else "#14211D")
        muted = Color.parseColor(if (dark) "#8FA39C" else "#5E716A")
        window.statusBarColor = green
        window.navigationBarColor = green

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        val head = LinearLayout(this).apply { setBackgroundColor(green); gravity = Gravity.CENTER_VERTICAL }
        title = text("", 21f, Color.WHITE, true).apply { setPadding(dp(20), dp(16), 0, dp(16)) }
        title.setOnClickListener { if (chat != null) { chat = null; render() } }
        head.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(text("⚙", 24f, Color.WHITE).apply {
            contentDescription = "Setelan"; setPadding(dp(20), dp(12), dp(20), dp(12)); setOnClickListener { settings() }
        })
        root.addView(head)
        tabs = LinearLayout(this).apply { setBackgroundColor(green) }
        root.addView(tabs)
        banner = text("Izin belum lengkap. Ketuk untuk mengatur.", 14f, Color.parseColor("#3D2E00")).apply {
            setBackgroundColor(Color.parseColor("#FFE59A")); setPadding(dp(20), dp(12), dp(20), dp(12))
            setOnClickListener { settings() }
        }
        root.addView(banner)
        search = EditText(this).apply {
            hint = "Cari nama, pesan, atau file"; setSingleLine(); setTextColor(ink); setHintTextColor(muted)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { render() }
                override fun afterTextChanged(e: android.text.Editable?) {}
            })
        }
        val filter = CheckBox(this).apply {
            text = "Hanya yang dihapus"; setTextColor(ink)
            setOnCheckedChangeListener { _, on -> onlyDeleted = on; render() }
        }
        empty = text("Belum ada data.\nPesan dan file baru akan muncul di sini.", 15f, muted).apply {
            gravity = Gravity.CENTER; setPadding(dp(32), dp(64), dp(32), 0)
        }
        root.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), 0, dp(12), 0) })
        root.addView(filter, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        root.addView(empty)
        list = ListView(this).apply { divider = null }
        root.addView(list)
        setContentView(root)
        if (b == null) Updater(this).check(false)
    }

    override fun onResume() {
        super.onResume()
        render()
        thread { runCatching { Files.backup(this) }; runOnUiThread { render() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (chat != null) { chat = null; render() } else super.onBackPressed()
    }

    private fun hasNotif() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        ?.contains("$packageName/") == true

    private fun render() {
        title.text = chat?.let { "←  $it" } ?: "Pesan Arsip"
        banner.visibility = if (hasNotif() && Environment.isExternalStorageManager()) View.GONE else View.VISIBLE
        tabs.visibility = if (chat == null) View.VISIBLE else View.GONE
        tabs.removeAllViews()
        listOf("Chat", "Media", "Status").forEachIndexed { i, name ->
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setOnClickListener { tab = i; render() } }
            col.addView(text(name, 15f, if (i == tab) Color.WHITE else Color.parseColor("#CCFFFFFF"), true)
                .apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(12)) })
            col.addView(View(this).apply { setBackgroundColor(if (i == tab) Color.WHITE else green) }, -1, dp(3))
            tabs.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        }
        if (tab == 0) chats() else files(if (tab == 1) "media" else "status")
    }

    private fun show(count: Int, row: (Int) -> View) {
        empty.visibility = if (count == 0) View.VISIBLE else View.GONE
        val state = list.onSaveInstanceState()
        list.adapter = object : BaseAdapter() {
            override fun getCount() = count
            override fun getItem(i: Int) = i
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, v: View?, p: ViewGroup?) = row(i)
        }
        if (state != null) list.onRestoreInstanceState(state)
    }

    private fun item(lead: View, top: String, sub: String, deleted: Boolean) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10))
        addView(lead, dp(52), dp(52))
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        col.addView(text(top, 16f, ink, true).apply { maxLines = 1 })
        col.addView(text(sub, 14f, muted).apply { maxLines = 2 })
        if (deleted) col.addView(text("Dihapus", 12f, red, true))
        addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun circle(s: String) = text(s, 20f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER; background = round(green, 26)
    }

    private fun avatar(chat: String): View {
        val file = File(Files.dir(this, "avatar"), "${chat.hashCode()}.png")
        if (!file.exists()) return circle(chat.take(1).uppercase())
        return ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = round(green, 26); clipToOutline = true
            setImageURI(Uri.fromFile(file))
        }
    }

    private fun time(t: Long) = DateUtils.getRelativeTimeSpanString(t).toString()

    private fun confirm(what: String, action: () -> Unit): Boolean {
        AlertDialog.Builder(this).setTitle("Hapus $what?")
            .setMessage("Hanya dihapus dari Pesan Arsip, tidak dari WhatsApp. Tidak bisa dibatalkan.")
            .setPositiveButton("Hapus") { _, _ -> action(); render() }
            .setNegativeButton("Batal", null).show()
        return true
    }

    private fun chats() {
        val all = Db(this).use { it.all() }
        val open = chat
        if (open == null) {
            val q = search.text.toString().trim()
            val groups = all.groupBy { it.chat }.values.filter { g ->
                (!onlyDeleted || g.any { it.deleted }) &&
                    (g[0].chat.contains(q, true) || g.any { it.body.contains(q, true) })
            }
            show(groups.size) { i ->
                val g = groups[i]
                val m = g[0]
                item(avatar(m.chat), m.chat, "${m.body}\n${time(m.time)}", g.any { it.deleted })
                    .apply {
                        setOnClickListener { chat = m.chat; render(); list.setSelection(list.count - 1) }
                        setOnLongClickListener { confirm("semua pesan ${m.chat}") { Db(context).use { it.hide(m.chat) } } }
                    }
            }
        } else {
            val q = search.text.toString().trim()
            val msgs = all.filter {
                it.chat == open && (!onlyDeleted || it.deleted) && (it.body.contains(q, true) || it.sender.contains(q, true))
            }.reversed()
            val media = Files.dir(this, "media").listFiles().orEmpty()
            show(msgs.size) { i ->
                val m = msgs[i]
                val bubble = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8))
                    background = round((if (m.deleted) red else green) and 0x00FFFFFF or 0x22000000, 14)
                }
                bubble.addView(text(m.sender, 13f, if (m.deleted) red else muted, true))
                bubble.addView(text(m.body, 16f, ink))
                match(m, all, media)?.let { f ->
                    val v = thumb(f)
                    v.setOnClickListener { open(f) }
                    v.setOnLongClickListener { actions(f) }
                    bubble.addView(v, dp(160), dp(160))
                    bubble.addView(text("Ketuk untuk membuka (dicocokkan dari waktu)", 11f, muted))
                }
                bubble.addView(text((if (m.deleted) "Dihapus, " else "") + time(m.time), 11f, muted))
                bubble.setOnLongClickListener { confirm("pesan ini") { Db(this).use { it.hide(m) } } }
                LinearLayout(this).apply { setPadding(dp(12), dp(4), dp(48), dp(4)); addView(bubble) }
            }
        }
    }

    private fun actions(f: File): Boolean {
        AlertDialog.Builder(this).setItems(arrayOf("Simpan ke Unduhan", "Bagikan", "Hapus")) { _, i ->
            when (i) {
                0 -> save(f)
                1 -> share(f)
                else -> confirm("file ini") { Files.remove(this, f) }
            }
        }.show()
        return true
    }

    private fun share(f: File) {
        val uri = FileProvider.getUriForFile(this, "com.arsip.pesan.files", f)
        val send = Intent(Intent.ACTION_SEND).setType(mime(f)).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri("", uri)
        startActivity(Intent.createChooser(send, "Bagikan"))
    }

    private fun save(f: File) = thread {
        val type = mime(f)
        val folder = "Download"
        val ok = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, f.name.substringAfter('_'))
                if (type != "*/*") put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/PesanArsip")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
        }.isSuccess
        runOnUiThread {
            Toast.makeText(this, if (ok) "Tersimpan di $folder/PesanArsip" else "Gagal menyimpan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun kind(body: String) = when {
        body.startsWith("📷") -> "image"
        body.startsWith("🎥") -> "video"
        body.startsWith("🎤") || body.startsWith("🎵") -> "audio"
        body.startsWith("📄") -> "application"
        else -> null
    }

    // Tidak ditampilkan jika chat lain menerima jenis media yang sama pada waktu berdekatan.
    private fun match(m: Msg, all: List<Msg>, media: Array<out File>): File? {
        val k = kind(m.body) ?: return null
        val window = 60_000L
        if (all.any { it.chat != m.chat && kind(it.body) == k && Math.abs(it.time - m.time) < window }) return null
        return media.filter { mime(it).startsWith(k) && Math.abs(it.lastModified() - m.time) < window }
            .minByOrNull { Math.abs(it.lastModified() - m.time) }
    }

    private fun files(type: String) {
        val access = Environment.isExternalStorageManager()
        val q = search.text.toString().trim()
        val files = Files.dir(this, type).listFiles().orEmpty()
            .filter { it.name.substringAfter('_').contains(q, true) && (!onlyDeleted || access && Files.isGone(this, it)) }
            .sortedByDescending { it.lastModified() }
        show(files.size) { i ->
            val f = files[i]
            item(thumb(f), f.name.substringAfter('_'), time(f.lastModified()), access && Files.isGone(this, f))
                .apply {
                    setOnClickListener { open(f) }
                    setOnLongClickListener { actions(f) }
                }
        }
    }

    private fun thumb(f: File): View {
        val mime = mime(f)
        if (!mime.startsWith("image") && !mime.startsWith("video")) return circle(if (mime.startsWith("audio")) "♪" else "▤")
        val v = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = round(muted, 8); clipToOutline = true }
        thread {
            runCatching {
                val size = Size(dp(96), dp(96))
                val bmp = if (mime.startsWith("image")) ThumbnailUtils.createImageThumbnail(f, size, null)
                    else ThumbnailUtils.createVideoThumbnail(f, size, null)
                runOnUiThread { v.setImageBitmap(bmp) }
            }
        }
        return v
    }

    private fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    private fun settings() {
        fun mark(on: Boolean) = if (on) "aktif" else "belum aktif"
        val items = arrayOf("Izin notifikasi (${mark(hasNotif())})",
            "Izin file (${mark(Environment.isExternalStorageManager())})", "Tampilan", "Tentang")
        AlertDialog.Builder(this).setTitle("Setelan").setItems(items) { _, i ->
            when (i) {
                0 -> startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                1 -> startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                2 -> appearance()
                else -> AlertDialog.Builder(this).setTitle("Tentang")
                    .setMessage("Pesan Arsip versi ${BuildConfig.VERSION_NAME}")
                    .setPositiveButton("Periksa pembaruan") { _, _ -> Updater(this).check(true) }
                    .setNegativeButton("Tutup", null).show()
            }
        }.show()
    }

    private fun appearance() {
        val names = arrayOf("Ukuran huruf", "Warna tema", "Mode terang/gelap")
        val keys = arrayOf("huruf", "warna", "mode")
        val choices = arrayOf(arrayOf("Kecil", "Sedang", "Besar", "Sangat besar"),
            arrayOf("Hijau", "Biru", "Ungu", "Abu-abu"), arrayOf("Ikuti HP", "Terang", "Gelap"))
        AlertDialog.Builder(this).setTitle("Tampilan").setItems(names) { _, i ->
            AlertDialog.Builder(this).setTitle(names[i])
                .setSingleChoiceItems(choices[i], ui.getInt(keys[i], if (i == 0) 1 else 0)) { d, v ->
                    ui.edit().putInt(keys[i], v).apply()
                    d.dismiss()
                    recreate()
                }.show()
        }.show()
    }

    private fun open(f: File) {
        val uri = FileProvider.getUriForFile(this, "com.arsip.pesan.files", f)
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { Toast.makeText(this, "Tidak ada aplikasi untuk membuka file ini", Toast.LENGTH_SHORT).show() }
    }
}
