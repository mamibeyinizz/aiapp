package com.example

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.example.ui.PairingCodeDialog
import com.example.ui.RotateSiteKeyDialog
import com.example.ui.SitePairingCardContent
import com.example.ui.theme.MyApplicationTheme
import com.example.utils.SitePairing
import com.example.utils.SitePairing.CodeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B2 "Web sitesi" kartı ve diyalogları: 48dp, etiket, TalkBack (karakter karakter kod, dakikalık duyuru), durumlar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SitePairingUiTest {
    @get:Rule val rule = createComposeRule()

    private val linked = SitePairing.SiteStatus(true, "https://lokanta.example", "Son eşleşme: 01.01.2027 10:00", needsRelink = true)

    @Test fun kart48dpEtiketliVeRadyoSemantigi() {
        var picked: String? = null
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            MyApplicationTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SitePairingCardContent(linked, "wp", busy = false, error = "Bağlantı kurulamadı.", onPair = {}, onRotate = {}, onAkisSelected = { picked = it })
                }
            }
        }
        val bad = mutableListOf<String>()
        var clickable = 0
        fun walk(n: SemanticsNode) {
            val c = n.config
            if (c.getOrNull(SemanticsActions.OnClick) != null) {
                clickable++
                val label = c.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty() + c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
                if (n.size.width / density < 47.5f || n.size.height / density < 47.5f) bad += "${c.getOrNull(SemanticsProperties.TestTag)} küçük"
                if (label.isBlank()) bad += "${c.getOrNull(SemanticsProperties.TestTag)} etiketsiz"
            }
            n.children.forEach { walk(it) }
        }
        walk(rule.onRoot().fetchSemanticsNode())
        assertEquals("2 düğme + 2 radyo", 4, clickable)
        assertTrue(bad.joinToString(), bad.isEmpty())
        val wp = rule.onNodeWithTag("site_akis_wp").fetchSemanticsNode().config
        assertEquals(Role.RadioButton, wp[SemanticsProperties.Role])
        assertEquals(true, wp[SemanticsProperties.Selected])
        rule.onNodeWithTag("site_status").assertIsDisplayed()
        assertEquals(LiveRegionMode.Polite, rule.onNodeWithTag("site_error").fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
        rule.onNodeWithTag("site_akis_uygulama").performClick()
        assertEquals("uygulama", picked)
    }

    @Test fun mesgulkenDugmelerPasif() {
        rule.setContent { MyApplicationTheme { SitePairingCardContent(linked, "wp", busy = true, error = null, onPair = {}, onRotate = {}, onAkisSelected = {}) } }
        for (t in listOf("site_pair_button", "site_rotate_button", "site_akis_uygulama")) {
            assertTrue(t, rule.onNodeWithTag(t).fetchSemanticsNode().config.contains(SemanticsProperties.Disabled))
        }
    }

    @Test fun kodDiyalogu_gruplu_karakterKarakter_dakikalikDuyuru_uyari() {
        val exp = SystemClock.elapsedRealtime() + 900_000
        var copied: String? = null
        rule.setContent {
            MyApplicationTheme {
                PairingCodeDialog(CodeState.Shown("AB3DEF7H", exp, alreadyLinked = true, linkedSite = "https://eski.example"), {}, { copied = it }, {})
            }
        }
        val code = rule.onNodeWithTag("pairing_code", useUnmergedTree = true).fetchSemanticsNode().config
        assertEquals(listOf("Eşleştirme kodu: A, B, 3, D. E, F, 7, H"), code[SemanticsProperties.ContentDescription])
        val cd = rule.onNodeWithTag("pairing_countdown", useUnmergedTree = true).fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, cd[SemanticsProperties.LiveRegion])
        assertEquals(listOf("Kod 15 dakika daha geçerli"), cd[SemanticsProperties.ContentDescription])
        rule.onNodeWithTag("pairing_already_linked").assertIsDisplayed()
        rule.onNodeWithTag("pairing_copy").performClick()
        assertEquals("ham kod (tiresiz) kopyalanır", "AB3DEF7H", copied)
    }

    @Test fun suresiDolanKod_yeniKodAlDugmesi_kodGorunmez() {
        var asked = 0
        rule.setContent {
            MyApplicationTheme {
                PairingCodeDialog(CodeState.Shown("AB3DEF7H", SystemClock.elapsedRealtime() - 1, false, null), { asked++ }, {}, {})
            }
        }
        rule.onNodeWithTag("pairing_expired").assertIsDisplayed()
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasTestTag("pairing_code")).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("pairing_new_code").performClick()
        assertEquals(1, asked)
    }

    @Test fun hataDurumuTekrarDene() {
        rule.setContent { MyApplicationTheme { PairingCodeDialog(CodeState.Error(SitePairing.MSG_NOT_FOUND), {}, {}, {}) } }
        rule.onNodeWithTag("pairing_error").assertIsDisplayed()
        rule.onNodeWithTag("pairing_new_code").assertIsDisplayed()
    }

    @Test fun yenilemeDiyalogu_varsayilan24Saat_hemenSecilebilir() {
        var got: Boolean? = null
        rule.setContent { MyApplicationTheme { RotateSiteKeyDialog(onConfirm = { got = it }, onDismiss = {}) } }
        assertEquals(true, rule.onNodeWithTag("rotate_option_24s").fetchSemanticsNode().config[SemanticsProperties.Selected])
        rule.onNodeWithTag("rotate_confirm").performClick()
        assertEquals(false, got)
        rule.onNodeWithTag("rotate_option_hemen").performClick()
        rule.onNodeWithTag("rotate_confirm").performClick()
        assertEquals(true, got)
    }
}
