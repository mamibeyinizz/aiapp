package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.example.ui.BranchDetailTopBarActions
import com.example.ui.ManagerTopBarActions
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
 * Müdür ve admin (şube detayı) üst çubukları 1.3x ve 2.0x yazı ölçeğinde, 320dp genişlikte:
 * eylemler çubuk dışına taşmaz, dokunma alanı >=48dp, başlık eylemlerle çakışmaz;
 * müdür "⋮" menüsü 48dp öğeler içerir ve Çıkış en alttadır.
 * Ekranlar ViewModel istediği için çubuk, ekrandakiyle AYNI eylem bileşenleriyle kurulur.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopBarsFontScaleTest {

    @get:Rule val rule = createComposeRule()

    private fun SemanticsNode.rect() =
        Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))

    private fun Rect.contains(o: Rect) =
        o.left >= left - 0.5f && o.right <= right + 0.5f && o.top >= top - 0.5f && o.bottom <= bottom + 0.5f

    // TopAppBar başlık yuvası eylem alanına 4dp taşar (simge 40dp, dokunma alanı 48dp: görsel çakışma yok); tolerans bu kadar.
    private var density = 1f

    /** Dokunma sınırı (minimum dokunma hedefi genişlemesi dahil). */
    private fun touch(tag: String) = node(tag).touchBoundsInRoot

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()

    private fun setManager(fontScale: Float, ordersEnabled: Boolean) {
        rule.setContent {
            val d = LocalDensity.current
            density = d.density
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = fontScale)) {
                MyApplicationTheme {
                    Column {
                        TopAppBar(
                            modifier = Modifier.testTag("bar"),
                            title = { Text("Çağrı Geçmişi", Modifier.testTag("title"), style = MaterialTheme.typography.headlineMedium) },
                            actions = {
                                ManagerTopBarActions(
                                    ordersEnabled = ordersEnabled, unreadCount = 12,
                                    onAnnouncements = {}, onBoard = {}, onStations = {}, onMenu = {},
                                    onSettings = {}, onLocation = {}, onLogout = {}
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    private fun checkManager(fontScale: Float, ordersEnabled: Boolean) {
        setManager(fontScale, ordersEnabled)
        val bar = node("bar").rect()
        val fixed = buildList {
            add("manager_announcement_button")
            if (ordersEnabled) add("manager_board_button")
            add("manager_overflow_button")
        }
        val minPx = 48f * density - 0.5f
        val rects = fixed.map { tag ->
            val r = node(tag).rect()
            assertTrue("$tag çubuk dışına taşıyor: $r / $bar", bar.contains(r))
            val t = touch(tag)
            assertTrue("$tag <48dp: ${t.width}x${t.height}", t.width >= minPx && t.height >= minPx)
            r
        }
        // Sabit eylemler: Duyuru + (Pano) + ⋮ — Pano yalnız bayrak açıkken; kapalıyken yerinde hiçbir şey yok.
        assertEquals(if (ordersEnabled) 3 else 2, fixed.size)
        rule.onAllNodesWithTag("manager_board_button", useUnmergedTree = true).assertCountEquals(if (ordersEnabled) 1 else 0)
        // Menü kapalıyken menü öğeleri çizilmez.
        rule.onAllNodesWithTag("logout_button", useUnmergedTree = true).assertCountEquals(0)
        // Başlık eylemlerle çakışmaz ve çubuğun içinde kalır.
        val title = node("title").rect()
        assertTrue("başlık çubuk dışında: $title / $bar", bar.contains(title))
        val actionsLeft = rects.minOf { it.left }
        assertTrue("başlık eylemlerle çakışıyor: ${title.right} > $actionsLeft", title.right <= actionsLeft + 4f * density + 0.5f)

        // Menüyü aç: öğeler 48dp, Çıkış en altta ve ayırıcıdan sonra.
        rule.onNodeWithTag("manager_overflow_button").performClick()
        rule.waitForIdle()
        val ordered = buildList {
            if (ordersEnabled) { add("manager_stations_button"); add("manager_menu_button") }
            add("manager_report_button"); add("settings_button"); add("manager_location_button"); add("logout_button")
        }
        var prevTop = -1f
        for (tag in ordered) {
            val r = node(tag).rect()
            assertTrue("$tag menü öğesi <48dp: ${r.height}", r.height >= minPx)
            assertTrue("$tag sırası bozuk (üst=${r.top}, önceki=$prevTop)", r.top > prevTop)
            prevTop = r.top
        }
        if (!ordersEnabled) {
            rule.onAllNodesWithTag("manager_stations_button", useUnmergedTree = true).assertCountEquals(0)
            rule.onAllNodesWithTag("manager_menu_button", useUnmergedTree = true).assertCountEquals(0)
        }
    }

    private fun checkAdminBranchBar(fontScale: Float) {
        rule.setContent {
            val d = LocalDensity.current
            density = d.density
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = fontScale)) {
                MyApplicationTheme {
                    TopAppBar(
                        modifier = Modifier.testTag("bar"),
                        title = {
                            Column(Modifier.testTag("title")) {
                                Text("Karaköy Şubesi", style = MaterialTheme.typography.headlineMedium)
                                Text("karakoy-subesi", style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        actions = { BranchDetailTopBarActions(showMenuButton = true, onStations = {}, onMenu = {}) }
                    )
                }
            }
        }
        val bar = node("bar").rect()
        val minPx = 48f * density - 0.5f
        val a = node("branch_stations_button").rect()
        val b = node("branch_menu_button").rect()
        for ((tag, r) in listOf("branch_stations_button" to a, "branch_menu_button" to b)) {
            assertTrue("$tag çubuk dışına taşıyor: $r / $bar", bar.contains(r))
            val t = touch(tag)
            assertTrue("$tag <48dp: ${t.width}x${t.height}", t.width >= minPx && t.height >= minPx)
        }
        val title = node("title").rect()
        assertTrue("başlık eylemlerle çakışıyor: title=$title a=$a b=$b bar=$bar", title.right <= minOf(a.left, b.left) + 4f * density + 0.5f)
        // Eskiden iki metinli düğme başlığı sıkıştırıyordu: başlığa çubuğun en az %40'ı kalmalı.
        assertTrue("başlık sıkıştı: ${title.width} / ${bar.width}", title.width >= bar.width * 0.4f)
        assertFalse(title.width <= 0f)
    }

    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun mudur_320_x13_pano_acik() = checkManager(1.3f, true)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun mudur_320_x13_pano_kapali() = checkManager(1.3f, false)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun mudur_320_x2_pano_acik() = checkManager(2f, true)
    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi") fun mudur_411_x13_pano_acik() = checkManager(1.3f, true)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun admin_sube_detay_320_x13() = checkAdminBranchBar(1.3f)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun admin_sube_detay_320_x2() = checkAdminBranchBar(2f)
}
