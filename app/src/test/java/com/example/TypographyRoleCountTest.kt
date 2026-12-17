package com.example

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ekran/diyalog başına kullanılan DISTINCT tipografi rolü sayısı <= 5 (AnalyticsTab.kt hariç).
 * Birim: üst düzey @Composable fonksiyon; fonksiyon içindeki AlertDialog/Dialog/DatePickerDialog çağrısı ayrı birimdir
 * (rolleri ana birime sayılmaz). Hata mesajı dosya:satır + birim + roller verir.
 */
class TypographyRoleCountTest {
    companion object {
        const val MAX_ROLES = 5
        private val ROOT = File("src/main/java")
        private val EXCLUDED = setOf("AnalyticsTab.kt", "Type.kt")

        data class Unit(val file: String, val line: Int, val name: String, val roles: Set<String>)

        /** s[open] bir '(' veya '{' ise eşini döndürür (string literal'lerini atlar). */
        fun matching(s: String, open: Int): Int {
            val op = s[open]; val cl = if (op == '(') ')' else '}'
            var d = 0; var i = open
            while (i < s.length) {
                val c = s[i]
                if (c == '"') { i++; while (i < s.length && s[i] != '"') { if (s[i] == '\\') i++; i++ } }
                else if (c == op) d++
                else if (c == cl) { d--; if (d == 0) return i }
                i++
            }
            return s.length
        }

        private val ROLE = Regex("""typography\.(\w+)""")
        private val FUN = Regex("""(?m)^(?:private |internal )?fun (\w+)\(""")
        private val DIALOG = Regex("""\b(AlertDialog|Dialog|DatePickerDialog)\(""")

        fun units(root: File = ROOT): List<Unit> {
            val out = ArrayList<Unit>()
            root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in EXCLUDED }.sortedBy { it.path }.forEach { f ->
                val s = f.readText()
                fun lineOf(i: Int) = s.substring(0, i).count { it == '\n' } + 1
                val starts = FUN.findAll(s).filter { s.substring(maxOf(0, it.range.first - 60), it.range.first).contains("@Composable") }.toList()
                starts.forEachIndexed { idx, m ->
                    val a = m.range.first
                    val b = if (idx + 1 < starts.size) starts[idx + 1].range.first else s.length
                    val body = s.substring(a, b)
                    val dialogs = DIALOG.findAll(body).map { d -> d.range.first to matching(body, d.range.last) }.toList()
                    fun roles(from: Int, to: Int, skip: List<Pair<Int, Int>>) = ROLE.findAll(body.substring(from, to.coerceAtMost(body.length)))
                        .filter { r -> val p = from + r.range.first; skip.none { p >= it.first && p <= it.second } }
                        .map { it.groupValues[1] }.toSet()
                    out += Unit(f.name, lineOf(a), m.groupValues[1], roles(0, body.length, dialogs))
                    dialogs.forEach { (x, y) -> out += Unit(f.name, lineOf(a + x), m.groupValues[1] + "/dialog", roles(x, y + 1, emptyList())) }
                }
            }
            return out
        }
    }

    @Test fun hicbirEkranVeDiyalogBesRoluAsmiyor() {
        val all = units()
        assertTrue("Birim bulunamadı (tarama bozuk?)", all.size > 50)
        val bad = all.filter { it.roles.size > MAX_ROLES }
            .joinToString("\n") { "${it.file}:${it.line} ${it.name} -> ${it.roles.size} rol: ${it.roles.sorted().joinToString(",")}" }
        assertEquals("5'ten fazla tipografi rolü kullanan birimler:\n$bad", "", bad)
    }

    @Test fun taramaIhlaliYakalar() {
        val tmp = createTempDir()
        try {
            File(tmp, "Demo.kt").writeText(
                """
                @Composable
                fun Demo() {
                    Text("a", style = MaterialTheme.typography.headlineMedium)
                    Text("b", style = MaterialTheme.typography.titleMedium)
                    Text("c", style = MaterialTheme.typography.bodyLarge)
                    Text("d", style = MaterialTheme.typography.bodySmall)
                    Text("e", style = MaterialTheme.typography.labelMedium)
                    Text("f", style = MaterialTheme.typography.labelLarge)
                    AlertDialog(onDismissRequest = {}, title = { Text("x", style = MaterialTheme.typography.bodyMedium) })
                }
                """.trimIndent()
            )
            val u = units(tmp)
            assertEquals(6, u.first { it.name == "Demo" }.roles.size)          // ihlal yakalanır
            assertEquals(setOf("bodyMedium"), u.first { it.name == "Demo/dialog" }.roles) // diyalog ayrı birim
        } finally { tmp.deleteRecursively() }
    }
}
