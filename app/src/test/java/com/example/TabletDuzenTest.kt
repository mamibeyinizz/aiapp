package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.example.ui.components.KartIzgarasi
import com.example.ui.components.okunurGenislik
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tablet/yatay düzen: çağrı kartları sütunlanır, diğer ekranlar okunur genişlikte ortalanır; dönüşte durum kaybolmaz. */
@RunWith(RobolectricTestRunner::class)
class TabletDuzenTest {
    @get:Rule val rule = createComposeRule()

    private fun kartlar(): List<DpRect> {
        rule.setContent {
            KartIzgarasi(Modifier.fillMaxSize()) {
                items(listOf(0, 1, 2), key = { it }) { Box(Modifier.height(100.dp).testTag("k$it")) { Box(Modifier.fillMaxSize()) } }
            }
        }
        return (0..2).map { rule.onNodeWithTag("k$it").getUnclippedBoundsInRoot() }
    }

    private fun genislik(): DpRect {
        rule.setContent { Box(Modifier.fillMaxSize()) { Box(Modifier.okunurGenislik().height(50.dp).testTag("g")) } }
        return rule.onNodeWithTag("g").getUnclippedBoundsInRoot()
    }

    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-mdpi") fun dar_telefonda_tek_sutun() {
        val k = kartlar()
        assertTrue("alt alta", k[0].left == k[1].left && k[1].top > k[0].top)
        assertEquals(320f, (k[0].right - k[0].left).value, 1f)
    }

    @Test @Config(sdk = [36], qualifiers = "w800dp-h1280dp-mdpi") fun dikey_tablette_iki_sutun_sira_soldan_saga() {
        val k = kartlar()
        assertTrue("yan yana", k[0].top == k[1].top && k[1].left > k[0].left)
        assertTrue("üçüncü ikinci satırda", k[2].top > k[0].top)
    }

    @Test @Config(sdk = [36], qualifiers = "w1280dp-h800dp-mdpi") fun yatay_tablette_uc_sutun() {
        val k = kartlar()
        assertTrue(k[0].top == k[1].top && k[1].top == k[2].top)
    }

    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-mdpi") fun telefonda_tam_genislik() {
        val g = genislik()
        assertEquals(411f, (g.right - g.left).value, 1f)
    }

    @Test @Config(sdk = [36], qualifiers = "w1280dp-h800dp-mdpi") fun tablette_en_cok_720_ve_ortali() {
        val g = genislik()
        assertEquals(720f, (g.right - g.left).value, 1f)
        assertEquals(280f, g.left.value, 1f)
    }

    /** Ekran dönünce activity yeniden kurulmaz (açık sekme, yazılan metin, sepet, açık pencere korunur). */
    @Test @Config(sdk = [36]) fun donuste_activity_yeniden_kurulmaz() {
        val m = File("src/main/AndroidManifest.xml").readText()
        val c = Regex("android:configChanges=\"([^\"]+)\"").find(m)?.groupValues?.get(1)?.split("|").orEmpty()
        assertTrue("eksik: $c", c.containsAll(listOf("orientation", "screenSize", "smallestScreenSize", "screenLayout")))
    }
}
