package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import androidx.compose.ui.platform.LocalDensity
import com.example.data.Announcement
import com.example.ui.ManagerAnnouncementsContent
import com.example.ui.WaiterAnnouncementsContent
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tam ekran (w360×h740dp) çizim: sekme satırı ≤64dp ve ilk kart ekranda. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class AnnouncementsLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val me = "u1"
    private fun a(id: String, sender: String, target: String = "all", branch: String = "b1", read: Boolean = false) = Announcement(
        id = id, title = "Başlık $id", message = "Mesaj $id", senderName = "Ali", senderUid = sender,
        senderRole = if (sender == "admin") "admin" else "mudur", targetType = target, branchId = branch,
        readUids = if (read) listOf(me) else emptyList(), createdAt = Timestamp(1_700_000_000L, 0)
    )
    private val data = listOf(a("1", "admin"), a("2", "m1"), a("3", "admin", read = true))

    private var density = 1f
    private fun tabHeightDp(tag: String) =
        rule.onNodeWithTag(tag).fetchSemanticsNode().size.height / density

    private fun assertLayout(tag: String) {
        // Tab satırı yüksekliği = sekme yüksekliği + 8dp (4+4 iç boşluk) ≤ 64dp
        val h = tabHeightDp(tag)
        assertTrue("sekme yüksekliği $h dp (≤56 olmalı)", h <= 56f)
        rule.onNodeWithTag("announcement_card_1").assertIsDisplayed()
        val cardTop = rule.onNodeWithTag("announcement_card_1").fetchSemanticsNode().boundsInRoot.top / density
        assertTrue("ilk kart ekran dışında: top=$cardTop", cardTop < 740f)
    }

    @Test fun garsonEkrani_tekListe_sekmeYok_ilkKartGorunur() {
        rule.setContent { density = LocalDensity.current.density; MyApplicationTheme { Box(Modifier.fillMaxSize()) { WaiterAnnouncementsContent(data, me, {}) } } }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("tab_announcements_management")).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("tab_announcements_manager")).fetchSemanticsNodes().size)
        val h = tabHeightDp("filter_tab_all_announcements")
        assertTrue("filtre düğmesi yüksekliği $h dp", h <= 64f)
        rule.onNodeWithTag("announcement_card_1").assertIsDisplayed()
        rule.onNodeWithTag("announcement_card_2").assertIsDisplayed()
        // kaynak çipleri kartta
        assertTrue(rule.onAllNodesWithText("Yönetim").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("Müdür").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun garsonKartaDokununca_okunduIsaretlenirVeGenisler() {
        val marked = mutableListOf<String>()
        val long = a("9", "admin").copy(message = "Uzun satır. ".repeat(80))
        rule.setContent { MyApplicationTheme { Box(Modifier.fillMaxSize()) { WaiterAnnouncementsContent(listOf(long), me, { marked += it }) } } }
        rule.waitForIdle()
        rule.onNodeWithText("Devamı").assertIsDisplayed()
        rule.onNodeWithTag("announcement_card_9").performClick()
        rule.waitForIdle()
        assertEquals(listOf("9"), marked)
        rule.onNodeWithText("Daha az").assertExists()
    }

    @Test fun garsonOkunmamisFiltresi() {
        rule.setContent { MyApplicationTheme { Box(Modifier.fillMaxSize()) { WaiterAnnouncementsContent(data, me, {}) } } }
        rule.onNodeWithTag("filter_tab_unread_announcements").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("announcement_card_3")).fetchSemanticsNodes().size)
        rule.onNodeWithTag("announcement_card_1").assertIsDisplayed()
    }

    @Test fun mudurEkrani() {
        rule.setContent { density = LocalDensity.current.density; MyApplicationTheme { Box(Modifier.fillMaxSize()) { ManagerAnnouncementsContent(data, "b1", me, {}) } } }
        rule.waitForIdle(); assertLayout("tab_announcements_management")
    }
}
