package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Canlı çağrı kartlarında kart başına zamanlayıcı/animasyon olmamalı; liste key'li olmalı. */
class LiveCallsPerformanceGuardTest {
    private val root = File("src/main/java/com/example/ui")
    private val cards = File(root, "components/LiveCallCards.kt")
    private val tab = File(root, "screens/NotificationsTab.kt")

    @Test fun kartlardaZamanlayiciVeSonsuzAnimasyonYok() {
        val bad = Regex("""\b(LaunchedEffect|rememberInfiniteTransition|produceState|delay\()""")
        val hits = cards.readLines().withIndex().filter { bad.containsMatchIn(it.value) && !it.value.trim().startsWith("//") }
            .map { "${cards.name}:${it.index + 1}: ${it.value.trim()}" }
        assertTrue("Kart başına zamanlayıcı/animasyon bulundu:\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test fun tekZamanlayiciVeKeyliListe() {
        val src = tab.readText()
        val loops = Regex("""while\s*\(\s*true\s*\)""").findAll(src).count()
        assertTrue("NotificationsTab'da tam 1 zamanlayıcı döngüsü olmalı (bulunan: $loops)", loops == 1)
        assertTrue("LazyColumn items key = { it.key } kullanmalı", src.contains("items(liveItems, key = { it.key })"))
    }
}
