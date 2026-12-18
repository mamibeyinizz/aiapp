package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.example.data.Announcement
import com.example.ui.AnnouncementCard
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Okunmamış duyuru renk dışında da belli ("Yeni" metni); okunmuşta gürültü yok; uzun içerik "Devamı" ile açılır. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class AnnouncementCardTest {
    @get:Rule val rule = createComposeRule()

    private val short = Announcement(id = "a", title = "Başlık", message = "Kısa mesaj", senderName = "Ali")
    private val long = Announcement(id = "b", title = "Uzun", message = "Satır içeriği çok uzun bir duyuru metni. ".repeat(30), senderName = "Ayşe")

    private fun show(unread: Boolean, fontScale: Float = 1f) = rule.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = fontScale)) {
            MyApplicationTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    AnnouncementCard(short, "Yönetim", true, "Yönetim (Admin)", unread, Modifier.testTag("c_a"), onMarkRead = {})
                    AnnouncementCard(long, "Müdür", false, "Şube Müdürü", unread, Modifier.testTag("c_b"), onMarkRead = {})
                }
            }
        }
    }

    @Test fun okunmamisYeniMetniVar() {
        show(unread = true)
        assertEquals(2, rule.onAllNodesWithText("Yeni").fetchSemanticsNodes().size)
    }

    @Test fun okunmusta_YeniVeOkunduYok() {
        show(unread = false)
        assertEquals(0, rule.onAllNodesWithText("Yeni").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("✓ Okundu").fetchSemanticsNodes().size)
    }

    @Test fun uzunIcerikDevamiIleAcilir() {
        show(unread = false)
        rule.onNodeWithTag("announcement_expand_b").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTag("announcement_expand_a").fetchSemanticsNodes().size)
        rule.onNodeWithText("Devamı").performClick()
        assertEquals(1, rule.onAllNodesWithText("Daha az").fetchSemanticsNodes().size)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTag(t: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(t))
}
