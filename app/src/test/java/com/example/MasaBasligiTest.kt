package com.example

import com.example.utils.FormatUtils.formatMasaTitle
import org.junit.Assert.assertEquals
import org.junit.Test

/** Çağrı kartı ve bildirimdeki masa başlığı (WP masa slug'ından). */
class MasaBasligiTest {
    @Test fun `masa onekli ve sayisal adresler tek Masa ile yazilir`() {
        for ((girdi, beklenen) in listOf("5" to "Masa 5", "masa-5" to "Masa 5", "Masa masa-31" to "Masa 31", "MASA 7" to "Masa 7", "3a" to "Masa 3a", "" to "Masa", "masa-" to "Masa"))
            assertEquals(beklenen, formatMasaTitle(girdi))
    }

    @Test fun `bolum adli masada Masa oneki yok ve Turkce harfler yerinde`() {
        for ((girdi, beklenen) in listOf("bahce-12" to "Bahçe 12", "teras-3" to "Teras 3", "ust-kat-4" to "Üst Kat 4", "vip-1" to "VIP 1", "ic-salon-2" to "İç Salon 2", "masa-bahce-2" to "Masa Bahçe 2"))
            assertEquals(beklenen, formatMasaTitle(girdi))
    }
}
