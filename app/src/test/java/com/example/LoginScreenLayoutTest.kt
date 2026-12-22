package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.ui.LoginScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.AppViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Giriş ekranı: gizlilik bağlantısı ve marka yazısı formla birlikte durur, ekranın dibine/gezinme çubuğuna kaymaz. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoginScreenLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun check(ad: String) {
        rule.mainClock.autoAdvance = false
        val app = ApplicationProvider.getApplicationContext<Application>()
        com.google.firebase.FirebaseApp.initializeApp(app)
        val vm = AppViewModel(app)
        rule.setContent { MyApplicationTheme { LoginScreen(vm) } }
        rule.mainClock.advanceTimeBy(1500)
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val button = rule.onNodeWithTag("login_button").getUnclippedBoundsInRoot()
        val brand = rule.onNodeWithText("QRMENUOFFICIAL")
        brand.assertIsDisplayed()
        rule.onNodeWithTag("login_privacy_link").assertIsDisplayed()
        val b = brand.getUnclippedBoundsInRoot()
        assertTrue("$ad: alt boşluk ${root.bottom - b.bottom}", root.bottom - b.bottom >= 16.dp)
        assertTrue("$ad: düğmeye uzak ${b.bottom - button.bottom}", b.bottom - button.bottom <= 110.dp)
        assertTrue("$ad: form genişliği ${button.right - button.left}", button.right - button.left <= 361.dp)
        System.getenv("LOGIN_SHOT_DIR")?.let { com.github.takahirom.roborazzi.captureScreenRoboImage("$it/$ad.png") }
    }

    @Test @Config(sdk = [36], qualifiers = "w400dp-h730dp-xhdpi") fun yuzenPencere() = check("yuzen")
    @Test @Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi") fun telefon() = check("telefon")
    @Test @Config(sdk = [36], qualifiers = "w1000dp-h625dp-land-xhdpi") fun yatayTablet() = check("tablet")
}
