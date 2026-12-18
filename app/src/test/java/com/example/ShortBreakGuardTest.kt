package com.example

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.ui.BreakActionButton
import com.example.ui.theme.MyApplicationTheme
import com.example.utils.ShiftDateTimeUtils
import com.google.firebase.Timestamp
import java.util.Date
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
@Config(sdk = [36])
class ShortBreakGuardTest {
    @get:Rule val rule = createComposeRule()
    private val now = 1_800_000_000_000L
    private fun ts(msAgo: Long) = Timestamp(Date(now - msAgo))

    @Test fun yirmiDokuzSaniyeOnayIster() = assertTrue(ShiftDateTimeUtils.isShortBreak(ts(29_999), now))
    @Test fun otuzSaniyeTamOnaysiz() = assertFalse(ShiftDateTimeUtils.isShortBreak(ts(30_000), now))
    @Test fun uzunMolaOnaysiz() = assertFalse(ShiftDateTimeUtils.isShortBreak(ts(5 * 60_000), now))
    @Test fun baslangicYokVeyaIleride_engellenmez() {
        assertFalse(ShiftDateTimeUtils.isShortBreak(null, now))
        assertFalse(ShiftDateTimeUtils.isShortBreak(ts(-5_000), now))
    }

    @Test fun islemSurerkenDugmeDevreDisi() {
        rule.setContent { MyApplicationTheme { BreakActionButton(isBreak = true, enabled = false, onClick = {}) } }
        rule.onNodeWithTag("end_break_button_tab").assertIsNotEnabled()
        rule.onNodeWithText("Moladan Dön").assertExists()
    }

    @Test fun normaldeDugmeAktif() {
        rule.setContent { MyApplicationTheme { BreakActionButton(isBreak = false, enabled = true, onClick = {}) } }
        rule.onNodeWithTag("start_break_button_tab").assertIsEnabled()
    }
}
