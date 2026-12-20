package com.example

import com.example.utils.ActiveToggle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Aktif/pasif anahtarı: admin ve müdür AYNI karar fonksiyonunu kullanır; pasife alma onaylı, aktifleştirme onaysız. */
class ActiveToggleTest {
    private fun src(rel: String): String =
        listOf(File("src/main/java/com/example/$rel"), File("app/src/main/java/com/example/$rel")).first { it.isFile }.readText()

    @Test fun pasifeAlmaOnayIster_aktiflestirmeIstemez() {
        assertTrue(ActiveToggle.requiresConfirmation(false))
        assertFalse(ActiveToggle.requiresConfirmation(true))
    }

    @Test fun kullaniciOnayi_yalnizcaPasifeAlmada() {
        assertNull(ActiveToggle.userConfirmation("Mehmet", true))
        val c = ActiveToggle.userConfirmation("Mehmet", false)
        assertNotNull(c)
        assertTrue(c!!.message.contains("Mehmet"))
        assertEquals("Pasife al", c.confirmLabel)
    }

    @Test fun subeOnayi_yalnizcaPasifeAlmada() {
        assertNull(ActiveToggle.branchConfirmation("Merkez", true))
        val c = ActiveToggle.branchConfirmation("Merkez", false)
        assertNotNull(c)
        assertTrue(c!!.message.contains("Merkez"))
    }

    @Test fun iEkranAyniKarariKullanir_ikiYondeSormaYok() {
        val team = src("ui/screens/TeamTab.kt")
        val detail = src("ui/screens/BranchDetailScreen.kt")
        assertTrue("TeamTab ortak karar kullanmalı", team.contains("ActiveToggle.requiresConfirmation(") && team.contains("ActiveToggle.userConfirmation("))
        assertTrue("BranchDetail ortak karar kullanmalı", detail.contains("ActiveToggle.userConfirmation(") && detail.contains("ActiveToggle.branchConfirmation("))
        // Ortak satır bileşeni: iki ekran da kendi Switch'ini çizmez
        assertTrue(team.contains("ActiveSwitchRow(") && detail.contains("ActiveSwitchRow("))
        // Eski "iki yönde sor" metni kalmamalı
        assertFalse(team.contains("Kullanıcı aktif yapılsın mı"))
    }
}
