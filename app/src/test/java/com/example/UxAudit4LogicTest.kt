package com.example

import com.example.data.User
import com.example.ui.roleSelectorRows
import com.example.utils.BranchLabels
import com.example.utils.CredentialRules
import com.example.utils.ShiftDateTimeUtils
import com.example.utils.UserFilters
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Date

/** UX denetimi 4. tur: değişen saf mantık (filtre çipleri, şube alt başlığı, personel süre etiketleri, rol segmentleri, kural ipuçları). */
class UxAudit4LogicTest {

    private fun u(rol: String, aktif: Boolean = true, uid: String = "$rol-$aktif-${System.nanoTime()}") =
        User(uid = uid, kullaniciAdi = uid, rol = rol, ad = uid, aktif = aktif)

    // ---- 12: rol filtre çipleri ----

    @Test fun `sayisi 0 olan rol cipi gizlenir, Tumu her zaman gorunur`() {
        val chips = UserFilters.chips(listOf(u("mudur"), u("mudur"), u("mutfak")))
        val keys = chips.map { it.key }
        assertEquals(listOf("all", "mudur", "saha", "active", "passive"), keys)   // garson yok → gizli
        assertFalse("garson" in keys)
        assertEquals("Tümü", chips.first().label)
        assertEquals(3, chips.first().count)
    }

    @Test fun `kullanici yokken yalniz Tumu ve durum cipleri kalir`() {
        val keys = UserFilters.chips(emptyList()).map { it.key }
        assertEquals(listOf("all", "active", "passive"), keys)
    }

    @Test fun `tum roller varsa bes cip`() {
        val users = listOf(u("mudur"), u("garson"), u("bar"))
        assertEquals(listOf("all", "mudur", "garson", "saha", "active", "passive"), UserFilters.chips(users).map { it.key })
    }

    @Test fun `istasyon cipi mutfak bar komiyi sayar`() {
        val users = listOf(u("mutfak"), u("bar"), u("komi"), u("garson"))
        assertEquals(3, UserFilters.chips(users).first { it.key == "saha" }.count)
    }

    @Test fun `secili cip gizlenirse Tumune dusulur`() {
        val before = listOf(u("garson"), u("mudur"))
        assertEquals("garson", UserFilters.effectiveFilter("garson", UserFilters.chips(before)))
        val after = listOf(u("mudur"))
        assertEquals("all", UserFilters.effectiveFilter("garson", UserFilters.chips(after)))
        assertEquals("active", UserFilters.effectiveFilter("active", UserFilters.chips(emptyList())))
    }

    @Test fun `filtre uygulama`() {
        val users = listOf(u("mudur"), u("garson"), u("garson", aktif = false), u("komi"))
        assertEquals(4, UserFilters.apply(users, "all").size)
        assertEquals(2, UserFilters.apply(users, "garson").size)
        assertEquals(1, UserFilters.apply(users, "saha").size)
        assertEquals(1, UserFilters.apply(users, "passive").size)
        assertEquals(3, UserFilters.apply(users, "active").size)
    }

    // ---- 13: şube başlığı alt satırı ----

    @Test fun `alt satir adla ayniysa gizlenir (buyuk kucuk harf yok sayilir)`() {
        assertNull(BranchLabels.subtitle("Plus", "plus"))
        assertNull(BranchLabels.subtitle("PLUS", "plus"))
        assertNull(BranchLabels.subtitle(" Plus ", "plus "))
    }

    @Test fun `alt satir farkliysa gorunur`() {
        assertEquals("karakoy-subesi", BranchLabels.subtitle("Karaköy Şubesi", "karakoy-subesi"))
        assertEquals("plus-2", BranchLabels.subtitle("Plus", "plus-2"))
    }

    @Test fun `bos veya eksik slug icin alt satir yok`() {
        assertNull(BranchLabels.subtitle("Plus", ""))
        assertNull(BranchLabels.subtitle("Plus", "   "))
        assertNull(BranchLabels.subtitle("Plus", null))
        assertNull(BranchLabels.subtitle(null, null))
    }

    // ---- 7: personel canlı durum süreleri ----

    private val t0 = 1_800_000_000_000L
    private fun ts(ms: Long) = Timestamp(Date(ms))

    @Test fun `vardiya suresi dakika cozunurlugunde`() {
        assertEquals("2 sa 15 dk", ShiftDateTimeUtils.staffShiftElapsed(ts(t0), t0 + (2 * 60 + 15) * 60_000L + 40_000L))
        assertEquals("1 sa", ShiftDateTimeUtils.staffShiftElapsed(ts(t0), t0 + 60 * 60_000L))
        assertEquals("0 dk", ShiftDateTimeUtils.staffShiftElapsed(ts(t0), t0 + 20_000L))
    }

    @Test fun `okunamayan vardiya baslangicinda sure yok`() {
        assertNull(ShiftDateTimeUtils.staffShiftElapsed(null, t0))
        assertNull(ShiftDateTimeUtils.staffShiftElapsed(ts(t0 + 60_000L), t0))                       // cihaz saati geride
        assertNull(ShiftDateTimeUtils.staffShiftElapsed(ts(t0), t0 + ShiftDateTimeUtils.MAX_VALID_SHIFT_DURATION_MS + 1))
    }

    @Test fun `mola rozeti`() {
        assertEquals("Molada · 5 dk", ShiftDateTimeUtils.staffBreakLabel(ts(t0), t0 + 5 * 60_000L + 10_000L))
        assertEquals("Molada · 1 sa 2 dk", ShiftDateTimeUtils.staffBreakLabel(ts(t0), t0 + 62 * 60_000L))
        assertEquals("Molada", ShiftDateTimeUtils.staffBreakLabel(null, t0))
        assertEquals("Molada", ShiftDateTimeUtils.staffBreakLabel(ts(t0 + 1_000L), t0))
        assertEquals("Molada", ShiftDateTimeUtils.staffBreakLabel(ts(t0), t0 + 25 * 3600_000L))
    }

    // ---- 10: ortak rol seçici ----

    @Test fun `rol segmentleri satirda en fazla 3`() {
        assertEquals(listOf(listOf("mudur", "garson")), roleSelectorRows(listOf("mudur", "garson")))
        assertEquals(listOf(listOf("a", "b", "c"), listOf("d", "e")), roleSelectorRows(listOf("a", "b", "c", "d", "e")))
        assertTrue(roleSelectorRows(emptyList()).isEmpty())
    }

    // ---- 14: kural ipuçları kodla uyumlu ----

    @Test fun `sifre ipucu AppViewModel dogrulamasiyla ayni sayiyi soyler`() {
        val vm = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
            .resolve("com/example/viewmodel/AppViewModel.kt").readText()
        assertTrue("addUser min uzunluk sabiti ile uyuşmuyor", vm.contains("if (sifre.length < ${CredentialRules.PASSWORD_MIN_LENGTH})"))
        assertTrue(CredentialRules.PASSWORD_HINT.contains("${CredentialRules.PASSWORD_MIN_LENGTH}"))
    }

    // ---- 2: duyuru rozeti kırpılmaz ----

    @Test fun `ust cubuklar duyuru rozetini IconButton icine koymaz (daire kirpmasi rozeti keser)`() {
        val screens = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
            .resolve("com/example/ui/screens")
        for (name in listOf("ManagerMainScreen.kt", "WaiterMainScreen.kt")) {
            val src = screens.resolve(name).readText()
            assertTrue("$name: AnnouncementsBellButton kullanılmalı", src.contains("AnnouncementsBellButton("))
            assertFalse("$name: rozet IconButton içinde kırpılır", src.contains("AnnouncementsBellIcon("))
        }
    }
}
