package com.example

import com.example.utils.BoardClock
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * İstasyon panosu: ekran geneli 1 sn yeniden çizim yok; zaman yalnızca kart düzeyinde okunur.
 * (LiveCallsPerformanceGuardTest ile aynı kaynak-tarama yaklaşımı.)
 */
class StationBoardPerformanceGuardTest {
    private val ui = File("src/main/java/com/example/ui")
    private val board = File(ui, "screens/StationBoard.kt").readText()
    private val clock = File(ui, "components/BoardClock.kt").readText()

    @Test fun ekranSeviyesindeSaniyelikDonguYok() {
        assertFalse("StationBoard.kt kendi 1 sn döngüsünü kurmamalı", Regex("""delay\(\s*1000""").containsMatchIn(board))
        assertFalse("StationBoard.kt ekran düzeyinde `now` değerini kendisi güncellememeli",
            Regex("""\bnow(\.longValue|\.value)?\s*=[^=]""").containsMatchIn(board.replace(Regex("""val\s+now\s*="""), "")))
        assertFalse("`var now by remember` ekran genelinde yeniden çizim doğurur", Regex("""var\s+now\s+by""").containsMatchIn(board))
        assertTrue("paylaşılan saat kullanılmalı", board.contains("rememberBoardClock("))
    }

    @Test fun tekZamanlayiciDongusu() {
        val loops = Regex("""while\s*\(\s*true\s*\)""").findAll(clock).count()
        assertEquals("BoardClock.kt'de tam 1 zamanlayıcı döngüsü olmalı", 1, loops)
        assertTrue(clock.contains("BoardClock.nextDelayMs("))
    }

    @Test fun saatYalnizcaKartDuzeyindeOkunur() {
        // Liste/sütun imzaları State<Long> taşır (değer değil): okuma kartta olur.
        for (sig in listOf("fun BoardColumn(", "fun TicketList(", "fun StationTicketCard(")) {
            val start = board.indexOf(sig)
            assertTrue("$sig bulunamadı", start >= 0)
            val header = board.substring(start, board.indexOf(")", board.indexOf("now:", start)))
            assertTrue("$sig now: State<Long> almalı", header.contains("now: State<Long>"))
        }
        val cardStart = board.indexOf("fun StationTicketCard(")
        val beforeCard = board.substring(0, cardStart)
        // Kart öncesinde `now.value` yalnızca derivedStateOf içinde (içerik değişmedikçe liste yeniden çizilmez) geçebilir.
        for (m in Regex("""now\.value""").findAll(beforeCard)) {
            val ctx = beforeCard.substring(maxOf(0, m.range.first - 200), m.range.first)
            assertTrue("kart öncesinde now.value yalnızca derivedStateOf içinde okunabilir: ...$ctx", ctx.contains("derivedStateOf"))
        }
        assertTrue("kartta now.value okunmalı", board.substring(cardStart).contains("now.value"))
    }

    @Test fun aralikPolitikasi() {
        val now = 1_000_000L
        assertEquals(BoardClock.FAST_MS, BoardClock.nextDelayMs(now - 5_000, now))
        assertEquals(BoardClock.FAST_MS, BoardClock.nextDelayMs(now - 59_999, now))
        assertEquals(BoardClock.SLOW_MS, BoardClock.nextDelayMs(now - 60_000, now))
        assertEquals(BoardClock.SLOW_MS, BoardClock.nextDelayMs(now - 600_000, now))
        assertEquals("fiş yoksa yavaş", BoardClock.SLOW_MS, BoardClock.nextDelayMs(null, now))
    }
}
