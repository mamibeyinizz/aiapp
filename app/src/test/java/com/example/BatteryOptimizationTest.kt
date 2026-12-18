package com.example

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.example.utils.BatteryOptimization
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BatteryOptimizationTest {
    @Test fun bannerShownWhenNotIgnoringNotDismissedManagerOrWaiter() {
        assertTrue(BatteryOptimization.shouldShowBanner(false, "mudur", false))
        assertTrue(BatteryOptimization.shouldShowBanner(false, "garson", false))
    }

    @Test fun bannerHiddenAfterDismissAndWhenGrantedOrOtherRole() {
        assertFalse(BatteryOptimization.shouldShowBanner(false, "mudur", true))
        assertFalse(BatteryOptimization.shouldShowBanner(true, "mudur", false))
        assertFalse(BatteryOptimization.shouldShowBanner(false, "", false))
    }

    @Test fun settingsRowStaysWhilePermissionMissingRegardlessOfDismiss() {
        assertTrue(BatteryOptimization.shouldShowSettingsRow(false))
        assertFalse(BatteryOptimization.shouldShowSettingsRow(true))
    }

    @Test fun dismissalPersistsAcrossRelaunch() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences(BatteryOptimization.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(BatteryOptimization.isBannerDismissed(ctx))
        BatteryOptimization.setBannerDismissed(ctx, true)
        // "yeniden açılış": yeni SharedPreferences okuması aynı değeri verir
        assertTrue(BatteryOptimization.isBannerDismissed(ctx))
        assertFalse(BatteryOptimization.shouldShowBanner(false, "garson", BatteryOptimization.isBannerDismissed(ctx)))
    }
}
