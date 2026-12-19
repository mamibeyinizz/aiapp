package com.example

import com.example.utils.CallAlertCoordinator
import com.example.utils.CallAlertPolicy
import com.example.utils.CallAlertPolicy.PendingCall
import com.example.utils.CallAlertPolicy.State
import com.example.utils.CallSummary
import com.example.utils.StopScheduler
import org.junit.Assert.*
import org.junit.Test

class CallAlertPolicyTest {
    private fun c(id: String, seen: Long, alertable: Boolean = true) = PendingCall(id, "garson", seen, alertable)

    @Test fun `sabitler`() {
        assertEquals(3_000L, CallAlertPolicy.MAX_PLAY_MS)
        assertEquals(5_000L, CallAlertPolicy.MIN_GAP_MS)
        assertEquals(30_000L, CallAlertPolicy.REMIND_AFTER_MS)
    }

    @Test fun `tek cagri hemen calar, 30 sn sonra tek hatirlatma`() {
        val d0 = CallAlertPolicy.decide(1_000, listOf(c("a", 1_000)), State())
        assertTrue(d0.play); assertEquals(listOf("a"), d0.playIds)
        assertEquals(31_000L, d0.nextCheckAtMs)
        // 29.9 sn: henüz yok
        assertFalse(CallAlertPolicy.decide(30_900, listOf(c("a", 1_000)), d0.state).play)
        val d1 = CallAlertPolicy.decide(31_000, listOf(c("a", 1_000)), d0.state)
        assertTrue(d1.play)
        assertNull(d1.nextCheckAtMs)
        // sonrası: bir daha çalmaz
        for (t in listOf(36_000L, 61_000L, 600_000L)) {
            val d = CallAlertPolicy.decide(t, listOf(c("a", 1_000)), d1.state)
            assertFalse("t=$t", d.play)
            assertNull(d.nextCheckAtMs)
        }
    }

    @Test fun `onay veya iptal hatirlatmayi iptal eder`() {
        val d0 = CallAlertPolicy.decide(0, listOf(c("a", 0)), State())
        val gone = CallAlertPolicy.decide(31_000, emptyList(), d0.state)
        assertFalse(gone.play); assertNull(gone.nextCheckAtMs)
        assertTrue(gone.state.initialDone.isEmpty())
    }

    @Test fun `5 sn icinde 3 cagri tek ses`() {
        val a = CallAlertPolicy.decide(0, listOf(c("a", 0)), State())
        assertTrue(a.play)
        val b = CallAlertPolicy.decide(1_000, listOf(c("a", 0), c("b", 1_000)), a.state)
        assertFalse(b.play)
        val c3 = CallAlertPolicy.decide(2_000, listOf(c("a", 0), c("b", 1_000), c("c", 2_000)), b.state)
        assertFalse(c3.play)
        // pencere bittikten sonra da emilenler için ayrı açılış sesi çalmaz
        val later = CallAlertPolicy.decide(6_000, listOf(c("a", 0), c("b", 1_000), c("c", 2_000)), c3.state)
        assertFalse(later.play)
    }

    @Test fun `5 sn sonra gelen yeni cagri calar`() {
        val a = CallAlertPolicy.decide(0, listOf(c("a", 0)), State())
        val b = CallAlertPolicy.decide(5_000, listOf(c("a", 0), c("b", 5_000)), a.state)
        assertTrue(b.play); assertEquals(listOf("b"), b.playIds)
    }

    @Test fun `ayni anda 3 yeni cagri tek ses`() {
        val d = CallAlertPolicy.decide(0, listOf(c("a", 0), c("b", 0), c("c", 0)), State())
        assertTrue(d.play); assertEquals(3, d.playIds.size)
        assertEquals(setOf("a", "b", "c"), d.state.initialDone)
    }

    @Test fun `hatirlatmalar birlesir - her cagri en fazla bir kez`() {
        val calls = listOf(c("a", 0), c("b", 2_000), c("c", 4_000))
        var st = State()
        var plays = 0
        // 0: a çalar; 2 ve 4. sn: emilir.
        for (t in listOf(0L, 2_000L, 4_000L)) {
            val d = CallAlertPolicy.decide(t, calls.filter { it.firstSeenMs <= t }, st); st = d.state; if (d.play) plays++
        }
        assertEquals(1, plays)
        // 30 sn: a vadesi → ses; b (32), c (34) pencere içinde ertelenir
        val d30 = CallAlertPolicy.decide(30_000, calls, st); st = d30.state
        assertTrue(d30.play); assertEquals(listOf("a"), d30.playIds)
        assertEquals(32_000L, d30.nextCheckAtMs)
        val d32 = CallAlertPolicy.decide(32_000, calls, st); st = d32.state
        assertFalse(d32.play)                         // 2 sn < 5 sn kısma
        assertEquals(34_000L, d32.nextCheckAtMs)      // c'nin vadesi (hâlâ pencerede)
        val d34 = CallAlertPolicy.decide(34_000, calls, st); st = d34.state
        assertFalse(d34.play)
        assertEquals(35_000L, d34.nextCheckAtMs)      // pencere sonu
        val d35 = CallAlertPolicy.decide(35_000, calls, st); st = d35.state
        assertTrue(d35.play); assertEquals(listOf("b", "c"), d35.playIds)  // birleşik tek ses
        assertNull(d35.nextCheckAtMs)
        // sonra hiçbiri bir daha çalmaz
        assertFalse(CallAlertPolicy.decide(120_000, calls, st).play)
    }

    @Test fun `alertable olmayan cagri sessiz`() {
        val d = CallAlertPolicy.decide(0, listOf(c("old", 0, alertable = false)), State())
        assertFalse(d.play); assertNull(d.nextCheckAtMs)
        assertFalse(CallAlertPolicy.decide(60_000, listOf(c("old", 0, false)), d.state).play)
    }

    // ---- Koordinatör (iki kaynak, sahte saat/zamanlayıcı) ----
    private class FakeClock : StopScheduler {
        var now = 0L
        private class Job(val at: Long, val action: () -> Unit) { var cancelled = false }
        private val jobs = ArrayList<Job>()
        override fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
            val j = Job(now + delayMs, action); jobs.add(j); return { j.cancelled = true }
        }
        fun advanceTo(t: Long) {
            while (true) {
                val j = jobs.filter { !it.cancelled && it.at <= t }.minByOrNull { it.at } ?: break
                jobs.remove(j); now = j.at; j.action()
            }
            now = t
        }
    }

    private fun coordinator(clk: FakeClock, plays: MutableList<Pair<Long, String>>, nones: IntArray) =
        CallAlertCoordinator(clk::now, clk, { plays.add(clk.now to it) }, { nones[0]++ })

    private fun inp(id: String, tip: String = "garson") = CallAlertCoordinator.Input(id, tip, true)

    @Test fun `iki kaynak ayni cagriyi bildirse cift ses yok`() {
        val clk = FakeClock(); val plays = mutableListOf<Pair<Long, String>>(); val nones = IntArray(1)
        val co = coordinator(clk, plays, nones)
        co.update("fgs", listOf(inp("a")))
        co.update("app", listOf(inp("a")))
        assertEquals(1, plays.size)
        clk.advanceTo(30_000)
        assertEquals(2, plays.size)              // tek hatırlatma
        co.update("app", listOf(inp("a"))); co.update("fgs", listOf(inp("a")))
        clk.advanceTo(300_000)
        assertEquals(2, plays.size)              // bir daha yok
    }

    @Test fun `onay hatirlatmayi iptal eder ve bekleyen kalmayinca stop bildirilir`() {
        val clk = FakeClock(); val plays = mutableListOf<Pair<Long, String>>(); val nones = IntArray(1)
        val co = coordinator(clk, plays, nones)
        co.update("fgs", listOf(inp("a")))
        clk.advanceTo(10_000)
        co.update("fgs", emptyList()); co.update("app", emptyList())
        assertTrue(nones[0] >= 1)
        clk.advanceTo(100_000)
        assertEquals(1, plays.size)
    }

    @Test fun `koordinator 3 cagri 5 sn icinde tek ses, hatirlatmalar birlesik`() {
        val clk = FakeClock(); val plays = mutableListOf<Pair<Long, String>>(); val nones = IntArray(1)
        val co = coordinator(clk, plays, nones)
        co.update("fgs", listOf(inp("a")))
        clk.advanceTo(1_000); co.update("fgs", listOf(inp("a"), inp("b")))
        clk.advanceTo(2_000); co.update("fgs", listOf(inp("a"), inp("b"), inp("c")))
        assertEquals(listOf(0L to "garson"), plays)
        clk.advanceTo(200_000)
        // a@30, b(31)/c(32) pencere → 35'te tek ses
        assertEquals(listOf(0L, 30_000L, 35_000L), plays.map { it.first })
    }

    @Test fun `ozet bildirim metni`() {
        assertNull(CallSummary.format(emptyList()))
        assertEquals("Masa 2 — Yeni Sipariş" to "3 ürün", CallSummary.format(listOf(CallSummary.Item("Masa 2", "siparis", 3)))!!.let { it.title to it.body })
        assertEquals("Masa 2" to "Hesap istiyor", CallSummary.format(listOf(CallSummary.Item("Masa 2", "hesap")))!!.let { it.title to it.body })
        val t = CallSummary.format(listOf("Masa 2", "Masa 5", "Masa 7").map { CallSummary.Item(it, "garson") })!!
        assertEquals("3 bekleyen çağrı", t.title); assertEquals("Masa 2, Masa 5, Masa 7", t.body)
        val many = CallSummary.format((1..7).map { CallSummary.Item("Masa $it", "garson") })!!
        assertEquals("7 bekleyen çağrı", many.title); assertEquals("Masa 1, Masa 2, Masa 3, Masa 4 +3", many.body)
    }
}
