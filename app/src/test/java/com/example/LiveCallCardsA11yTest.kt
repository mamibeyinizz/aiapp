package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.example.data.Call
import com.example.data.CallOrderItem
import com.example.ui.LiveCallCard
import com.example.ui.LiveCallGroupCard
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Timestamp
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
 * Canlı çağrı kartları: (1) her kart tek semantik birim, Onayla ayrı odaklanabilir buton;
 * (2) fontScale 2.0'da (320dp ve 411dp genişlik) kart/metin/düğmeler taşmaz, eylemler >= 48dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveCallCardsA11yTest {

    @get:Rule val rule = createComposeRule()

    private val t0 = 1_700_000_000_000L
    private val now = mutableLongStateOf(t0)

    private fun ts(agoMs: Long) = Timestamp((t0 - agoMs) / 1000, 0)

    private val hesap = Call(id = "h1", masaNo = "5", tip = "hesap", durum = "bekliyor", createdAt = ts(4 * 60_000L))
    private val siparis = Call(
        id = "s1", masaNo = "12", tip = "siparis", durum = "bekliyor", createdAt = ts(30_000L),
        items = listOf(
            CallOrderItem("Karışık Izgara Tabağı (büyük boy)", 2, notOrijinal = "Soğansız, acısız lütfen, ekmek ayrı gelsin"),
            CallOrderItem("Ayran", 3)
        )
    )
    private val g1 = Call(id = "g1", masaNo = "7", tip = "garson", durum = "bekliyor", createdAt = ts(90_000L))
    private val g2 = Call(id = "g2", masaNo = "7", tip = "hesap", durum = "bekliyor", createdAt = ts(10_000L))
    private val done = Call(id = "d1", masaNo = "3", tip = "garson", durum = "onaylandi", onaylayanAd = "Ayşe", createdAt = ts(60_000L))

    private fun content(fontScale: Float) = rule.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = fontScale)) {
            MyApplicationTheme {
                // Sınırsız yükseklik (kaydırılabilir): dar test ekranı çocukları sıkıştırıp ölçümü bozmasın.
                Column(Modifier.testTag("root").verticalScroll(rememberScrollState())) {
                    LiveCallCard(hesap, now, {}, {})
                    LiveCallCard(siparis, now, {}, {})
                    LiveCallGroupCard("7", listOf(g1, g2), now, {}, {})
                    LiveCallCard(done, now, {}, {})
                }
            }
        }
    }

    private fun SemanticsNode.rect() =
        Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))

    private fun Rect.contains(o: Rect) =
        o.left >= left - 0.5f && o.right <= right + 0.5f && o.top >= top - 0.5f && o.bottom <= bottom + 0.5f

    private fun desc(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }!!.joinToString(" | ")

    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
    fun kartTekSemantikBirimOnaylaAyriDugme() {
        content(1f)
        assertEquals("Masa 5, hesap isteği, 4 dakikadır bekliyor, acil", desc("call_card_h1"))
        assertTrue(desc("call_card_s1").startsWith("Masa 12, sipariş, 5 ürün, 1 dakikadan az süredir bekliyor"))
        // Grup: her çağrı kendi tek birimi (masa adı açıklamada)
        assertEquals("Masa 7, garson çağrısı, 1 dakikadır bekliyor, dikkat", desc("call_card_g1"))
        assertEquals("Masa 7, hesap isteği, 1 dakikadan az süredir bekliyor", desc("call_card_g2"))
        assertEquals("Masa 3, garson çağrısı, onaylandı", desc("call_card_d1"))
        // Onayla ayrı, tıklanabilir düğüm; kart düğümünün kendisi tıklanabilir değil (merge onu yutmaz)
        for (id in listOf("h1", "s1", "g1", "g2")) {
            rule.onNodeWithTag("approve_button_$id").assertHasClickAction()
            assertFalse("kart düğümü tıklanabilir olmamalı",
                rule.onNodeWithTag("call_card_$id").fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
        }
        rule.onNodeWithTag("cancel_button_s1").assertHasClickAction()
        // İşlenmiş kartta eylem düğmesi yok
        assertEquals(0, rule.onAllNodesWithTag("approve_button_d1").fetchSemanticsNodes().size)
    }

    private fun taşmaKontrol(fontScale: Float) {
        content(fontScale)
        val density = rule.onNodeWithTag("root").fetchSemanticsNode().layoutInfo.density
        val root = rule.onNodeWithTag("root").fetchSemanticsNode().rect()
        for (id in listOf("h1", "s1", "g1", "g2")) {
            val btn = rule.onNodeWithTag("approve_button_$id").fetchSemanticsNode()
            val r = btn.rect()
            assertTrue("Onayla($id) kök genişlik dışına taşıyor: $r / $root", root.contains(Rect(r.left, root.top, r.right, root.top + 1f)))
            assertTrue("Onayla($id) en az 48dp olmalı: ${r.height / density.density}dp", r.height >= 48f * density.density - 0.5f)
            // Metin kendi düğmesine sığar
            val label = rule.onAllNodesWithTag("approve_button_$id", useUnmergedTree = true).fetchSemanticsNodes().single()
            assertTrue(label.rect().width <= root.width + 0.5f)
        }
        val cancel = rule.onNodeWithTag("cancel_button_s1").fetchSemanticsNode().rect()
        assertTrue("İptal 48dp altı: ${cancel.height}", cancel.height >= 48f * density.density - 0.5f)
        // Kartlar kök genişliği içinde; tüm metinler yatayda taşmaz
        for (tag in listOf("call_card_h1", "call_card_s1", "call_card_g1", "call_card_g2", "call_card_d1")) {
            val card = rule.onNodeWithTag(tag).fetchSemanticsNode().rect()
            assertTrue("$tag kök genişliğini aşıyor: $card / $root", card.left >= root.left - 0.5f && card.right <= root.right + 0.5f)
        }
        val texts = rule.onAllNodesWithTag("root", useUnmergedTree = true).fetchSemanticsNodes().single()
        fun walk(n: SemanticsNode) {
            val getLayout = n.config.getOrElseNullable(SemanticsActions.GetTextLayoutResult) { null }
            if (getLayout != null) {
                val out = mutableListOf<TextLayoutResult>()
                getLayout.action!!.invoke(out)
                out.forEach {
                    val widest = (0 until it.lineCount).maxOfOrNull { i -> it.getLineRight(i) - it.getLineLeft(i) } ?: 0f
                    assertTrue("metin yatayda taşıyor: '${n.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString { t -> t.text }}' en geniş satır=$widest kutu=${n.size.width}", widest <= n.size.width + 0.5f)
                    assertTrue("metin kutusu kök dışında: ${n.rect()} / $root", root.contains(Rect(n.rect().left, root.top, n.rect().right, root.top + 1f)))
                }
            }
            n.children.forEach(::walk)
        }
        rule.onNodeWithTag("root", useUnmergedTree = true).fetchSemanticsNode().let(::walk)
        assertTrue(texts.size.width > 0)
    }

    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi") fun fontScale2_411() = taşmaKontrol(2f)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun fontScale2_320() = taşmaKontrol(2f)
    @Test @Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi") fun fontScale13_320() = taşmaKontrol(1.3f)
}
