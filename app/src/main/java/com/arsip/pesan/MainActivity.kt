package com.arsip.pesan

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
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
import java.util.Locale
import java.util.Date
import java.util.Calendar
import java.text.SimpleDateFormat
import android.view.inputmethod.InputMethodManager
import android.view.Window
import android.content.res.ColorStateList
import android.app.Dialog
import android.app.NotificationManager
import android.app.DatePickerDialog
import androidx.core.content.FileProvider
import java.io.File
import kotlin.concurrent.thread

private class Theme(val name: String, val page: Int?, val incoming: Int, val accent: Int)

private fun hex(s: String) = Color.parseColor(s)

private val themes = listOf(
    Theme("Default", null, hex("#FFFFFF"), hex("#00873C")),
    Theme("Teal", hex("#E2F4F1"), hex("#BCE3DF"), hex("#00595A")),
    Theme("Biru", hex("#E3F0FC"), hex("#BBD7F5"), hex("#1565C0")),
    Theme("Ungu", hex("#EDE6F9"), hex("#D3C2F2"), hex("#5E35B1")),
    Theme("Mawar", hex("#FCE6ED"), hex("#F7BDD0"), hex("#AD1457")),
    Theme("Zamrud", hex("#E2F5E9"), hex("#BAE3C9"), hex("#1E6E3C")),
    Theme("Amber", hex("#FCF2DD"), hex("#F3DCA2"), hex("#A85D00")),
    Theme("Indigo", hex("#E6E9FB"), hex("#C1C9F4"), hex("#283593")))

class MainActivity : Activity() {
    private var scale = 1f
    private var style = 0 // 0 Bulat, 1 Kotak, 2 Garis, 3 Datar
    private var dark = false
    private val ui by lazy { getSharedPreferences("ui", 0) }
    private val red = Color.parseColor("#D93F3F")
    private var bg = 0
    private var card = 0
    private var ink = 0
    private var muted = 0
    private var tab = 0
    private var chat: String? = null
    private var searching = false
    private var inSettings = false
    private var inGuide = false
    private var onlyDeleted = false
    private var matches = listOf<Int>()
    private var current = -1
    private var rows = listOf<Msg>()
    private var kindFilter = 0 // 0 Semua, 1 Foto, 2 Video, 3 Dokumen, 4 Audio
    private val picked = linkedSetOf<String>() // Nama file yang sedang dipilih.
    private var shown = listOf<File>()
    private val kinds = listOf("Semua", "Foto", "Video", "Dokumen", "Audio")
    private val ages = intArrayOf(0, 30, 90, 180)
    private lateinit var chips: HorizontalScrollView
    private lateinit var bulk: LinearLayout
    private lateinit var root: LinearLayout
    private lateinit var head: LinearLayout
    private lateinit var searchBar: LinearLayout
    private lateinit var searchTools: LinearLayout
    private lateinit var tabs: LinearLayout
    private lateinit var banner: TextView
    private lateinit var empty: TextView
    private lateinit var list: ListView
    private lateinit var search: EditText
    private lateinit var switch: Switch
    private lateinit var filter: LinearLayout
    private lateinit var filterTitle: TextView
    private lateinit var filterSub: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size * scale; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun radius(r: Int) = dp(when (style) { 1 -> minOf(r, 4); 2 -> minOf(r, 10); 3 -> 0; else -> r }).toFloat()

    private fun round(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius(r)
        if (style == 2 && color == card) setStroke(dp(1), muted)
    }

    // Foto profil selalu bulat, apa pun gayanya.
    private fun oval(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    private fun rowGap() = if (style == 3) 1 else dp(3)

    // Gaya Datar memenuhi lebar layar tanpa jarak samping.
    private fun gap(v: Int) = if (style == 3) 0 else dp(v)

    // Obrolan tanpa tema sendiri mengikuti tema aplikasi.
    private fun theme(name: String? = if (inSettings || inGuide) null else chat): Theme {
        val global = ui.getInt("tema", 0)
        return themes[if (name == null) global else ui.getInt("tema:$name", global)]
    }

    private fun icon(res: Int, label: String, size: Int = 46, action: () -> Unit) = ImageView(this).apply {
        setImageResource(res); setColorFilter(ink); contentDescription = label
        scaleType = ImageView.ScaleType.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        setOnClickListener { action() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        actionBar?.hide()
        scale = floatArrayOf(0.85f, 1f, 1.2f, 1.4f)[ui.getInt("huruf", 1)]
        style = ui.getInt("gaya", 0)
        dark = when (ui.getInt("mode", 0)) {
            1 -> false
            2 -> true
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        bg = Color.parseColor(if (dark) "#101414" else "#F0F0F0")
        card = Color.parseColor(if (dark) "#1E2424" else "#FFFFFF")
        ink = Color.parseColor(if (dark) "#ECF1F0" else "#111111")
        muted = Color.parseColor(if (dark) "#98A4A2" else "#8A8A8A")
        chat = b?.getString("chat")
        tab = b?.getInt("tab") ?: 0
        inSettings = b?.getBoolean("setelan") ?: false

        kindFilter = b?.getInt("jenis") ?: 0
        b?.getStringArrayList("pilih")?.let { picked.addAll(it) }

        inGuide = b?.getBoolean("panduan") ?: false

        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(10), dp(8), dp(10)) }
        root.addView(head, -1, -2)

        search = EditText(this).apply {
            hint = "Mencari"; setSingleLine(); setTextColor(ink); setHintTextColor(muted); background = null
            textSize = 17f * scale
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { current = -1; render() }
                override fun afterTextChanged(e: android.text.Editable?) {}
            })
        }
        searchTools = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(icon(R.drawable.ic_calendar, "Cari berdasarkan tanggal", 42) { pickDate() })
            listOf(Triple(R.drawable.ic_up, "Hasil sebelumnya", -1), Triple(R.drawable.ic_down, "Hasil berikutnya", 1))
                .forEach { (res, label, step) ->
                    val b = icon(res, label, 38) { move(step) }
                    b.background = round(bg, 19)
                    addView(b, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(6) })
                }
        }
        searchBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = round(card, 28); setPadding(dp(16), dp(4), dp(8), dp(4))
            addView(search, LinearLayout.LayoutParams(0, -2, 1f))
            addView(searchTools)
        }

        tabs = LinearLayout(this).apply { setPadding(dp(8), dp(10), dp(8), dp(4)) }
        root.addView(tabs, -1, -2)
        banner = text("Izin belum lengkap. Ketuk untuk mengatur.", 14f, Color.parseColor("#3D2E00")).apply {
            background = round(Color.parseColor("#FFE59A"), 18); setPadding(dp(20), dp(12), dp(20), dp(12))
            setOnClickListener { settings() }
        }
        root.addView(banner, margins())

        filter = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = round(card, 22); setPadding(dp(22), dp(16), dp(16), dp(16))
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            filterTitle = text("", 17f, ink, true)
            col.addView(filterTitle)
            filterSub = text("", 12f, muted)
            col.addView(filterSub)
            addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            switch = Switch(context).apply {
                contentDescription = "Hanya tampilkan yang dihapus"
                setOnCheckedChangeListener { _, on -> onlyDeleted = on; current = -1; render() }
            }
            addView(switch)
            setOnClickListener { switch.toggle() }
        }
        root.addView(filter, margins())

        chips = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true }
        root.addView(chips, -1, -2)

        empty = text("Belum ada data.\nPesan dan file baru akan muncul di sini.", 15f, muted).apply {
            gravity = Gravity.CENTER; setPadding(dp(32), dp(64), dp(32), 0)
        }
        root.addView(empty, -1, -2)
        list = ListView(this).apply { divider = null; selector = android.graphics.drawable.ColorDrawable(0) }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        bulk = LinearLayout(this).apply { setPadding(dp(8), dp(6), dp(8), dp(8)); visibility = View.GONE }
        root.addView(bulk, -1, -2)
        setContentView(root)
        if (b == null) {
            Updater(this).check(false)
            openFrom(intent)
            // Android 13 ke atas meminta izin untuk menampilkan pemberitahuan.
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    private fun openFrom(i: Intent) {
        i.getStringExtra("chat")?.let { picked.clear(); inSettings = false; inGuide = false; openChat(it) }
        val target = i.getIntExtra("tab", -1)
        if (target >= 0) {
            closeSearch()
            switch.isChecked = false
            inSettings = false
            inGuide = false
            chat = null
            tab = target
            kindFilter = 0
            picked.clear()
            render()
        }
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        openFrom(i)
    }

    private fun margins() = LinearLayout.LayoutParams(-1, -2).apply { setMargins(gap(8), dp(4), gap(8), dp(4)) }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("chat", chat)
        out.putInt("tab", tab)
        out.putBoolean("setelan", inSettings)
        out.putBoolean("panduan", inGuide)
        out.putInt("jenis", kindFilter)
        out.putStringArrayList("pilih", ArrayList(picked))
    }

    // Perubahan beruntun digabung agar layar tidak digambar berkali-kali.
    private val refresh = Runnable {
        if (inSettings || inGuide) return@Runnable
        val atBottom = chat != null && list.lastVisiblePosition >= list.count - 1
        render()
        // Tetap di pesan terbaru hanya jika pengguna memang sedang di bawah.
        if (atBottom && !searching) list.setSelection(list.count - 1)
    }

    override fun onPause() {
        super.onPause()
        Events.listener = null
        window.decorView.removeCallbacks(refresh)
    }

    override fun onResume() {
        super.onResume()
        Events.listener = {
            window.decorView.removeCallbacks(refresh)
            window.decorView.postDelayed(refresh, 400)
        }
        render()
        thread { runCatching { Files.backup(this) }; runOnUiThread { render() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            picked.isNotEmpty() -> { picked.clear(); render() }
            inGuide -> closeGuide()
            inSettings -> closeSettings()
            searching -> closeSearch()
            chat != null -> closeChat()
            else -> super.onBackPressed()
        }
    }

    private fun openChat(name: String) {
        closeSearch()
        switch.isChecked = false
        chat = name
        render()
        list.post { list.setSelection(list.count - 1) }
    }

    private fun closeChat() { switch.isChecked = false; chat = null; render() }

    private fun openSearch() {
        searching = true
        render()
        search.requestFocus()
        getSystemService(InputMethodManager::class.java).showSoftInput(search, 0)
    }

    private fun closeSearch() {
        if (!searching) return
        searching = false
        current = -1
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
        search.setText("")
        render()
    }

    private fun move(step: Int) {
        if (matches.isEmpty()) {
            Toast.makeText(this, "Tidak ditemukan", Toast.LENGTH_SHORT).show()
            return
        }
        current = (current + step + matches.size) % matches.size
        (list.adapter as BaseAdapter).notifyDataSetChanged()
        list.setSelection(matches[current])
    }

    private fun pickDate() {
        val now = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            val day = Calendar.getInstance().apply { clear(); set(y, m, d) }.timeInMillis
            val target = rows.indexOfFirst { sameDay(it.time, day) }
            if (target >= 0) list.setSelection(target)
            else Toast.makeText(this, "Tidak ada pesan pada tanggal ini", Toast.LENGTH_SHORT).show()
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.maxDate = now.timeInMillis
        }.show()
    }

    private fun hasNotif() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        ?.contains("$packageName/") == true

    private fun header() {
        buildHeader()
        head.setBackgroundColor(theme().accent)
        for (i in 0 until head.childCount) when (val v = head.getChildAt(i)) {
            // Hanya ikon yang diwarnai, foto profil dibiarkan asli.
            is ImageView -> if (v.scaleType == ImageView.ScaleType.CENTER) v.setColorFilter(Color.WHITE)
            is TextView -> v.setTextColor(Color.WHITE)
        }
    }

    private fun buildHeader() {
        head.removeAllViews()
        if (inGuide) {
            head.addView(icon(R.drawable.ic_back, "Kembali") { closeGuide() })
            head.addView(text("Panduan", 22f, ink, true).apply { setPadding(dp(10), 0, 0, 0) })
            return
        }
        if (picked.isNotEmpty()) {
            head.addView(icon(R.drawable.ic_back, "Batal memilih") { picked.clear(); render() })
            head.addView(text("${picked.size} dipilih", 20f, ink, true).apply { setPadding(dp(10), 0, 0, 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(text("Pilih semua", 15f, ink, true).apply {
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { picked.addAll(shown.map { it.name }); render() }
            })
            return
        }
        if (inSettings) {
            head.addView(icon(R.drawable.ic_back, "Kembali") { closeSettings() })
            head.addView(text("Setelan", 22f, ink, true).apply { setPadding(dp(10), 0, 0, 0) })
            return
        }
        val name = chat
        if (searching) {
            head.addView(icon(R.drawable.ic_back, "Kembali") { closeSearch() })
            (searchBar.parent as? ViewGroup)?.removeView(searchBar)
            head.addView(searchBar, LinearLayout.LayoutParams(0, -2, 1f))
            searchTools.visibility = if (name != null) View.VISIBLE else View.GONE
            return
        }
        if (name != null) {
            head.addView(icon(R.drawable.ic_back, "Kembali") { closeChat() })
            head.addView(avatar(name), dp(40), dp(40))
        }
        head.addView(text(name ?: "Alethra: WA Saver", if (name == null) 19f else 22f, ink, true).apply {
            setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (name != null) head.addView(icon(R.drawable.ic_palette, "Tema obrolan") { themeSheet() })
        head.addView(icon(R.drawable.ic_search, "Cari") { openSearch() })
        lateinit var more: View
        more = icon(R.drawable.ic_more, "Menu lainnya") { menu(more) }
        head.addView(more)
    }

    private fun render() {
        val t = theme()
        val page = if (dark) bg else t.page ?: bg
        root.setBackgroundColor(page)
        window.statusBarColor = t.accent
        window.navigationBarColor = page
        window.decorView.systemUiVisibility = if (dark) 0
            else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        switch.thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(t.accent, muted))
        switch.trackTintList = switch.thumbTintList

        val fileTab = !inSettings && !inGuide && chat == null && tab != 0
        if (!fileTab) picked.clear()
        // File yang sudah terhapus atau tersaring tidak boleh ikut terpilih.
        shown = if (fileTab) visibleFiles(if (tab == 1) "media" else "status") else emptyList()
        picked.retainAll(shown.map { it.name }.toSet())

        // Kolom pencarian tidak dipasang ulang saat mengetik agar keyboard tetap terbuka.
        if (picked.isNotEmpty() || !searching || searchBar.parent !== head) header()

        banner.visibility = if (hasNotif() && Environment.isExternalStorageManager()) View.GONE else View.VISIBLE
        tabs.visibility = if (chat == null) View.VISIBLE else View.GONE
        tabs.removeAllViews()
        listOf("Chat", "Media", "Status").forEachIndexed { i, name ->
            val pill = text(name, 15f, if (i == tab) Color.WHITE else ink, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10))
                background = round(if (i == tab) t.accent else card, 24)
                setOnClickListener { switch.isChecked = false; tab = i; render() }
            }
            tabs.addView(pill, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        // Filter ada di dalam obrolan, tab Media, dan tab Status.
        filter.visibility = if (chat != null || tab != 0) View.VISIBLE else View.GONE
        val what = if (chat != null) "Pesan" else if (tab == 1) "Media" else "Status"
        filterTitle.text = "$what yang Dihapus"
        filterSub.text = "Hanya tampilkan ${what.lowercase()} yang dihapus."
        chips.visibility = if (chat == null && tab == 1) View.VISIBLE else View.GONE
        buildChips(t)
        buildBulk(t)
        if (picked.isNotEmpty()) { tabs.visibility = View.GONE; filter.visibility = View.GONE; chips.visibility = View.GONE }
        empty.text = if (fileTab && (kindFilter != 0 && tab == 1 || onlyDeleted || search.text.isNotBlank()))
            "Tidak ada file yang cocok." else "Belum ada data.\nPesan dan file baru akan muncul di sini."
        list.isStackFromBottom = chat != null && !inSettings && !inGuide
        if (inSettings || inGuide) {
            banner.visibility = View.GONE
            tabs.visibility = View.GONE
            filter.visibility = View.GONE
            chips.visibility = View.GONE
            if (inGuide) guidePage() else settingsPage()
        } else if (chat != null || tab == 0) chats() else files()
    }

    private fun buildChips(t: Theme) {
        val line = LinearLayout(this).apply { setPadding(dp(8), dp(3), dp(8), dp(3)) }
        kinds.forEachIndexed { i, label ->
            val on = i == kindFilter
            line.addView(text(label, 13f, if (on) Color.WHITE else ink, on).apply {
                gravity = Gravity.CENTER; setPadding(dp(12), dp(8), dp(12), dp(8))
                background = round(if (on) t.accent else card, 18)
                isSelected = on
                setOnClickListener { kindFilter = i; render(); list.setSelection(0) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply {
                width = -2; setMargins(dp(3), 0, dp(3), 0)
            })
        }
        val x = chips.scrollX
        chips.removeAllViews()
        chips.addView(line)
        chips.post { chips.scrollTo(x, 0) }
    }

    private fun buildBulk(t: Theme) {
        bulk.removeAllViews()
        bulk.visibility = if (picked.isEmpty()) View.GONE else View.VISIBLE
        fun add(label: String, color: Int, action: (List<File>) -> Unit) =
            bulk.addView(text(label, 15f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(13), 0, dp(13)); background = round(color, 24)
                setOnClickListener { action(shown.filter { it.name in picked }) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        add("Simpan", t.accent) { files -> save(files); picked.clear(); render() }
        add("Bagikan", t.accent) { share(it) }
        add("Hapus", red) { files ->
            confirm("${files.size} file") { files.forEach { Files.remove(this, it) }; picked.clear() }
        }
    }

    private fun toggle(f: File) {
        if (!picked.remove(f.name)) picked.add(f.name)
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        render()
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

    private fun item(lead: View, top: String, sub: String, deleted: Boolean, selected: Boolean = false,
                     more: (() -> Unit)? = null): View {
        val inner = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12)); background = round(card, 22)
        }
        if (selected) {
            inner.background = round(card, 22).apply { setStroke(dp(3), theme().accent) }
            inner.isSelected = true
        }
        inner.addView(lead, dp(52), dp(52))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        col.addView(text(top, 16f, ink, true).apply { maxLines = 1 })
        col.addView(text(sub, 14f, muted).apply { maxLines = 2 })
        if (deleted) col.addView(text("⊘ Dihapus", 12f, red, true))
        inner.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        // Tidak bisa difokus agar ketukan pada baris tetap membuka file.
        if (more != null) inner.addView(icon(R.drawable.ic_more, "Opsi file", 40, more).apply { isFocusable = false })
        return FrameLayout(this).apply { setPadding(gap(8), rowGap(), gap(8), rowGap()); addView(inner) }
    }

    private fun circle(s: String) = text(s, 18f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER; background = oval(theme().accent)
    }

    private fun avatar(chat: String): View {
        val file = File(Files.dir(this, "avatar"), "${chat.hashCode()}.png")
        if (!file.exists()) return circle(chat.take(1).uppercase())
        return ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = oval(muted); clipToOutline = true
            setImageURI(Uri.fromFile(file))
        }
    }

    private fun time(t: Long) = DateUtils.getRelativeTimeSpanString(t).toString()

    private val indonesia = Locale("id", "ID")

    private fun clock(t: Long) = SimpleDateFormat("HH.mm", indonesia).format(Date(t))

    private fun sameDay(a: Long, b: Long): Boolean {
        val f = SimpleDateFormat("yyyyMMdd", Locale.US)
        return f.format(Date(a)) == f.format(Date(b))
    }

    private fun day(t: Long) = when {
        DateUtils.isToday(t) -> "Hari ini"
        DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS) -> "Kemarin"
        else -> SimpleDateFormat("d MMMM yyyy", indonesia).format(Date(t))
    }

    private fun confirm(what: String, action: () -> Unit): Boolean {
        AlertDialog.Builder(this).setTitle("Hapus $what?")
            .setMessage("Hanya dihapus dari Alethra: WA Saver, tidak dari WhatsApp. Tidak bisa dibatalkan.")
            .setPositiveButton("Hapus") { _, _ -> action(); render() }
            .setNegativeButton("Batal", null).show()
        return true
    }

    private fun chats() {
        val all = Db(this).use { it.all() }
        val open = chat
        val q = search.text.toString().trim()
        if (open == null) {
            val groups = all.groupBy { it.chat }.values.filter { g ->
                (!onlyDeleted || g.any { it.deleted }) &&
                    (g[0].chat.contains(q, true) || g.any { it.body.contains(q, true) })
            }
            show(groups.size) { i ->
                val g = groups[i]
                val m = g[0]
                item(avatar(m.chat), m.chat, "${m.body}\n${time(m.time)}", g.any { it.deleted })
                    .apply {
                        setOnClickListener { openChat(m.chat) }
                        setOnLongClickListener { confirm("semua pesan ${m.chat}") { Db(context).use { it.hide(m.chat) } } }
                    }
            }
            return
        }
        rows = all.filter { it.chat == open && (!onlyDeleted || it.deleted) }.reversed()
        matches = if (q.isEmpty()) emptyList() else rows.indices.filter {
            rows[it].body.contains(q, true) || rows[it].sender.contains(q, true)
        }
        val fresh = current !in matches.indices
        if (fresh) current = matches.lastIndex
        val media = Files.dir(this, "media").listFiles().orEmpty()
        show(rows.size) { i -> bubble(i, all, media) }
        if (fresh && current >= 0) list.setSelection(matches[current])
    }

    private fun bubble(i: Int, all: List<Msg>, media: Array<out File>): View {
        val m = rows[i]
        val t = theme()
        val mine = m.sender == "Anda"
        val fill = if (mine) t.accent else if (dark) card else t.incoming
        val fore = if (mine) Color.WHITE else ink
        val faint = if (mine) Color.parseColor("#CCFFFFFF") else muted
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(7), dp(12), dp(5))
            // Sudut lancip di sisi pengirim, seperti gelembung chat.
            val r = radius(14)
            val tip = minOf(r, dp(2).toFloat())
            val left = if (mine) r else tip
            val right = if (mine) tip else r
            background = GradientDrawable().apply {
                setColor(fill)
                cornerRadii = floatArrayOf(left, left, right, right, r, r, r, r)
                if (style == 2 && !mine) setStroke(dp(1), muted)
            }
            if (current >= 0 && matches.getOrNull(current) == i) (background as GradientDrawable).setStroke(dp(3), hex("#F2A900"))
        }
        if (!mine && m.sender != m.chat) box.addView(text(m.sender, 13f, t.accent.takeUnless { dark } ?: muted, true), -2, -2)
        box.addView(text(if (m.deleted) "${m.body}  ⊘" else m.body, 17f, fore).apply {
            maxWidth = resources.displayMetrics.widthPixels - dp(108)
        }, -2, -2) // Lebar mengikuti isi pesan, bukan lebar jam.
        match(m, all, media)?.let { f ->
            val v = thumb(f)
            v.setOnClickListener { open(f) }
            v.setOnLongClickListener { actions(f) }
            box.addView(v, dp(200), dp(160))
            box.addView(text("Ketuk untuk membuka (dicocokkan dari waktu)", 11f, faint), -2, -2)
        }
        box.addView(text((if (m.deleted) "Dihapus · " else "") + clock(m.time), 11f,
            if (m.deleted && !mine) red else faint), LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.END
        })
        box.setOnLongClickListener { confirm("pesan ini") { Db(this).use { it.hide(m) } } }

        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(5), dp(16), dp(5)) }
        if (i == 0 || !sameDay(rows[i - 1].time, m.time)) row.addView(text(day(m.time), 13f, ink).apply {
            background = round(if (dark) card else hex("#F8F8F8"), 12); setPadding(dp(14), dp(7), dp(14), dp(7))
        }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; setMargins(0, dp(6), 0, dp(14)) })
        row.addView(box, LinearLayout.LayoutParams(-2, -2).apply { gravity = if (mine) Gravity.END else Gravity.START })
        return row
    }

    private fun menu(anchor: View) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)); background = round(card, 22)
        }
        val popup = PopupWindow(box, dp(230), -2, true).apply { elevation = dp(8).toFloat() }
        fun add(label: String, action: () -> Unit) = box.addView(text(label, 16f, ink).apply {
            setPadding(dp(20), dp(13), dp(20), dp(13)); setOnClickListener { popup.dismiss(); action() }
        }, -1, -2)
        add("Panduan") { openGuide() }
        val name = chat
        if (name != null) add("Bersihkan riwayat chat") {
            confirm("semua pesan $name") { Db(this).use { it.hide(name) }; closeChat() }
        } else add("Setelan") { settings() }
        popup.showAsDropDown(anchor, 0, 0, Gravity.END)
    }

    private fun openGuide() {
        closeSearch()
        switch.isChecked = false
        inGuide = true
        render()
        list.post { list.setSelection(0) }
    }

    private fun closeGuide() {
        inGuide = false
        render()
        if (chat != null) list.post { list.setSelection(list.count - 1) }
    }

    // Gambar tampilan digambar dari komponen aplikasi sendiri, jadi ikut tema dan mode gelap.
    private fun guidePage() {
        val accent = theme().accent

        fun row(vararg views: View) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            views.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
        }
        fun pill(label: String, on: Boolean = false, color: Int = accent) =
            text(label, 12f, if (on) Color.WHITE else ink, true).apply {
                gravity = Gravity.CENTER; maxLines = 1; setPadding(dp(2), dp(8), dp(2), dp(8))
                background = round(if (on) color else card, 18)
            }
        fun top(title: String) = text(title, 15f, Color.WHITE, true).apply {
            setPadding(dp(14), dp(11), dp(14), dp(11)); background = round(accent, 14)
        }
        fun file(logo: String, name: String, sub: String, deleted: Boolean = false, selected: Boolean = false) =
            item(circle(if (selected) "✓" else logo), name, sub, deleted, selected)

        fun topic(title: String, picture: List<View>, steps: String): View {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; background = round(card, 22)
                setPadding(dp(16), dp(16), dp(16), dp(16))
            }
            box.addView(text(title, 17f, ink, true))
            // Bingkai seperti layar HP.
            val screen = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(8), dp(6), dp(8))
                background = round(bg, 18).apply { setStroke(dp(2), muted) }
                contentDescription = "Gambar tampilan: $title"
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            picture.forEach { screen.addView(it, -1, -2) }
            box.addView(screen, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(10), 0, dp(12)) })
            box.addView(text(steps, 14f, ink).apply { setLineSpacing(0f, 1.2f) })
            return FrameLayout(this).apply { setPadding(gap(8), dp(5), gap(8), dp(5)); addView(box) }
        }

        val views = listOf(
            topic("1. Beri izin", listOf(top("Setelan"),
                row(pill("Izin notifikasi: Aktif")), row(pill("Izin file: Aktif")), row(pill("Pemberitahuan: Aktif"))),
                "Buka menu ⋮ lalu Setelan. Ketuk tiap izin sampai tertulis Aktif. Pesan baru dicatat dari notifikasi WhatsApp."),
            topic("2. Lihat pesan yang dihapus", listOf(top("Budi (contoh)"),
                row(pill("Pesan yang Dihapus  ●", true)),
                file("B", "Budi", "Besok jadi ya?  ⊘", deleted = true)),
                "Buka obrolan, lalu aktifkan filter Dihapus. Filter yang sama ada di tab Media dan Status. Tekan lama pesan untuk menghapusnya dari arsip."),
            topic("3. Cari pesan", listOf(top("←  Mencari…     📅  ▲  ▼"),
                file("A", "Ani (contoh)", "Alamatnya sudah saya kirim")),
                "Ketuk ikon cari. Di dalam obrolan, gunakan panah untuk berpindah hasil dan kalender untuk melompat ke tanggal."),
            topic("4. Filter jenis file", listOf(
                row(pill("Chat"), pill("Media", true), pill("Status")),
                row(pill("Semua"), pill("Foto", true), pill("Video"), pill("Audio")),
                file("▣", "foto-contoh.jpg", "1 jam yang lalu")),
                "Di tab Media, pilih Semua, Foto, Video, Dokumen, atau Audio. Ketuk file untuk membukanya, atau ⋮ untuk menyimpan, membagikan, dan menghapus."),
            topic("5. Pilih banyak file", listOf(top("←  2 dipilih        Pilih semua"),
                file("▣", "foto-contoh.jpg", "1 jam yang lalu", selected = true),
                file("▶", "video-contoh.mp4", "Kemarin", selected = true),
                row(pill("Simpan", true), pill("Bagikan", true), pill("Hapus", true, red))),
                "Di tab Media atau Status, tekan lama satu file, lalu ketuk file lainnya. Pilih Simpan, Bagikan (maksimal 100 file), atau Hapus."),
            topic("6. Kelola penyimpanan", listOf(top("Setelan"),
                row(pill("Total arsip: 250 MB")),
                row(pill("Mati", true), pill("30 hari"), pill("90 hari"), pill("180 hari"))),
                "Di Setelan, lihat ukuran arsip dan atur hapus otomatis. Media yang sudah dihapus dari WhatsApp tetap disimpan. Status dibersihkan menurut umur."))
        show(views.size) { views[it] }
    }

    private fun sheet(title: String, sub: String?, fill: (LinearLayout, Dialog) -> Unit) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(24))
            val r = radius(28)
            background = GradientDrawable().apply { setColor(bg); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        }
        box.addView(View(this).apply { background = round(muted, 2) },
            LinearLayout.LayoutParams(dp(40), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(18) })
        box.addView(text(title, 19f, ink, true))
        if (sub != null) box.addView(text(sub, 13f, muted))
        box.addView(View(this), -1, dp(16))
        fill(box, dialog)
        dialog.setContentView(ScrollView(this).apply { addView(box) })
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
            setLayout(-1, -2)
            setGravity(Gravity.BOTTOM)
        }
    }

    private fun options(box: LinearLayout, dialog: Dialog, labels: List<String>, selected: Int = -1, pick: (Int) -> Unit) {
        labels.forEachIndexed { i, label ->
            box.addView(text(if (i == selected) "$label  ✓" else label, 16f, ink, i == selected).apply {
                background = round(card, 18); setPadding(dp(20), dp(15), dp(20), dp(15))
                setOnClickListener { dialog.dismiss(); pick(i) }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun themeSheet() {
        val name = if (inSettings) null else chat
        val selected = themes.indexOf(theme())
        sheet(if (name != null) "Tema Obrolan" else "Tema Aplikasi",
            if (name != null) "Pilih tema untuk obrolan ini" else "Untuk header, tab, dan obrolan tanpa tema sendiri") { box, dialog ->
            themes.chunked(4).forEachIndexed { r, group ->
                val line = LinearLayout(this)
                group.forEachIndexed { c, t ->
                    val i = r * 4 + c
                    val tile = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(9), 0, dp(9), 0)
                        background = round(t.page ?: hex("#F0F0F0"), 22).apply {
                            setStroke(dp(if (i == selected) 3 else 1), if (i == selected) t.accent else hex("#DDDDDD"))
                        }
                        addView(View(context).apply { background = round(t.incoming, 8) }, dp(38), dp(13))
                        addView(View(context).apply { background = round(t.accent, 8) },
                            LinearLayout.LayoutParams(dp(29), dp(13)).apply { topMargin = dp(6) })
                    }
                    val col = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                        contentDescription = "Tema ${t.name}"
                        addView(tile, dp(68), dp(68))
                        addView(text(if (i == selected) "✓ ${t.name}" else t.name, 12f, ink, i == selected))
                        setOnClickListener {
                            ui.edit().putInt(if (name == null) "tema" else "tema:$name", i).apply()
                            dialog.dismiss()
                            render()
                        }
                    }
                    line.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                }
                box.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            }
        }
    }

    private fun actions(f: File): Boolean {
        sheet(f.name.substringAfter('_'), null) { box, dialog ->
            options(box, dialog, listOf("Simpan ke Unduhan", "Bagikan", "Hapus")) { i ->
                when (i) {
                    0 -> save(f)
                    1 -> share(f)
                    else -> confirm("file ini") { Files.remove(this, f) }
                }
            }
        }
        return true
    }

    private fun share(f: File) = share(listOf(f))

    private fun share(files: List<File>) {
        if (files.isEmpty()) return
        if (files.size > 100) {
            Toast.makeText(this, "Maksimal 100 file sekali bagikan", Toast.LENGTH_SHORT).show()
            return
        }
        val uris = ArrayList(files.map { FileProvider.getUriForFile(this, "com.arsip.pesan.files", it) })
        val types = files.map { mime(it) }.distinct()
        val groups = types.map { it.substringBefore('/') }.distinct()
        val type = types.singleOrNull() ?: groups.singleOrNull()?.let { "$it/*" } ?: "*/*"
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri("", uris[0]).apply {
            uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
        }
        startActivity(Intent.createChooser(send, "Bagikan"))
    }

    private fun save(f: File) = save(listOf(f))

    private fun save(files: List<File>) = thread {
        val folder = "Download"
        val done = files.count { f ->
            runCatching {
                val type = mime(f)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, f.name.substringAfter('_'))
                    if (type != "*/*") put(MediaStore.MediaColumns.MIME_TYPE, type)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/Alethra WA Saver")
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
                contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
            }.isSuccess
        }
        runOnUiThread {
            val message = when {
                done == 0 -> "Gagal menyimpan"
                done < files.size -> "$done dari ${files.size} file tersimpan di $folder/Alethra WA Saver"
                else -> "Tersimpan di $folder/Alethra WA Saver"
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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

    private fun category(f: File): Int {
        val mime = mime(f)
        return when {
            mime.startsWith("image") -> 1
            mime.startsWith("video") -> 2
            mime.startsWith("audio") || f.extension.lowercase() in listOf("opus", "amr") -> 4
            else -> 3
        }
    }

    private fun visibleFiles(type: String): List<File> {
        val access = Environment.isExternalStorageManager()
        val q = search.text.toString().trim()
        return Files.list(this, type)
            .filter { it.name.substringAfter('_').contains(q, true) && (!onlyDeleted || access && Files.isGone(this, it)) }
            .filter { type != "media" || kindFilter == 0 || category(it) == kindFilter }
            .sortedByDescending { it.lastModified() }
    }

    private fun files() {
        val access = Environment.isExternalStorageManager()
        val files = shown
        show(files.size) { i ->
            val f = files[i]
            val selecting = picked.isNotEmpty()
            val selected = f.name in picked
            val lead = if (selected) circle("✓") else thumb(f)
            item(lead, f.name.substringAfter('_'), time(f.lastModified()), access && Files.isGone(this, f), selected,
                if (selecting) null else ({ actions(f); Unit }))
                .apply {
                    setOnClickListener { if (selecting) toggle(f) else open(f) }
                    setOnLongClickListener { toggle(f); true }
                }
        }
    }

    private fun thumb(f: File): View {
        val mime = mime(f)
        val pdf = mime == "application/pdf"
        if (!pdf && !mime.startsWith("image") && !mime.startsWith("video")) {
            // Tanpa preview: logo dengan warna latar sesuai jenis file.
            val ext = f.extension.lowercase()
            val (logo, color) = when {
                ext == "opus" || ext == "amr" -> R.drawable.ic_jenis_suara to "#C0396B"
                mime.startsWith("audio") -> R.drawable.ic_jenis_audio to "#7B4FC9"
                ext in listOf("doc", "docx", "odt", "rtf", "txt") -> R.drawable.ic_jenis_teks to "#2F6FD0"
                ext in listOf("xls", "xlsx", "ods", "csv") -> R.drawable.ic_jenis_tabel to "#1E7F4F"
                ext in listOf("ppt", "pptx", "odp") -> R.drawable.ic_jenis_slide to "#D9662B"
                ext in listOf("zip", "rar", "7z") -> R.drawable.ic_jenis_zip to "#B7820F"
                ext == "apk" -> R.drawable.ic_jenis_apk to "#00838F"
                else -> R.drawable.ic_jenis_lain to "#607078"
            }
            return ImageView(this).apply {
                setImageResource(logo); scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12)); background = round(Color.parseColor(color), 14)
            }
        }
        val v = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = round(muted, 8); clipToOutline = true }
        thread {
            runCatching {
                val size = Size(dp(96), dp(96))
                val bmp = if (pdf) firstPage(f)
                    else if (mime.startsWith("image")) ThumbnailUtils.createImageThumbnail(f, size, null)
                    else ThumbnailUtils.createVideoThumbnail(f, size, null)
                runOnUiThread { v.setImageBitmap(bmp) }
            }
        }
        return v
    }

    private fun firstPage(f: File): Bitmap =
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                pdf.openPage(0).use { page ->
                    val width = dp(200)
                    val height = (width.toLong() * page.height / page.width).toInt().coerceIn(1, width * 2)
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }

    private fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())
        ?: if (f.extension.equals("opus", true)) "audio/ogg" else "*/*"

    private fun settings() {
        closeSearch()
        switch.isChecked = false
        inSettings = true
        render()
        list.post { list.setSelection(0) }
    }

    private fun closeSettings() {
        inSettings = false
        render()
        if (chat != null) list.post { list.setSelection(list.count - 1) }
    }

    private fun settingsPage() {
        val views = mutableListOf<View>()
        fun section(label: String) = views.add(text(label, 13f, muted, true).apply {
            setPadding(dp(24), dp(16), dp(24), dp(6))
        })
        fun entry(label: String, value: String?, action: (() -> Unit)?) {
            val inner = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; background = round(card, 18)
                setPadding(dp(20), dp(15), dp(20), dp(15))
            }
            inner.addView(text(label, 16f, ink), LinearLayout.LayoutParams(0, -2, 1f))
            if (value != null) inner.addView(text(value, 14f, muted))
            views.add(FrameLayout(this).apply {
                setPadding(gap(8), rowGap(), gap(8), rowGap()); addView(inner)
                if (action != null) setOnClickListener { action() }
            })
        }
        // Satu baris dengan kolom sama lebar; kolom terpilih diberi warna hijau.
        fun columns(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
            val line = LinearLayout(this).apply { setPadding(dp(8), dp(3), dp(8), dp(3)) }
            labels.forEachIndexed { i, label ->
                val on = i == selected
                line.addView(text(label, 13f, if (on) Color.WHITE else ink, on).apply {
                    gravity = Gravity.CENTER; minHeight = dp(56); setPadding(dp(4), dp(10), dp(4), dp(10))
                    background = round(if (on) theme().accent else card, 18)
                    isSelected = on
                    setOnClickListener { pick(i) }
                }, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
            }
            views.add(line)
        }
        fun choice(key: String, default: Int, labels: List<String>) = columns(labels, ui.getInt(key, default)) { i ->
            ui.edit().putInt(key, i).apply()
            recreate()
        }
        fun mark(on: Boolean) = if (on) "Aktif" else "Belum aktif"

        section("Izin")
        entry("Izin notifikasi", mark(hasNotif())) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        entry("Izin file", mark(Environment.isExternalStorageManager())) {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        }
        entry("Pemberitahuan", mark(getSystemService(NotificationManager::class.java).areNotificationsEnabled())) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        section("Penyimpanan")
        val media = Files.list(this, "media")
        val status = Files.list(this, "status")
        val other = Files.list(this, "avatar").sumOf { it.length() } + getDatabasePath("chat.db").length()
        fun usage(files: List<File>) = "${files.size} file · ${size(files.sumOf { it.length() })}"
        entry("Media", usage(media), null)
        entry("Status", usage(status), null)
        entry("Pesan dan foto profil", size(other), null)
        entry("Total arsip", size((media + status).sumOf { it.length() } + other), null)
        section("Hapus otomatis media lama")
        val days = getSharedPreferences("cfg", 0).getInt("umur", 0)
        columns(ages.map { if (it == 0) "Mati" else "$it hari" }, ages.indexOf(days)) { i -> setAge(ages[i]) }
        views.add(text("Berlaku untuk media dan status. Media yang sudah dihapus dari WhatsApp tetap disimpan.", 12f, muted)
            .apply { setPadding(dp(24), dp(4), dp(24), 0) })
        section("Tema warna")
        entry("Tema aplikasi", "${theme().name}  ▾") { themeSheet() }
        section("Gaya tampilan")
        choice("gaya", 0, listOf("Bulat", "Kotak", "Garis", "Datar"))
        section("Ukuran huruf")
        choice("huruf", 1, listOf("Kecil", "Sedang", "Besar", "Sangat besar"))
        section("Mode terang/gelap")
        choice("mode", 0, listOf("Ikuti HP", "Terang", "Gelap"))
        section("Tentang")
        columns(listOf("Versi ${BuildConfig.VERSION_NAME}", "Periksa pembaruan"), -1) { i ->
            if (i == 1) Updater(this).check(true)
        }
        show(views.size) { views[it] }
    }

    private fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(this, bytes)

    private fun setAge(days: Int) {
        fun apply() {
            getSharedPreferences("cfg", 0).edit().putInt("umur", days).apply()
            render()
            thread { runCatching { Files.backup(this) }; runOnUiThread { render() } }
        }
        if (days == 0) return apply()
        // Tanpa izin file, tidak bisa diperiksa mana yang masih ada di WhatsApp.
        if (!Environment.isExternalStorageManager()) {
            Toast.makeText(this, "Aktifkan izin file terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }
        val old = Files.old(this, days)
        AlertDialog.Builder(this).setTitle("Hapus otomatis setelah $days hari?")
            .setMessage("${old.size} file (${size(old.sumOf { it.length() })}) akan langsung dihapus dari Alethra: WA Saver, " +
                "lalu file lain menyusul saat umurnya lewat. Tidak bisa dibatalkan.")
            .setPositiveButton("Aktifkan") { _, _ -> apply() }
            .setNegativeButton("Batal", null).show()
    }

    private fun open(f: File) {
        val uri = FileProvider.getUriForFile(this, "com.arsip.pesan.files", f)
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { Toast.makeText(this, "Tidak ada aplikasi untuk membuka file ini", Toast.LENGTH_SHORT).show() }
    }
}
