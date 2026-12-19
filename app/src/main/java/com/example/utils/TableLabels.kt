package com.example.utils

import com.example.data.Table

/**
 * F5d: masa gösterimi ve seçici sırası. Masalar WP'den senkronlanır (kimlik = slug: "bahce-6", "31"),
 * gösterim adı `ad` ("Bahçe 6"). Elle eklenmiş eski masalarda `ad` yoktur: "Masa 5".
 */
object TableLabels {
    const val MANUAL_DISABLED = "Masalar WP'den senkronlanıyor; elle masa eklenemez/silinemez."

    /** Gösterim: ad doluysa olduğu gibi (WP zaten "Masa 2" yazabilir), yoksa "Masa <masaNo>". */
    fun label(t: Table): String = t.ad.trim().ifBlank { "Masa ${t.masaNo}".trim() }

    /** Seçicide yalnızca aktif masalar. */
    fun active(tables: List<Table>): List<Table> = tables.filter { it.aktif }

    /** Doğal sıralama: "Masa 2" < "Masa 10"; sayı parçaları sayısal, diğerleri harf duyarsız (tr). */
    fun sorted(tables: List<Table>): List<Table> =
        tables.sortedWith(Comparator { a, b -> natural(label(a), label(b)) })

    internal fun natural(a: String, b: String): Int {
        val ca = chunks(a); val cb = chunks(b)
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]; val y = cb[i]
            val nx = x.toBigIntegerOrNull(); val ny = y.toBigIntegerOrNull()
            val c = if (nx != null && ny != null) nx.compareTo(ny) else x.compareTo(y, ignoreCase = true)
            if (c != 0) return c
        }
        return ca.size.compareTo(cb.size)
    }

    private fun chunks(s: String): List<String> =
        Regex("\\d+|\\D+").findAll(s.trim()).map { it.value }.toList()
}
