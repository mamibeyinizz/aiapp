package com.example

import com.example.utils.QrTicket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrTicketTest {
    @Test fun kaynak_qr_ise_rozet() {
        assertTrue(QrTicket.isQr("qr"))
        assertFalse(QrTicket.isQr("garson"))
        assertFalse("eski kayıtta kaynak yok", QrTicket.isQr(""))
    }

    @Test fun uyari_etiketi_metin_olarak_yazilir() {
        assertEquals("TÜKENDİ", QrTicket.warningLabel("tukendi"))
        assertEquals("PASİF", QrTicket.warningLabel("pasif"))
        assertNull(QrTicket.warningLabel(""))
        assertNull(QrTicket.warningLabel("bilinmeyen"))
    }

    @Test fun erisilebilirlik_metni_urun_adini_icerir() {
        assertTrue(QrTicket.warningDescription("Sufle", "tukendi")!!.contains("Sufle"))
        assertTrue(QrTicket.warningDescription("Eski", "pasif")!!.contains("pasif"))
        assertNull(QrTicket.warningDescription("X", ""))
    }
}
