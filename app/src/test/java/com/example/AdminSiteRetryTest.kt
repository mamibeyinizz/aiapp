package com.example

import com.example.utils.AdminSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class AdminSiteRetryTest {
    @Test fun gecici_sunucu_hatalari_denenir() {
        for (c in listOf(502, 503, 504)) assertTrue("HTTP $c", AdminSite.shouldRetryStatus(c))
    }

    // Gövde JSON da olsa 503 denenir (karar yalnızca koda bağlı).
    @Test fun jsonGovdeli503Denenir() {
        assertTrue(AdminSite.shouldRetryStatus(503))
    }

    @Test fun digerKodlarDenenmez() {
        for (c in listOf(200, 201, 400, 401, 403, 404, 409, 429, 500, 501)) assertFalse("HTTP $c", AdminSite.shouldRetryStatus(c))
    }

    @Test fun baglantiZamanAsimiDenenir() {
        assertTrue(AdminSite.shouldRetryException(SocketTimeoutException("connect timed out")))
        assertTrue(AdminSite.shouldRetryException(SocketTimeoutException("failed to connect to host (443) after 15000ms")))
    }

    @Test fun okumaZamanAsimiVeDigerIstisnalarDenenmez() {
        assertFalse(AdminSite.shouldRetryException(SocketTimeoutException("Read timed out")))
        assertFalse(AdminSite.shouldRetryException(SocketTimeoutException(null)))
        assertFalse(AdminSite.shouldRetryException(IOException("connect")))
    }

    @Test fun beklemeVeSinir() {
        assertEquals(2, AdminSite.MAX_RETRIES)
        assertEquals(1000L, AdminSite.retryDelayMs(1))
        assertEquals(2000L, AdminSite.retryDelayMs(2))
    }

    @Test fun mesajHttpKoduIcermez() {
        assertEquals("Sunucu geçici olarak yanıt vermedi. Biraz sonra tekrar deneyin.", AdminSite.SERVER_BUSY_MESSAGE)
        assertFalse(AdminSite.SERVER_BUSY_MESSAGE.contains("HTTP"))
    }
}
