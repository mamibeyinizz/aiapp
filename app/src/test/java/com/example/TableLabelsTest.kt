package com.example

import com.example.data.Table
import com.example.utils.TableLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F5d: WP'den senkronlanan masaların gösterimi, aktif süzgeci ve doğal sıralama. */
class TableLabelsTest {
    private fun t(id: String, masaNo: String, ad: String = "", aktif: Boolean = true) = Table(id = id, masaNo = masaNo, ad = ad, aktif = aktif)

    @Test fun `ad varsa ad gosterilir yoksa Masa masaNo`() {
        assertEquals("Bahçe 6", TableLabels.label(t("b1__bahce-6", "bahce-6", " Bahçe 6 ")))
        assertEquals("Masa 5", TableLabels.label(t("elle", "5")))
        assertEquals("Masa 2", TableLabels.label(t("b1__masa-2", "masa-2", "Masa 2")))
    }

    @Test fun `yalniz aktif masalar - aktif alani olmayan elle masa aktif sayilir`() {
        val list = listOf(t("a", "1", "A"), t("b", "2", "B", aktif = false), t("elle", "9"))
        assertEquals(listOf("a", "elle"), TableLabels.active(list).map { it.id })
    }

    @Test fun `dogal siralama - Masa 2 Masa 10dan once, sayilar yazilardan once`() {
        val sorted = TableLabels.sorted(listOf(
            t("1", "masa-10", "Masa 10"), t("2", "bahce-6", "Bahçe 6"), t("3", "masa-2", "Masa 2"),
            t("4", "31", "31"), t("5", "bahce-12", "Bahçe 12"), t("6", "7", "7"),
        )).map { TableLabels.label(Table(ad = it.ad, masaNo = it.masaNo)) }
        assertEquals(listOf("7", "31", "Bahçe 6", "Bahçe 12", "Masa 2", "Masa 10"), sorted)
    }

    @Test fun `ayni etiket kararli ve bos liste hata vermez`() {
        assertTrue(TableLabels.sorted(emptyList()).isEmpty())
        assertEquals(0, TableLabels.natural("Masa 3", "masa 3"))
        assertTrue(TableLabels.natural("Masa 3", "Masa 3A") < 0)
    }
}
