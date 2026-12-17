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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.example.ui.AdaptiveBranchTabRow
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ölçüm testi: alt gezinme etiketlerinin fontScale = 2.0'da kesilip kesilmediğini raporlar.
 * WaiterMainScreen/ManagerMainScreen'deki NavigationBar yapısını (aynı etiketler, aynı stil) yeniden kurar;
 * ekranların kendisi ViewModel/Firebase gerektirdiği için doğrudan çizilmez.
 * Bulguları stdout'a yazar, başarısız olmaz (karar kullanıcıda).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BottomNavFontScaleTest {

    @get:Rule val rule = createComposeRule()

    private val waiter = listOf("Çağrılar" to Icons.Default.Notifications, "Geçmiş" to Icons.Default.History,
        "Vardiyam" to Icons.Default.AccessTime, "Profilim" to Icons.Default.Person)
    private val manager = listOf("Bildirimler" to Icons.Default.Notifications, "Geçmiş" to Icons.Default.History,
        "Garsonlar" to Icons.Default.People, "Personel" to Icons.Default.Badge)

    private fun measure(name: String, tabs: List<Pair<String, ImageVector>>) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 2f)) {
                MyApplicationTheme {
                    Column {
                        NavigationBar(Modifier.testTag("nav")) {
                            tabs.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = i == 0, onClick = {},
                                    icon = { Icon(icon, null) },
                                    label = { Text(label, style = MaterialTheme.typography.bodySmall) }
                                )
                            }
                        }
                        AdaptiveBranchTabRow(selectedTabIndex = 0, onTabSelected = {}, modifier = Modifier.testTag("branchTabs"))
                    }
                }
            }
        }
        val nav = rule.onNodeWithTag("nav").fetchSemanticsNode().boundsInRoot
        val labels = tabs.map { it.first } + listOf("Kullanıcılar", "Personel", "Duyurular", "Şube")
        for ((idx, label) in labels.withIndex()) {
            val container = if (idx < tabs.size) "NavigationBar" else "AdaptiveBranchTabRow"
            val node = runCatching { rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode() }.getOrNull()
                ?: runCatching { rule.onAllNodesWithTextFirst(label) }.getOrNull()
            if (node == null) { println("FONTSCALE2 $name $container '$label': düğüm yok"); continue }
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrElseNullable(SemanticsActions.GetTextLayoutResult) { null }?.action?.invoke(results)
            val r = results.firstOrNull()
            val b = node.boundsInRoot
            val clippedByNav = container == "NavigationBar" && b.bottom > nav.bottom + 0.5f
            println("FONTSCALE2 $name $container '$label': satır=${r?.lineCount} genişlikTaşma=${r?.didOverflowWidth} " +
                "yükseklikTaşma=${r?.didOverflowHeight} görselTaşma=${r?.hasVisualOverflow} " +
                "metinAlt=${b.bottom} navAlt=${nav.bottom} navDışı=$clippedByNav")
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextFirst(t: String) =
        onAllNodes(androidx.compose.ui.test.hasText(t), useUnmergedTree = true).fetchSemanticsNodes().first()

    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
    fun garson_genis() = measure("garson-411dp", waiter)

    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi")
    fun garson_dar() = measure("garson-320dp", waiter)

    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
    fun mudur_genis() = measure("mudur-411dp", manager)

    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi")
    fun mudur_dar() = measure("mudur-320dp", manager)
}
