package com.example

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Açılış çökmesi koruması: oturum açıkken init, tüm dinleyici alanlarını kullanır. init'ten sonra tanımlanan alan
 * o anda null olur (NullPointerException, uygulama açılır açılmaz kapanır).
 */
class AppViewModelInitOrderTest {
    @Test
    fun `init blogu tum alanlardan sonra gelir`() {
        val path = "src/main/java/com/example/viewmodel/AppViewModel.kt"
        val lines = listOf(File(path), File("app/$path")).first { it.isFile }.readLines()
        val start = lines.indexOfFirst { it.startsWith("class AppViewModel") }
        val end = (start + 1 until lines.size).first { lines[it] == "}" }
        val body = lines.subList(start, end)
        val inits = body.indices.filter { body[it].startsWith("    init {") }
        assertEquals("tek init bloğu olmalı", 1, inits.size)
        val property = Regex("""^    (?:@\S+ )*(?:(?:private|internal|protected|public|override|lateinit) )*(?:val|var) \w+""")
        assertTrue("alan deseni eşleşmiyor", body.count { property.containsMatchIn(it) } > 40)
        val late = body.drop(inits.single()).filter { property.containsMatchIn(it) }
        assertTrue("init'ten sonra tanımlı alan: $late", late.isEmpty())
    }
}
