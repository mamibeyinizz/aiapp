package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import com.example.ui.FilterButtonRow
import com.example.ui.FilterTabButton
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

/** Filtre düğmesi: içeriğe göre genişlik, iç boşluk ≥12dp, ✓–metin 6dp, %200 yazıda metin kesilmez. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class FilterTabButtonTest {
    @get:Rule val rule = createComposeRule()
    private var density = 1f

    private fun show(fontScale: Float) = rule.setContent {
        val d = LocalDensity.current
        density = d.density
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = fontScale)) {
            MyApplicationTheme {
                FilterButtonRow {
                    FilterTabButton("Tümü (12)", true, {}, "f_all")
                    FilterTabButton("Okunmamış (3)", false, {}, "f_unread")
                    FilterTabButton("Bu Hafta", false, {}, "f_week")
                    FilterTabButton("Tarih Seç", false, {}, "f_custom")
                }
            }
        }
    }

    private fun w(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().size.width / density

    @Test fun genislikIcerigeGore_ayniDegil() {
        show(1f); rule.waitForIdle()
        assertTrue("Tümü (12) ile Okunmamış (3) aynı genişlikte olmamalı", w("f_all") != w("f_unread"))
        assertTrue(w("f_week") < w("f_unread"))
    }

    @Test fun icBosluk12dpVeCheckMetinAraligi6dp() {
        show(1f); rule.waitForIdle()
        val btn = rule.onNodeWithTag("f_all").fetchSemanticsNode().boundsInRoot
        val chk = rule.onNodeWithTag("selected_check_icon", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("sol iç boşluk ${(chk.left - btn.left) / density}dp", (chk.left - btn.left) / density >= 11.99f)
        val textNode = rule.onNode(androidx.compose.ui.test.hasText("Tümü (12)"), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(6f, (textNode.boundsInRoot.left - chk.right) / density, 0.6f)
        assertTrue("sağ iç boşluk", (btn.right - textNode.boundsInRoot.right) / density >= 11.99f)
    }

    @Test fun yuzdeIkiYuzYaziOlcegindeMetinKesilmez() {
        show(2f); rule.waitForIdle()
        for (tag in listOf("Tümü (12)", "Okunmamış (3)", "Bu Hafta", "Tarih Seç")) {
            val textNode = rule.onNode(androidx.compose.ui.test.hasText(tag), useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            textNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val r = results.first()
            val widest = (0 until r.lineCount).maxOf { r.getLineRight(it) - r.getLineLeft(it) }
            assertTrue("$tag metni kesiliyor: en geniş satır=$widest kutu=${r.size.width}", widest <= r.size.width + 0.5f)
            assertFalse("$tag üç nokta", r.isLineEllipsized(0))
            assertEquals("$tag tek satır", 1, r.lineCount)
        }
    }
}
