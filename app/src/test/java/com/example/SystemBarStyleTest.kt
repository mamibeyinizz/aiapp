package com.example

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** MainActivity ile aynı enableEdgeToEdge çağrısı, SİSTEM AÇIK TEMADAYKEN (notnight): simgeler açık renk olmalı. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SystemBarStyleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(sdk = [36], qualifiers = "notnight")
    fun acikSistemTemasindaSimgelerAcikRenk() {
        rule.activityRule.scenario.onActivity { a ->
            a.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            )
            val c = WindowCompat.getInsetsController(a.window, a.window.decorView)
            assertFalse("durum çubuğu simgeleri koyu", c.isAppearanceLightStatusBars)
            assertFalse("navigasyon çubuğu simgeleri koyu", c.isAppearanceLightNavigationBars)
        }
    }
}
