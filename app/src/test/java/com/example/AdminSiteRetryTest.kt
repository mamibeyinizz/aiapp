package com.example

import com.example.utils.AdminSite
import com.example.utils.Attempt
import com.example.utils.retrying
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class AdminSiteRetryTest {
    @Test fun yalnizca502Ve503Denenir() {
        assertTrue(AdminSite.shouldRetryStatus(502))
        assertTrue(AdminSite.shouldRetryStatus(503))
        assertFalse("504: istek işlenmiş olabilir", AdminSite.shouldRetryStatus(504))
        for (c in listOf(200, 201, 400, 401, 403, 404, 409, 429, 500, 501)) assertFalse("HTTP $c", AdminSite.shouldRetryStatus(c))
    }

    @Test fun jsonGovdeDenenmez_jsonOlmayanDenenir() {
        assertFalse(AdminSite.shouldRetryResponse(503, """{"success":false,"msg":"Bakımda"}"""))
        assertFalse(AdminSite.shouldRetryResponse(502, "  \n {\"code\":\"x\"}"))
        assertTrue(AdminSite.shouldRetryResponse(503, "<html>Service Unavailable</html>"))
        assertTrue(AdminSite.shouldRetryResponse(502, ""))
        assertTrue(AdminSite.shouldRetryResponse(503, "Bad Gateway"))
        assertFalse(AdminSite.shouldRetryResponse(504, "<html></html>"))
        assertFalse(AdminSite.shouldRetryResponse(401, "<html></html>"))
    }

    @Test fun baglantiAsamasiHatalari() {
        assertTrue(AdminSite.isConnectPhaseRetryable(SocketTimeoutException("x")))
        assertTrue(AdminSite.isConnectPhaseRetryable(ConnectException("refused")))
        assertTrue(AdminSite.isConnectPhaseRetryable(UnknownHostException("host")))
        assertFalse(AdminSite.isConnectPhaseRetryable(SSLHandshakeException("tls")))
        assertFalse(AdminSite.isConnectPhaseRetryable(IOException("connect")))
    }

    @Test fun beklemeVeSinir() {
        assertEquals(2, AdminSite.MAX_RETRIES)
        assertEquals(1000L, AdminSite.retryDelayMs(1))
        assertEquals(2000L, AdminSite.retryDelayMs(2))
        assertFalse(AdminSite.SERVER_BUSY_MESSAGE.contains("HTTP"))
    }

    // --- retrying() sahte lambdalarla ---
    private fun run(vararg results: Attempt<Int>): Triple<Int, Int, List<Long>> {
        var calls = 0
        val sleeps = mutableListOf<Long>()
        val v = retrying(AdminSite.MAX_RETRIES, { AdminSite.retryDelayMs(it) }, { sleeps += it }) { results[calls++] }
        return Triple(v, calls, sleeps)
    }

    @Test fun u503_u503_200_basarili() {
        val (v, calls, sleeps) = run(Attempt.Transient(503), Attempt.Transient(503), Attempt.Final(200))
        assertEquals(200, v); assertEquals(3, calls); assertEquals(listOf(1000L, 2000L), sleeps)
    }

    @Test fun u503_x3_son_hata_tam3Istek() {
        val (v, calls, sleeps) = run(Attempt.Transient(503), Attempt.Transient(503), Attempt.Transient(503))
        assertEquals(503, v); assertEquals(3, calls); assertEquals(listOf(1000L, 2000L), sleeps)
    }

    @Test fun u400_hemen_biter() {
        val (v, calls, sleeps) = run(Attempt.Final(400))
        assertEquals(400, v); assertEquals(1, calls); assertTrue(sleeps.isEmpty())
    }

    @Test fun baglantiAsamasiHatasiDener_okumaHatasiDenemez() {
        // bağlantı aşaması: Transient → tekrar
        val (v1, calls1, _) = run(Attempt.Transient(-1), Attempt.Final(200))
        assertEquals(200, v1); assertEquals(2, calls1)
        // okuma/yazma aşaması: Final → tek istek
        val (v2, calls2, sleeps2) = run(Attempt.Final(-2))
        assertEquals(-2, v2); assertEquals(1, calls2); assertTrue(sleeps2.isEmpty())
    }
}
