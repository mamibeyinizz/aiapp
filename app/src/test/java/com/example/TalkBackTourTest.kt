package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.material3.Text
import com.example.data.Branch
import com.example.data.Shift
import com.example.data.User
import com.example.ui.ActiveSwitchRow
import com.example.ui.screenHeading
import com.example.ui.AnnouncementSourceTabs
import com.example.ui.AnnouncementsBellIcon
import com.example.ui.ConfirmActionDialog
import com.example.ui.FilterButtonRow
import com.example.ui.FilterTabButton
import com.example.ui.AdaptiveBranchTabRow
import com.example.ui.LiveApprovalBanner
import com.example.ui.RoleSelector
import com.example.ui.SourceTab
import com.example.ui.BranchListCard
import com.example.ui.OpenShiftCard
import com.example.ui.TeamMemberCard
import com.example.ui.theme.MyApplicationTheme
import com.example.utils.Roles
import com.google.firebase.Timestamp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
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
 * TalkBack turu: garson, müdür ve admin ekranlarının anlamsal ağacı (Robolectric).
 * Her rol için: tek odaklı kartlar (mergeDescendants), düğmeler ayrı odak, Role.Tab/RadioButton + selected,
 * anahtar etiketi + toggleableState, rozet/durum metni, başlık (heading), canlı bölge (Polite).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TalkBackTourTest {

    @get:Rule val rule = createComposeRule()

    private val t0 = 1_700_000_000_000L
    private val H = 3_600_000L
    private fun ts(agoMs: Long) = Timestamp((t0 - agoMs) / 1000, 0)

    private fun node(tag: String): SemanticsNode = rule.onNodeWithTag(tag).fetchSemanticsNode()
    private fun SemanticsNode.cd(): String? =
        config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.joinToString(" | ")
    private fun SemanticsNode.role(): Role? = config.getOrElseNullable(SemanticsProperties.Role) { null }
    private fun SemanticsNode.selected(): Boolean? = config.getOrElseNullable(SemanticsProperties.Selected) { null }
    private fun SemanticsNode.toggle(): ToggleableState? = config.getOrElseNullable(SemanticsProperties.ToggleableState) { null }
    private fun SemanticsNode.isHeading() = config.contains(SemanticsProperties.Heading)
    private fun SemanticsNode.clickable() = config.contains(SemanticsActions.OnClick)

    // ───────────────────────────── GARSON ─────────────────────────────

    @Test fun garson_acikVardiyaKartiTekOdak_durumMetinOlarakDuyulur() {
        val now = mutableLongStateOf(t0)
        rule.setContent {
            MyApplicationTheme {
                Column {
                    OpenShiftCard(startedAt = ts(3 * H + 12 * 60_000L), isBreak = false, now = now, severityColor = null, onOpen = {})
                }
            }
        }
        val n = node("shift_card_open")
        assertEquals("Vardiya açık, 3 sa 12 dk. Vardiyam sekmesini aç", n.cd())
        assertTrue("kart tıklanabilir (Vardiyam'ı açar)", n.clickable())
    }

    @Test fun garson_uzunVardiyaUyarisiAciklamadaYerAlir() {
        val now = mutableLongStateOf(t0)
        rule.setContent {
            MyApplicationTheme {
                OpenShiftCard(startedAt = ts(13 * H), isBreak = false, now = now, severityColor = com.example.ui.theme.StatusAmber, onOpen = {})
            }
        }
        val d = node("shift_card_open").cd()!!
        assertTrue(d, d.contains("12 saatten uzun"))
        assertTrue(d, d.endsWith("Vardiyam sekmesini aç"))
    }

    @Test fun garson_onayBannerCanliBolgePolite_tekOdak() {
        rule.setContent {
            MyApplicationTheme {
                LiveApprovalBanner(info = com.example.viewmodel.ApprovedCallInfo(masaNo = "5", onaylayanAd = "Ayşe", timestamp = 1L), onDismiss = {})
            }
        }
        val n = node("live_approval_banner")
        assertEquals(LiveRegionMode.Polite, n.config.getOrElseNullable(SemanticsProperties.LiveRegion) { null })
        val texts = n.config.getOrElseNullable(SemanticsProperties.Text) { null }!!.joinToString(" ") { it.text }
        assertTrue(texts, texts.contains("Onaylandı") && texts.contains("Ayşe"))
    }

    @Test fun garson_duyuruRozetiMetinOlarakDuyulur() {
        rule.setContent {
            MyApplicationTheme { AnnouncementsBellIcon(unreadCount = 3, modifier = Modifier.testTag("bell")) }
        }
        assertEquals("Duyurular, 3 okunmamış", node("bell").cd())
    }

    @Test fun garson_filtreSegmentiTabRoluveSecili() {
        rule.setContent {
            MyApplicationTheme {
                FilterButtonRow(modifier = Modifier.testTag("filters")) {
                    FilterTabButton("Bugün", true, {}, "f_today")
                    FilterTabButton("Dün", false, {}, "f_yesterday")
                }
            }
        }
        assertEquals(Role.Tab, node("f_today").role())
        assertEquals(true, node("f_today").selected())
        assertEquals(false, node("f_yesterday").selected())
        assertEquals(Role.Tab, node("f_yesterday").role())
    }

    @Test fun alt_gezinme_simgesi_etiketle_cift_okunmaz() {
        assertEquals(null, com.example.ui.navIconDescription("Çağrılar", isSelected = true, labelsOnlySelected = false))
        assertEquals(null, com.example.ui.navIconDescription("Çağrılar", isSelected = false, labelsOnlySelected = false))
        assertEquals("Vardiyam", com.example.ui.navIconDescription("Vardiyam", isSelected = false, labelsOnlySelected = true))
        assertEquals(null, com.example.ui.navIconDescription("Vardiyam", isSelected = true, labelsOnlySelected = true))
    }

    // ───────────────────────────── MÜDÜR ─────────────────────────────

    private val garson = User(uid = "u1", kullaniciAdi = "mehmet", rol = Roles.GARSON, ad = "Mehmet", aktif = true)

    @Test fun mudur_ekipKartiTekOdak_anahtarEtiketliDurumlu_dugmelerAyri() {
        val now = mutableLongStateOf(t0)
        val shift = Shift(id = "s1", garsonUid = "u1", baslangic = ts(13 * H), durum = "acik")
        rule.setContent {
            MyApplicationTheme {
                TeamMemberCard(garson, shift, now, onOpen = {}, onToggleActive = {}, onDelete = {}, onCloseShift = {})
            }
        }
        // Bilgi: ad + rol + vardiya durumu + süre TEK odak
        val info = node("team_member_info_u1")
        val d = info.cd()!!
        assertTrue(d, d.startsWith("Mehmet, Garson, vardiyada, "))
        assertTrue(info.clickable())
        // Anahtar: "Mehmet aktif" + Switch rolü + Açık durumu
        val sw = node("team_active_switch_u1")
        assertEquals("Mehmet aktif", sw.cd())
        assertEquals(Role.Switch, sw.role())
        assertEquals(ToggleableState.On, sw.toggle())
        // Düğmeler ayrı odak ve adlı
        assertEquals("Mehmet için vardiyayı kapat", node("team_close_shift_u1").cd())
        assertEquals("Mehmet kullanıcısını sil", node("delete_waiter_button_u1").cd())
        assertTrue(node("delete_waiter_button_u1").clickable())
    }

    @Test fun mudur_pasifKullanici_anahtarKapali_aciklamaPasifDer() {
        val now = mutableLongStateOf(t0)
        rule.setContent {
            MyApplicationTheme {
                TeamMemberCard(garson.copy(aktif = false), null, now, {}, {}, {}, {})
            }
        }
        assertEquals(ToggleableState.Off, node("team_active_switch_u1").toggle())
        assertEquals("Mehmet, Garson, vardiyada değil, hesap pasif", node("team_member_info_u1").cd())
    }

    @Test fun mudur_ustCubukDuyuruRozetiSayiyiSoyler() {
        rule.setContent {
            MyApplicationTheme {
                com.example.ui.ManagerTopBarActions(
                    ordersEnabled = true, unreadCount = 4, onAnnouncements = {}, onBoard = {}, onStations = {},
                    onMenu = {}, onSettings = {}, onLocation = {}, onLogout = {}
                )
            }
        }
        // Duyuru: rozetli ikon tek birim ("Duyurular, 4 okunmamış"), düğme olarak tıklanabilir
        val bell = rule.onNode(hasContentDescription("Duyurular, 4 okunmamış")).fetchSemanticsNode()
        assertTrue(bell.clickable())
        // İkon düğmeleri adlı
        assertEquals("Pano", node("manager_board_button").cd())
        assertEquals("Diğer işlemler", node("manager_overflow_button").cd())
    }

    @Test fun mudur_duyuruKaynakSekmeleriTabRoluveSecili() {
        rule.setContent {
            MyApplicationTheme {
                AnnouncementSourceTabs(
                    tabs = listOf(SourceTab("Yönetim", Icons.Default.Campaign, "src_mgmt"), SourceTab("Müdür", Icons.Default.Campaign, "src_mud")),
                    selectedIndex = 0, onSelect = {}
                )
            }
        }
        assertEquals(Role.Tab, node("src_mgmt").role())
        assertEquals(true, node("src_mgmt").selected())
        assertEquals(false, node("src_mud").selected())
    }

    // ───────────────────────────── ADMİN ─────────────────────────────

    @Test fun admin_subeKartiTekOdak() {
        val b = Branch(id = "b1", ad = "Merkez", slug = "merkez", aktif = true, locationCheckEnabled = true)
        rule.setContent { MyApplicationTheme { BranchListCard(b, personnelCount = 3, onClick = {}) } }
        // Ad, Aktif rozeti, GPS ve personel sayısı TEK odakta; tıklanabilir
        val nodes = rule.onAllNodes(hasContentDescription("Merkez, aktif, 3 personel, GPS açık")).fetchSemanticsNodes()
        assertEquals(1, nodes.size)
        assertTrue(nodes.single().clickable())
        assertEquals("Merkez, pasif, 0 personel, GPS kapalı", com.example.ui.branchCardDescription("Merkez", false, 0, false))
    }

    @Test fun admin_kullaniciAnahtari_ayniBilesen_etiketVeDurum() {
        rule.setContent {
            MyApplicationTheme {
                Column {
                    ActiveSwitchRow(name = "Ayşe", checked = true, onChange = {}, tag = "sw_on")
                    ActiveSwitchRow(name = "Can", checked = false, onChange = {}, tag = "sw_off")
                }
            }
        }
        assertEquals("Ayşe aktif", node("sw_on").cd())
        assertEquals(ToggleableState.On, node("sw_on").toggle())
        assertEquals(Role.Switch, node("sw_on").role())
        assertEquals("Can aktif", node("sw_off").cd())
        assertEquals(ToggleableState.Off, node("sw_off").toggle())
    }

    @Test fun admin_subeSekmeleriTabRoluSecili_ikonAdiCiftOkunmaz() {
        rule.setContent { MyApplicationTheme { AdaptiveBranchTabRow(selectedTabIndex = 1, onTabSelected = {}) } }
        assertEquals(Role.Tab, node("branch_tab_0").role())
        assertEquals(false, node("branch_tab_0").selected())
        assertEquals(true, node("branch_tab_1").selected())
        // Birleşik düğümde sekme adı yalnızca metinden gelir (ikon null): tek "Personel".
        val texts = node("branch_tab_1").config.getOrElseNullable(SemanticsProperties.Text) { null }!!.map { it.text }
        assertEquals(listOf("Personel"), texts)
        assertFalse(node("branch_tab_1").config.contains(SemanticsProperties.ContentDescription))
    }

    @Test fun admin_rolSecici_RadioButtonVeSecili() {
        rule.setContent {
            MyApplicationTheme { RoleSelector(roles = listOf(Roles.GARSON, Roles.MUDUR), selected = Roles.MUDUR, onSelect = {}) }
        }
        assertEquals(Role.RadioButton, node("role_picker_garson").role())
        assertEquals(false, node("role_picker_garson").selected())
        assertEquals(true, node("role_picker_mudur").selected())
    }

    // ───────────────────────────── ORTAK: pencere / başlık ─────────────────────────────

    @Test fun ekranBasligi_heading_olarak_isaretlenir() {
        rule.setContent { MyApplicationTheme { Text("Şubeler", modifier = Modifier.screenHeading().testTag("title")) } }
        assertTrue(node("title").isHeading())
    }

    @Test fun onayPenceresi_baslikHeading_veEylemlerAdli() {
        rule.setContent {
            MyApplicationTheme {
                ConfirmActionDialog(title = "Kullanıcı pasife alınsın mı?", message = "Mehmet artık giriş yapamaz.", confirmLabel = "Pasife al",
                    onConfirm = {}, onDismiss = {}, tagPrefix = "dlg")
            }
        }
        val title = rule.onNodeWithText("Kullanıcı pasife alınsın mı?").fetchSemanticsNode()
        assertTrue("pencere başlığı heading olmalı", title.isHeading())
        assertTrue(node("dlg_confirm").clickable())
        assertTrue(node("dlg_cancel").clickable())
    }
}
