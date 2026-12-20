package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * UX denetimi korumaları (kaynak taraması): AA altı metin renkleri, küçük dokunma alanları, ham hata metni,
 * onaysız geri alınamaz işlemler, klavye ayarı olmayan şifre alanları.
 */
class UxAuditGuardTest {
    private fun root(name: String): File =
        listOf(File("src/main/java/com/example/$name"), File("app/src/main/java/com/example/$name")).first { it.isDirectory }

    private fun ktFiles(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test fun `metin rengi olarak ham StatusRed ve StatusGreen kullanilmaz`() {
        val bad = Regex("""(?<![A-Za-z])color = (if \([^)]*\) )?(StatusRed|StatusGreen|ErrorColor)(?![A-Za-z.])""")
        val v = ktFiles(root("ui")).flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> bad.containsMatchIn(l) && !l.trim().startsWith("//") }
                .map { (i, l) -> "${f.name}:${i + 1}: ${l.trim()}" }
        }
        assertTrue("AA altı: StatusRedText/StatusGreenText kullanın:\n" + v.joinToString("\n"), v.isEmpty())
    }

    @Test fun `IconButton 48dp altina kuculmez`() {
        val v = ktFiles(root("ui")).flatMap { f ->
            val lines = f.readLines()
            lines.indices.filter { lines[it].contains("IconButton(") }.mapNotNull { i ->
                val block = lines.subList(i, minOf(i + 12, lines.size)).joinToString("\n")
                val m = Regex("""modifier = Modifier\.size\((\d+)\.dp\)""").find(block)
                if (m != null && m.groupValues[1].toInt() < 48) "${f.name}:${i + 1}: size(${m.groupValues[1]}.dp)" else null
            }
        }
        assertTrue("IconButton <48dp:\n" + v.joinToString("\n"), v.isEmpty())
    }

    @Test fun `istisna metni kullaniciya ham gosterilmez`() {
        val v = ktFiles(root("viewmodel")).flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> l.contains("localizedMessage") && !l.contains("Timber", true) }
                .map { (i, l) -> "${f.name}:${i + 1}: ${l.trim()}" }
        }
        assertTrue("localizedMessage kullanıcıya gösterilmesin (ErrorUtils.parseError):\n" + v.joinToString("\n"), v.isEmpty())
    }

    @Test fun `pasife alma ve silme onay ister`() {
        val src = File(root("ui"), "screens/BranchDetailScreen.kt").readText()
        // Doğrudan çağrılar yalnızca bir onay lambda'sı (apply/PendingConfirm) içinde olabilir.
        fun guarded(call: String): Boolean {
            val i = src.indexOf(call); if (i < 0) return false
            return src.substring(maxOf(0, i - 700), i).contains("PendingConfirm(") || src.substring(maxOf(0, i - 300), i).contains("val apply")
        }
        assertTrue("deleteAnnouncement onaysız", guarded("viewModel.deleteAnnouncement("))
        assertTrue("updateBranchActiveStatus onaysız", guarded("viewModel.updateBranchActiveStatus("))
        assertTrue("updateUserActiveStatus onaysız", guarded("viewModel.updateUserActiveStatus("))
        val bill = File(root("ui"), "screens/BillScreen.kt").readText()
        assertTrue("Ödendi onaysız", bill.contains("onClick = onPay") .not() || bill.contains("confirmPay = true"))
        assertTrue("Ödendi onay diyaloğu yok", bill.contains("ConfirmActionDialog("))
    }

    @Test fun `sifre alanlari gizli ve gosterilebilir`() {
        val v = ktFiles(root("ui")).flatMap { f ->
            val lines = f.readLines()
            lines.indices.filter { Regex("""label = \{ Text\("(Yeni )?Şifre( Tekrar)?"\)""").containsMatchIn(lines[it]) }.mapNotNull { i ->
                val block = lines.subList(i, minOf(i + 40, lines.size)).joinToString("\n")
                if (!block.contains("PasswordVisualTransformation") || !block.contains("KeyboardType.Password")) "${f.name}:${i + 1}" else null
            }
        }
        assertTrue("Şifre alanı gizli + klavye tipi ayarlı olmalı:\n" + v.joinToString("\n"), v.isEmpty())
    }

    @Test fun `Switch etiketli toggleable satirinda veya contentDescription ile`() {
        val v = ktFiles(root("ui")).flatMap { f ->
            val lines = f.readLines()
            lines.indices.filter { Regex("""(^|[^A-Za-z.])Switch\(""").containsMatchIn(lines[it]) && !lines[it].trim().startsWith("//") }.mapNotNull { i ->
                val block = lines.subList(i, minOf(i + 10, lines.size)).joinToString("\n")
                val ok = block.contains("onCheckedChange = null") || block.contains("contentDescription")
                if (!ok) "${f.name}:${i + 1}" else null
            }
        }
        assertTrue("Switch'in erişilebilir adı yok (toggleable satırı + onCheckedChange=null ya da contentDescription):\n" + v.joinToString("\n"), v.isEmpty())
        val detail = File(root("ui"), "screens/BranchDetailScreen.kt").readLines()
        val toggles = detail.indices.filter { Regex("""\.toggleable\(|\.labeledSwitch\(|ActiveSwitchRow\(""").containsMatchIn(detail[it]) }
        assertTrue("BranchDetailScreen'de 3 toggleable/labeledSwitch/ActiveSwitchRow anahtar satırı bekleniyor (bulunan: ${toggles.size})", toggles.size >= 3)
        // Ortak yardımcılar (labeledSwitch / ActiveSwitchRow) Role.Switch + ad + durumu kendisi kurar; ham toggleable satırı inline kontrol edilir
        toggles.filter { detail[it].contains(".toggleable(") }.forEach { i ->
            val block = detail.subList(i, minOf(i + 14, detail.size)).joinToString("\n")
            assertTrue("toggleable satırında Role.Switch + ad içeren contentDescription olmalı (satır ${i + 1})",
                block.contains("Role.Switch") && block.contains("contentDescription = \"\${"))
        }
    }

    @Test fun `menu ekraninda hata varken bos menu metni gosterilmez`() {
        val src = File(root("ui"), "screens/OrdersScreens.kt").readText()
        assertTrue("MenuScreen hata/yeniden dene ayrımı yok", src.contains("menuError") && src.contains("menu_retry"))
        assertTrue("StationMenuPanel hata/yeniden dene ayrımı yok", src.contains("panelError") && src.contains("station_menu_retry"))
    }

    @Test fun `yaricap girdisi dogrulanir`() {
        assertTrue(com.example.ui.radiusProblem("") != null)
        assertTrue(com.example.ui.radiusProblem("0") != null)
        assertTrue(com.example.ui.radiusProblem("19") != null)
        assertTrue(com.example.ui.radiusProblem("20") == null)
        assertTrue(com.example.ui.radiusProblem("150") == null)
        assertTrue(com.example.ui.radiusProblem("5000") == null)
        assertTrue(com.example.ui.radiusProblem("5001") != null)
    }

    @Test fun `haritada nokta secilmeden konum onaylanmaz`() {
        val src = File(root("ui"), "LocationComponents.kt").readText()
        assertTrue("pointChosen olmadan onay açık", src.contains("enabled = pointChosen"))
    }
}
