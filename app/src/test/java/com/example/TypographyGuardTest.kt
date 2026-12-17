package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tipografi koruması: Type.kt ve AnalyticsTab.kt (bilinçli istisna, erişilemez ekran) dışında
 * kaynak ağacında sabit fontSize / FontWeight / fontFamily bulunursa kırmızı olur (dosya:satır yazar).
 */
class TypographyGuardTest {
    private val exempt = setOf("Type.kt", "AnalyticsTab.kt")
    private val patterns = listOf(
        Regex("""\bfontSize\s*="""),
        Regex("""\bFontWeight\."""),
        Regex("""\bfontFamily\s*="""),
    )

    /** Test sınıfı yolundan bağımsız: modül köküne (app/) göre kaynak dizini. */
    private fun sourceRoot(): File =
        listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }

    internal fun violations(root: File = sourceRoot()): List<String> =
        root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in exempt }.flatMap { f ->
            f.readLines().withIndex().filter { (_, line) -> patterns.any { it.containsMatchIn(line) } }
                .map { (i, line) -> "${f.path}:${i + 1}: ${line.trim()}" }
        }.toList()

    @Test fun sabitTipografiYok() {
        val v = violations()
        assertTrue("Sabit tipografi bulundu (tema rolü kullanın: MaterialTheme.typography.X):\n" + v.joinToString("\n"), v.isEmpty())
    }

    @Test fun korumaGercektenYakalar() {
        val tmp = createTempDir("guard")
        try {
            File(tmp, "Ihlal.kt").writeText("val a = Text(\"x\", fontSize = 14.sp)\nval b = FontWeight.Bold\nval c = TextStyle(fontFamily = X)\n")
            File(tmp, "AnalyticsTab.kt").writeText("fontSize = 12.sp\n")
            val v = violations(tmp)
            assertTrue("3 ihlal bekleniyordu: $v", v.size == 3 && v.all { it.contains("Ihlal.kt:") })
        } finally { tmp.deleteRecursively() }
    }

    @Test fun silinmisRollerKullanilmiyor() {
        val removed = Regex("""typography\.(displayLarge|displayMedium|displaySmall|headlineLarge|titleSmall)\b""")
        val v = sourceRoot().walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "AnalyticsTab.kt" }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> removed.containsMatchIn(l) }.map { (i, l) -> "${f.path}:${i + 1}: ${l.trim()}" }
        }.toList()
        assertTrue("Silinmiş (Inter olmayan) rol kullanılıyor:\n" + v.joinToString("\n"), v.isEmpty())
    }
}
