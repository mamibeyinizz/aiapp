package com.example

import com.example.utils.AppForeground
import com.example.utils.TicketPush
import com.example.utils.TicketPush.Decision
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F8: FCM fiş mesajı → bildirim kararı; ön plan bastırması. */
class TicketPushTest {
    private val kitchen = TicketPush.Session("k1", "mutfak", "b1")
    private val waiter = TicketPush.Session("g1", "garson", "b1")
    private val komi = TicketPush.Session("komi1", "komi", "b1")

    private fun msg(type: String = "ticket_new", hedef: String = "rol:mutfak", branch: String = "b1") = mapOf(
        "type" to type, "ticketId" to "o1_mutfak", "branchId" to branch, "masaAd" to "Bahçe 6",
        "istasyon" to "mutfak", "ozet" to "2× Lahmacun (Duble)", "hedef" to hedef,
    )
    private fun decide(d: Map<String, String>, s: TicketPush.Session?, orders: Boolean = true, alerts: Boolean = true, fg: (String) -> Boolean = { false }) =
        TicketPush.decide(d, s, orders, alerts, fg)

    @After fun reset() = AppForeground.resetForTest()

    @Test fun `yeni fis - Yeni fis kanali, baslik, ozet, etiket ticketId, hedef istasyon`() {
        val r = decide(msg(), kitchen) as Decision.Show
        assertEquals(TicketPush.CHANNEL_NEW, r.spec.channelId)
        assertEquals("Bahçe 6 · Mutfak — yeni fiş", r.spec.title)
        assertEquals("2× Lahmacun (Duble)", r.spec.text)
        assertEquals("o1_mutfak", r.spec.tag)
        assertEquals(TicketPush.TARGET_STATION, r.spec.target)
    }

    @Test fun `hazir fis - Hazir kanali, garson Siparislerim, komi komi ekrani, mudur ana ekran`() {
        val g = decide(msg("ticket_ready", "uid:g1"), waiter) as Decision.Show
        assertEquals(TicketPush.CHANNEL_READY, g.spec.channelId)
        assertEquals("Bahçe 6 · Mutfak hazır", g.spec.title)
        assertEquals(TicketPush.TARGET_MY_TICKETS, g.spec.target)
        assertEquals(TicketPush.TARGET_KOMI, (decide(msg("ticket_ready", "rol:komi"), komi) as Decision.Show).spec.target)
        val m = decide(msg("ticket_ready", "uid:m1"), TicketPush.Session("m1", "mudur", "b1")) as Decision.Show
        assertEquals(TicketPush.TARGET_HOME, m.spec.target)
    }

    @Test fun `fis mesaji degilse mevcut duyuru yolu`() {
        assertEquals(Decision.NotTicket, decide(mapOf("title" to "Duyuru"), kitchen))
        assertEquals(Decision.NotTicket, decide(mapOf("type" to "announcement"), kitchen))
        assertTrue(decide(mapOf("type" to "ticket_baska"), kitchen) is Decision.Ignore)
    }

    @Test fun `ORDERS_ENABLED kapali - hicbir fis bildirimi yok`() {
        assertTrue(decide(msg(), kitchen, orders = false) is Decision.Ignore)
    }

    @Test fun `alici kontrolu - ortak tablette eski token - sube, rol, uid eslesmeli`() {
        assertTrue(decide(msg(), null) is Decision.Ignore)
        assertTrue(decide(msg(branch = "b2"), kitchen) is Decision.Ignore)
        assertTrue(decide(msg(hedef = "rol:bar"), kitchen) is Decision.Ignore)                  // tablette artık bar değil mutfak
        assertTrue(decide(msg("ticket_ready", "uid:g2"), waiter) is Decision.Ignore)            // başka garsonun fişi
        assertTrue(decide(msg(hedef = "mutfak"), kitchen) is Decision.Ignore)                   // bozuk hedef
        assertTrue(decide(msg(), TicketPush.Session("k1", "", "b1")) is Decision.Ignore)
    }

    @Test fun `Siparis fisi sesleri anahtari kapaliysa gosterilmez`() {
        assertTrue(decide(msg(), kitchen, alerts = false) is Decision.Ignore)
    }

    @Test fun `on plan bastirmasi - yalniz on planda VE uygulama ici kaynak etkinken`() {
        val f = AppForeground::suppresses
        assertTrue("arka plan: göster", decide(msg(), kitchen, fg = f) is Decision.Show)
        val unregister = AppForeground.register(TicketPush.TYPE_NEW)
        assertTrue("kaynak var ama arka plan: göster", decide(msg(), kitchen, fg = f) is Decision.Show)
        AppForeground.onStart()
        assertTrue("ön plan + kaynak: bastır", decide(msg(), kitchen, fg = f) is Decision.Ignore)
        assertTrue("ön plan ama hazır kaynağı yok: göster", decide(msg("ticket_ready", "rol:komi"), komi, fg = f) is Decision.Show)
        unregister(); unregister()                                                              // çift çağrı güvenli
        assertTrue("ön plan, kaynak gitti (Ayarlar ekranı): göster", decide(msg(), kitchen, fg = f) is Decision.Show)
        AppForeground.onStop(); AppForeground.onStop()                                          // eksiye düşmez
        AppForeground.register(TicketPush.TYPE_NEW)
        assertFalse(AppForeground.suppresses(TicketPush.TYPE_NEW))
    }
}
