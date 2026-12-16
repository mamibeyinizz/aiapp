package com.example

import com.example.utils.AdminSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminSiteTest {
    @Test fun sanitize() {
        assertEquals("https://yonetim.qrmenuofficial.com", AdminSite.sanitize(" https://yonetim.qrmenuofficial.com/ "))
        assertNull(AdminSite.sanitize("http://yonetim.qrmenuofficial.com"))
        assertNull(AdminSite.sanitize(""))
        assertNull(AdminSite.sanitize(null))
        assertNull(AdminSite.sanitize("https://"))
    }
    @Test fun alanAdiKisiti() {
        assertEquals("https://qrmenuofficial.com", AdminSite.sanitize("https://qrmenuofficial.com"))
        assertEquals("https://yonetim.qrmenuofficial.com", AdminSite.sanitize("https://yonetim.qrmenuofficial.com"))
        assertEquals("https://a.b.qrmenuofficial.com", AdminSite.sanitize("https://a.b.qrmenuofficial.com/"))
        assertNull(AdminSite.sanitize("https://evilqrmenuofficial.com"))
        assertNull(AdminSite.sanitize("https://qrmenuofficial.com.evil.com"))
        assertNull(AdminSite.sanitize("https://yonetim.qrmenuofficial.com@evil.com"))
        assertNull(AdminSite.sanitize("https://.qrmenuofficial.com"))
        assertNull(AdminSite.sanitize("https://yonetim.qrmenuofficial.com:8443"))
        assertNull(AdminSite.sanitize("http://yonetim.qrmenuofficial.com"))
        assertNull(AdminSite.sanitize("   "))
        assertEquals("https://yonetim.qrmenuofficial.com/wp-json/qrservis/v1/analytics",
            AdminSite.endpoint("https://evilqrmenuofficial.com", "analytics"))
    }
    @Test fun endpointGecersizseVarsayilan() {
        assertEquals("https://yonetim.qrmenuofficial.com/wp-json/qrservis/v1/analytics", AdminSite.endpoint("http://x", "analytics"))
        assertEquals("https://x.qrmenuofficial.com/wp-json/qrservis/v1/create-user", AdminSite.endpoint("https://x.qrmenuofficial.com/", "create-user"))
    }
    @Test fun noRoute() {
        assertTrue(AdminSite.isNoRoute(404, """{"code":"rest_no_route","message":"x","data":{"status":404}}"""))
        assertTrue(AdminSite.isNoRoute(404, "<html>Not Found</html>"))
        assertFalse(AdminSite.isNoRoute(404, """{"code":"user_not_found"}"""))
        assertFalse(AdminSite.isNoRoute(500, """{"code":"rest_no_route"}"""))
    }
}
