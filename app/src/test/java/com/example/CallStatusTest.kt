package com.example

import com.example.utils.CallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStatusTest {
    @Test
    fun wordpressStatusesCountAsProcessed() {
        listOf("onaylandi", "hazirlaniyor", "serviste", "tamamlandi").forEach {
            assertTrue(it, CallStatus.isProcessed(it))
            assertTrue(it, CallStatus.isHandled(it))
            assertFalse(it, CallStatus.isPending(it))
        }
    }

    @Test
    fun pendingCancelledAndUnknown() {
        assertTrue(CallStatus.isPending("bekliyor"))
        assertTrue(CallStatus.isCancelled("iptal"))
        assertTrue(CallStatus.isHandled("iptal"))
        assertFalse(CallStatus.isProcessed("iptal"))
        assertFalse(CallStatus.isHandled("garip"))
        assertFalse(CallStatus.isHandled(null))
    }

    @Test
    fun labels() {
        assertEquals("Hazırlanıyor", CallStatus.label("hazirlaniyor"))
        assertEquals("Serviste", CallStatus.label("serviste"))
        assertEquals("Tamamlandı", CallStatus.label("tamamlandi"))
        assertEquals("Bilinmiyor", CallStatus.label(null))
        assertEquals("x", CallStatus.label("x"))
    }

    @Test fun canliPencereSaatBasinaYuvarlanir() {
        val h = 3_600_000L
        val now = 100 * h + 1_234_567
        org.junit.Assert.assertEquals(76 * h, CallStatus.liveWindowStartMs(now))
        org.junit.Assert.assertEquals(CallStatus.liveWindowStartMs(now), CallStatus.liveWindowStartMs(now + 1000))
    }

    @Test fun islenmisGorunurlukBaslangici() {
        // onaylandiAt varsa o
        org.junit.Assert.assertEquals(1000L, CallStatus.handledSinceMs("onaylandi", 1000L, null, 5000L, 10L))
        // WP hazirlaniyor: onaylandiAt yok → geçişin görüldüğü an (createdAt değil)
        org.junit.Assert.assertEquals(5000L, CallStatus.handledSinceMs("hazirlaniyor", null, null, 5000L, 10L))
        // iptal: iptalAt
        org.junit.Assert.assertEquals(7000L, CallStatus.handledSinceMs("iptal", 1000L, 7000L, 5000L, 10L))
        // hiçbiri yok → createdAt
        org.junit.Assert.assertEquals(10L, CallStatus.handledSinceMs("serviste", null, null, null, 10L))
    }

    @Test fun yirmiSaniyeSiniri() {
        org.junit.Assert.assertTrue(CallStatus.isHandledStillVisible(0L, 20_999L))
        org.junit.Assert.assertFalse(CallStatus.isHandledStillVisible(0L, 21_000L))
    }
}
