package com.example

import com.example.utils.PaymentLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaymentLabelTest {
    @Test fun bilinenDegerler() {
        assertEquals("Nakit", PaymentLabel.label("nakit"))
        assertEquals("Nakit", PaymentLabel.label(" NAKİT "))
        assertEquals("Kart", PaymentLabel.label("kart"))
        assertEquals("Kart", PaymentLabel.label("Kredi Kartı"))
    }

    @Test fun bilinmeyenDegerDiger() {
        assertEquals("Diğer", PaymentLabel.label("havale"))
        assertEquals("Diğer", PaymentLabel.label("xyz_123"))
    }

    @Test fun nullVeBosSatirYok() {
        assertNull(PaymentLabel.label(null))
        assertNull(PaymentLabel.label("  "))
        assertNull(PaymentLabel.historyLine("hesap", null))
        assertNull(PaymentLabel.historyLine("hesap", ""))
    }

    @Test fun yalnizcaHesapCagrisindaSatirVar() {
        assertEquals("Ödeme: Kart", PaymentLabel.historyLine("hesap", "card"))
        assertNull(PaymentLabel.historyLine("garson", "nakit"))
    }

    @Test fun hamDegerAslaGorunmez() {
        val l = PaymentLabel.historyLine("hesap", "secret_raw_value")!!
        assertEquals("Ödeme: Diğer", l)
    }
}
