package com.arsip.pesan

// Memberi tahu layar yang sedang terbuka bahwa arsip berubah.
object Events {
    @Volatile var listener: (() -> Unit)? = null
    fun changed() { listener?.invoke() }
}
