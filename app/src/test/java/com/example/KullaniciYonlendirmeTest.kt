package com.example

import com.example.utils.KullaniciYonlendirme
import com.example.utils.UserAdminApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Admin turu kapanış: USER_ADMIN_V2_ENABLED true/false yönlendirmesi. */
class KullaniciYonlendirmeTest {
    @Test fun bayrakKapaliDuzenleEskiDavranis() {
        val p = KullaniciYonlendirme.duzenle(false, "garson", " Ali ", "bar")
        assertEquals(mapOf("ad" to "Ali", "rol" to "bar"), p.istemciAlanlari)
        assertNull(p.callableRol)
    }

    @Test fun bayrakAcikRolIstemcidenYazilmazCallableaGider() {
        val p = KullaniciYonlendirme.duzenle(true, "garson", "Ali", "bar")
        assertEquals(mapOf("ad" to "Ali"), p.istemciAlanlari)
        assertEquals("bar", p.callableRol)
    }

    @Test fun bayrakAcikRolAyniyseCallableYok() {
        val p = KullaniciYonlendirme.duzenle(true, "garson", "Ali", "garson")
        assertFalse("rol" in p.istemciAlanlari)
        assertNull(p.callableRol)
    }

    @Test fun topluBayrakKapaliIstemciBatch400() {
        val (callable, parcalar) = KullaniciYonlendirme.topluParcalar(false, List(401) { "u$it" })
        assertFalse(callable)
        assertEquals(listOf(400, 1), parcalar.map { it.size })
    }

    @Test fun topluBayrakAcikCallable50() {
        val (callable, parcalar) = KullaniciYonlendirme.topluParcalar(true, List(101) { "u$it" })
        assertTrue(callable)
        assertEquals(listOf(50, 50, 1), parcalar.map { it.size })
    }

    @Test fun topluSonucKismiBasari() {
        val r = (UserAdminApi.parse(200, """{"result":{"success":true,"basarili":1,"sonuc":[{"uid":"a","ok":true},{"uid":"b","ok":false,"kod":"permission-denied","mesaj":"Yetkiniz yok."}]}}""") as UserAdminApi.Basari).result
        assertEquals(1 to listOf("Yetkiniz yok."), UserAdminApi.topluSonuc(r))
    }

    @Test fun viewModelYonlendirmeyiKullanir() {
        val vm = File("src/main/java/com/example/viewmodel/AppViewModel.kt").readText()
        assertTrue(vm.contains("KullaniciYonlendirme.duzenle(com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED"))
        assertTrue(vm.contains("KullaniciYonlendirme.topluParcalar("))
        assertFalse("rol istemciden sabit yazılmamalı", Regex("\"rol\" to rol\\s*\\)").containsMatchIn(vm.substringAfter("fun updateUserDetails(").substringBefore("fun updateUserPassword(")))
    }
}
