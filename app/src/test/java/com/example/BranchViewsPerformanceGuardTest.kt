package com.example

import com.example.utils.BoardClock
import com.example.utils.TableSummaries
import com.example.data.Ticket
import com.google.firebase.Timestamp
import java.io.File
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Komi / masa / müdür panosu (BranchViews): saniyelik döngü yok, paylaşılan dakika saati, saat yalnızca
 * kart düzeyinde (veya derivedStateOf içinde) okunur. StationBoardPerformanceGuardTest ile aynı yaklaşım.
 */
class BranchViewsPerformanceGuardTest {
    private val ui = File("src/main/java/com/example/ui")
    private val src = File(ui, "screens/BranchViews.kt").readText()
    private val clock = File(ui, "components/BoardClock.kt").readText()

    @Test fun saniyelikDonguYok() {
        assertFalse("BranchViews.kt kendi 1 sn döngüsünü kurmamalı", Regex("""delay\(\s*1000""").containsMatchIn(src))
        assertFalse("rememberNow kaldırıldı", src.contains("rememberNow"))
        assertFalse("ekran düzeyinde `var now by` yok", Regex("""var\s+now\s+by""").containsMatchIn(src))
        assertFalse("BranchViews.kt `now` değerini kendisi güncellememeli",
            Regex("""\bnow(\.longValue|\.value)?\s*=[^=]""").containsMatchIn(src.replace(Regex("""val\s+now\s*="""), "")))
        assertEquals("üç ekran da paylaşılan dakika saatini kullanır", 3, Regex("""rememberMinuteClock\(\)""").findAll(src).count())
        assertFalse("now / 5000 kovası ile ekran düzeyinde yeniden hesap yok", src.contains("now / 5000"))
    }

    @Test fun dakikaSaatiAyriDonguKurmaz() {
        assertEquals("BoardClock.kt'de tam 1 zamanlayıcı döngüsü", 1, Regex("""while\s*\(\s*true\s*\)""").findAll(clock).count())
        assertTrue(clock.contains("fun rememberMinuteClock(): State<Long> = rememberBoardClock(null)"))
        assertEquals("dakika saati her zaman yavaş aralık", BoardClock.SLOW_MS, BoardClock.nextDelayMs(null, 123_456L))
    }

    @Test fun saatYalnizcaKartDuzeyindeOkunur() {
        for (sig in listOf("fun DeliverTicketCard(", "fun LazyListScope.tableItems(", "fun PendingQrCard(", "fun OldestWaitText(")) {
            val start = src.indexOf(sig)
            assertTrue("$sig bulunamadı", start >= 0)
            val header = src.substring(start, src.indexOf(")", src.indexOf("now:", start)))
            assertTrue("$sig now: State<Long> almalı", header.contains("now: State<Long>"))
        }
        // Ekran gövdelerinde now.value yalnızca derivedStateOf içinde okunabilir.
        for (screen in listOf("fun KomiScreen(", "fun TablesView(", "fun ManagerBoardScreen(")) {
            val start = src.indexOf(screen)
            val end = src.indexOf("\n}\n", start)
            val body = src.substring(start, end)
            for (m in Regex("""now\.value""").findAll(body)) {
                val ctx = body.substring(maxOf(0, m.range.first - 120), m.range.first)
                assertTrue("$screen: now.value yalnızca derivedStateOf içinde: ...$ctx", ctx.contains("derivedStateOf"))
            }
        }
    }

    @Test fun masaOzetiEnEskiOlusturmaAniniTasir() {
        val created = 1_000_000L
        val t = Ticket(id = "t1", masaAd = "Masa 1", durum = "yeni", createdAt = Timestamp(Date(created)))
        val s = TableSummaries.build(listOf(t), created + 120_000L).single()
        assertEquals(created, s.oldestCreatedMs)
        assertEquals(120_000L, s.oldestWaitMs)
    }
}
