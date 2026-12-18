package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.example.ui.AdaptiveBranchTabRow
import com.example.ui.CappedNavFontScale
import com.example.ui.NavLabel
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * fontScale 2.0 (ve sınır değeri 1.3) altında:
 * - Alt gezinme: etiketler çubuğun dışına taşmaz, tek satırdır, genişlikte taşmaz; 1.3 üstünde
 *   yalnızca seçili etiket görünür, tüm öğelerin contentDescription'ı vardır.
 * - AdaptiveBranchTabRow (gerçek bileşen): etiketler kendi sekmesine sığar, kesilmez.
 *
 * Alt gezinme çubuğu WaiterMainScreen/ManagerMainScreen'deki yapıyla (CappedNavFontScale + NavLabel +
 * alwaysShowLabel) yeniden kurulur; ekranların kendisi ViewModel/Firebase istediği için çizilmez.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BottomNavFontScaleTest {

    @get:Rule val rule = createComposeRule()

    private val waiter = listOf("Çağrılar" to Icons.Default.Notifications, "Geçmiş" to Icons.Default.History,
        "Vardiyam" to Icons.Default.AccessTime, "Profilim" to Icons.Default.Person)
    private val manager = listOf("Bildirimler" to Icons.Default.Notifications, "Geçmiş" to Icons.Default.History,
        "Garsonlar" to Icons.Default.People, "Personel" to Icons.Default.Badge)

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        node.config.getOrElseNullable(SemanticsActions.GetTextLayoutResult) { null }!!.action!!.invoke(out)
        return out.single()
    }

    /** Kırpılmamış dikdörtgen (boundsInRoot ebeveyne göre kırpılır, taşmayı gizler). */
    private fun SemanticsNode.rect() =
        Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))

    private fun Rect.contains(o: Rect) =
        o.left >= left - 0.5f && o.right <= right + 0.5f && o.top >= top - 0.5f && o.bottom <= bottom + 0.5f

    private fun check(fontScale: Float, tabs: List<Pair<String, ImageVector>>) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = fontScale)) {
                MyApplicationTheme {
                    Column {
                        // Her öğe bir kez seçili olsun diye 4 çubuk.
                        for (sel in tabs.indices) {
                            CappedNavFontScale(tabs.map { it.first }) { onlySelected ->
                                NavigationBar(Modifier.testTag("nav_$sel")) {
                                    tabs.forEachIndexed { i, (label, icon) ->
                                        NavigationBarItem(
                                            selected = i == sel, onClick = {},
                                            icon = { Icon(icon, contentDescription = "$label#$sel") },
                                            label = { NavLabel(label, Modifier.testTag("nav_${sel}_label_$i")) },
                                            alwaysShowLabel = !onlySelected,
                                            modifier = Modifier.testTag("nav_${sel}_item_$i")
                                        )
                                    }
                                }
                            }
                        }
                        AdaptiveBranchTabRow(selectedTabIndex = 0, onTabSelected = {})
                    }
                }
            }
        }
        val hideUnselected = fontScale > 1.3f
        for (sel in tabs.indices) {
            val bar = rule.onNodeWithTag("nav_$sel").fetchSemanticsNode().rect()
            tabs.forEachIndexed { i, (label, _) ->
                rule.onNodeWithContentDescription("$label#$sel", useUnmergedTree = true).fetchSemanticsNode()
                val nodes = rule.onAllNodesWithTag("nav_${sel}_label_$i", useUnmergedTree = true).fetchSemanticsNodes()
                // 1.3 üstünde seçili olmayan etiket M3 tarafından görünmez çizilir (semantikte yine vardır);
                // görünürlüğü burada ölçülemez, sığma kontrolü yalnızca görünen etiket için yapılır.
                if (hideUnselected && i != sel) return@forEachIndexed
                val item = rule.onNodeWithTag("nav_${sel}_item_$i").fetchSemanticsNode().rect()
                val n = nodes.single()
                val r = layout(n)
                val textW = r.multiParagraph.intrinsics.maxIntrinsicWidth
                assertEquals("'$label' tek satır", 1, r.lineCount)
                val lab = n.rect()
                assertTrue("'$label' kutusuna sığmıyor: metin=$textW kutu=${lab.width}", textW <= lab.width + 0.5f)
                assertTrue("'$label' öğesinden taşıyor: $lab / $item", item.contains(lab))
                assertTrue("'$label' çubuk dışına taşıyor: $lab / $bar", bar.contains(lab))
            }
        }
        // Sekme satırı kaydırılabilir olabilir: ekran dışındaki sekmenin boundsInRoot'u kırpılır,
        // bu yüzden kırpılmamış boyut ve konum (size/positionInRoot) kullanılır.
        for (i in 0..3) {
            val tab = rule.onNodeWithTag("branch_tab_$i").fetchSemanticsNode()
            val n = rule.onNodeWithTag("branch_tab_label_$i", useUnmergedTree = true).fetchSemanticsNode()
            val r = layout(n)
            val textW = r.multiParagraph.intrinsics.maxIntrinsicWidth
            assertTrue("şube sekmesi $i metni sığmıyor: metin=$textW kutu=${n.size.width}", textW <= n.size.width + 0.5f)
            assertFalse("şube sekmesi $i yükseklikte taşıyor", r.didOverflowHeight)
            val tabRect = tab.rect()
            val labRect = n.rect()
            assertTrue("şube sekmesi $i etiketi sekmesinden taşıyor: $labRect / $tabRect", tabRect.contains(labRect))
        }
    }

    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi") fun garson_411_x2() = check(2f, waiter)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun garson_320_x2() = check(2f, waiter)
    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi") fun mudur_411_x2() = check(2f, manager)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun mudur_320_x2() = check(2f, manager)
    // Sınır: 1.3'te tüm etiketler görünür kalır; 320dp'de de sığmalı.
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun garson_320_x13() = check(1.3f, waiter)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun mudur_320_x13() = check(1.3f, manager)
}
