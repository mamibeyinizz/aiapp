package com.example

import androidx.compose.material3.IconButton
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import com.example.ui.AnnouncementsBellIcon
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.unreadBadgeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class AnnouncementsBellTest {
    @get:Rule val rule = createComposeRule()

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun check(count: Int) {
        rule.setContent { MyApplicationTheme { IconButton(onClick = {}) { AnnouncementsBellIcon(count) } } }
        rule.waitForIdle()
        val icon = bounds("announcements_bell_icon")
        val badge = bounds("announcements_badge")
        assertFalse("rozet ikonla kesişiyor: ikon=$icon rozet=$badge", icon.overlaps(badge))
    }

    @Test fun tekHaneRozetIkonlaKesismez() = check(3)
    @Test fun cokHaneRozetIkonlaKesismez() = check(120)

    @Test fun rozetMetniDokuzdanBuyukseDokuzArti() {
        assertEquals("9", unreadBadgeText(9)); assertEquals("9+", unreadBadgeText(10))
    }

    @Test fun okunmamisYokkenRozetYok() {
        rule.setContent { MyApplicationTheme { AnnouncementsBellIcon(0) } }
        assertEquals(0, rule.onAllNodes(hasTestTag("announcements_badge"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
