package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import com.example.data.Announcement
import com.example.data.Call
import com.example.ui.AnnouncementCard
import com.example.ui.SettingsScreen
import com.example.ui.AdaptiveBranchTabRow
import com.example.ui.FilterTabButton
import com.example.ui.LiveCallCard
import com.example.ui.ProfileMenuRow
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ViewModel gerektirmeyen bileşenlerde: her tıklanabilir/anahtar düğüm ≥48×48dp ve
 * metni de açıklaması da olmayan (ikon-only) tıklanabilir düğüm yok.
 * Doğrulanamayanlar (ViewModel/Firebase gerekir): Admin/Manager/Waiter ana ekranlar, BranchDetailScreen,
 * PersonelTab, WaitersTab, NotificationsTab, LoginScreen, LocationComponents (harita), diyaloglar (ayrı pencere).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TouchTargetA11yTest {
    @get:Rule val rule = createComposeRule()

    private val t0 = 1_700_000_000_000L
    private val now = mutableLongStateOf(t0)
    private val call = Call(id = "h1", masaNo = "5", tip = "hesap", durum = "bekliyor", createdAt = Timestamp((t0 - 240_000L) / 1000, 0))
    private val ann = Announcement(id = "a", title = "Başlık", message = "Mesaj", senderName = "Ali")

    private fun check(name: String, content: @Composable () -> Unit) {
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            MyApplicationTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }
        }
        rule.waitForIdle()
        audit(name, density)
    }

    private fun audit(name: String, density: Float) {
        val bad = mutableListOf<String>()
        var clickable = 0
        fun walk(n: SemanticsNode) {
            val cfg = n.config
            if (cfg.getOrNull(SemanticsActions.OnClick) != null && cfg.getOrNull(SemanticsProperties.Disabled) == null) {
                clickable++
                val w = n.size.width / density
                val h = n.size.height / density
                val text = cfg.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
                val desc = cfg.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
                val label = "$name tag=${cfg.getOrNull(SemanticsProperties.TestTag)} '$text$desc'"
                if (h < 47.5f || w < 47.5f) bad += "$label boyut=${w}x${h}dp"
                if (text.isBlank() && desc.isBlank()) bad += "$label etiket yok (ikon-only)"
            }
            n.children.forEach { walk(it) }
        }
        walk(rule.onRoot().fetchSemanticsNode())
        assertTrue("$name: hiç tıklanabilir düğüm bulunamadı (test anlamsız)", clickable > 0)
        assertTrue("48dp/etiket ihlalleri:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun duyuruKarti() = check("AnnouncementCard") {
        AnnouncementCard(ann, "Yönetim", true, "Yönetim", unread = true, Modifier, onMarkRead = {})
        AnnouncementCard(ann.copy(id = "b", message = "Uzun metin satırı. ".repeat(60)), "Müdür", false, "Şube", unread = false, Modifier, onMarkRead = {})
    }

    @Test fun canliCagriKarti() = check("LiveCallCard") { LiveCallCard(call, now, {}, {}) }

    @Test fun subeSekmeCubugu() = check("AdaptiveBranchTabRow") { AdaptiveBranchTabRow(0, {}) }

    @Test fun profilMenuSatiri() = check("ProfileMenuRow") { ProfileMenuRow(Icons.Default.Person, "Profil", "Alt", onClick = {}, testTag = "pm") }

    @Test fun filtreDugmesi() = check("FilterTabButton") { FilterTabButton("Bugün", true, {}, "f1") }

    @Test fun pilBandi() = check("BatteryOptimizationBanner") { BatteryOptimizationBanner(onRequestIgnore = {}, onDismiss = {}) }

    @Test fun ayarlarEkrani() {
        var density = 1f
        rule.setContent { density = LocalDensity.current.density; MyApplicationTheme { SettingsScreen(onBackClick = {}) } }
        rule.waitForIdle()
        audit("SettingsScreen", density)
    }

    @Test fun denetimIhlaliYakalar_kendiniSinama() {
        val err = runCatching {
            check("ihlal") {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(20.dp).clickable { }
                )
            }
        }.exceptionOrNull()
        assertTrue("20dp etiketsiz tıklanabilir yakalanmalı", err is AssertionError && err.message!!.contains("etiket yok"))
    }
}
