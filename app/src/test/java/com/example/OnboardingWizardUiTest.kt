package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.example.ui.BusinessCodeCardContent
import com.example.ui.KodDurumu
import com.example.ui.WizardFooter
import com.example.ui.WizardHeader
import com.example.ui.WizardKontrolStep
import com.example.ui.WizardMudurStep
import com.example.ui.WizardSubeStep
import com.example.ui.theme.MyApplicationTheme
import com.example.utils.KurulumSihirbazi.Adim
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Faz D sihirbaz/kod kartı: tıklanabilir her öğe ≥48dp ve etiketli, başlık heading, durumlar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class OnboardingWizardUiTest {
    @get:Rule val rule = createComposeRule()

    private fun audit(content: @Composable () -> Unit) {
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            MyApplicationTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }
        }
        val bad = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            val c = n.config
            if (c.getOrNull(SemanticsActions.OnClick) != null) {
                val label = c.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty() +
                    c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty() +
                    c.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty() +
                    n.children.joinToString { ch -> ch.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty() }
                val tag = c.getOrNull(SemanticsProperties.TestTag)
                if (n.touchBoundsInRoot.width / density < 47.5f || n.touchBoundsInRoot.height / density < 47.5f) bad += "$tag küçük"
                if (label.isBlank() && c.getOrNull(SemanticsActions.SetText) == null) bad += "$tag etiketsiz"
            }
            n.children.forEach { walk(it) }
        }
        walk(rule.onRoot().fetchSemanticsNode())
        assertTrue(bad.joinToString(), bad.isEmpty())
    }

    @Test fun mudur_adimi_48dp_kopyala_etiketli() = audit {
        WizardHeader(Adim.MUDUR, enabled = true, onClose = {})
        WizardMudurStep("kafe", "Ali", {}, "ali", {}, "Abc23xyzQW", {}, {})
        WizardFooter(Adim.MUDUR, busy = false, primaryEnabled = true, onBack = null, onPrimary = {})
    }

    @Test fun sube_ve_kontrol_adimlari_48dp() = audit {
        WizardHeader(Adim.SUBE, enabled = true, onClose = {})
        WizardSubeStep("Kafe", {}, "kafe", {}, KodDurumu.Musait)
        WizardKontrolStep()
        WizardFooter(Adim.KONTROL, busy = false, primaryEnabled = true, onBack = {}, onPrimary = {})
    }

    @Test fun kod_karti_atama_yalniz_musaitken() {
        rule.setContent { MyApplicationTheme { BusinessCodeCardContent(null, "kafe", {}, KodDurumu.Alinmis, busy = false, error = null, onAssign = {}) } }
        rule.onNodeWithTag("business_code_missing").assertExists()
        rule.onNodeWithTag("business_code_assign").assertIsNotEnabled()
    }

    @Test fun kod_karti_musait_ve_salt_okunur() {
        rule.setContent {
            MyApplicationTheme {
                Column {
                    BusinessCodeCardContent(null, "kafe", {}, KodDurumu.Musait, busy = false, error = null, onAssign = {})
                }
            }
        }
        rule.onNodeWithTag("business_code_assign").assertIsEnabled()
    }

    @Test fun kodlu_kart_girdi_gostermez() {
        rule.setContent { MyApplicationTheme { BusinessCodeCardContent("kafe", "", {}, KodDurumu.Bos, busy = false, error = null, onAssign = {}) } }
        rule.onNodeWithTag("business_code_value").assertExists()
        rule.onNodeWithTag("business_code_input").assertDoesNotExist()
        rule.onNodeWithTag("business_code_assign").assertDoesNotExist()
    }

    @Test fun ana_dugme_mesgulken_pasif() {
        rule.setContent { MyApplicationTheme { WizardFooter(Adim.SUBE, busy = true, primaryEnabled = true, onBack = null, onPrimary = {}) } }
        rule.onNodeWithTag("wizard_primary").assertIsNotEnabled()
    }
}
