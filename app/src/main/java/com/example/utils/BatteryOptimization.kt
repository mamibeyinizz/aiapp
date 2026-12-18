package com.example.utils

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.edit
import androidx.core.net.toUri

/**
 * Pil optimizasyonu bandı + Ayarlar satırı için ortak mantık.
 * Firestore ile ilgisi yok; yalnızca yerel SharedPreferences.
 */
object BatteryOptimization {
    const val PREFS_NAME = "qr_servis_prefs"
    const val PREF_BANNER_DISMISSED = "battery_banner_dismissed"

    /** Ana ekran bandı: izin yok + rol uygun + kullanıcı kapatmamış. */
    fun shouldShowBanner(ignoring: Boolean, userRole: String, dismissed: Boolean): Boolean =
        !ignoring && !dismissed && (userRole == "mudur" || userRole == "garson")

    /** Ayarlar satırı: kapatma tercihinden bağımsız, izin verilene kadar kalıcı. */
    fun shouldShowSettingsRow(ignoring: Boolean): Boolean = !ignoring

    fun isBannerDismissed(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_BANNER_DISMISSED, false)

    fun setBannerDismissed(context: Context, dismissed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putBoolean(PREF_BANNER_DISMISSED, dismissed) }
    }

    fun isIgnoring(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun requestIgnore(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = "package:${context.packageName}".toUri()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            } catch (ex: Exception) {
                Toast.makeText(context, "Pil ayarlarına gidilemedi, lütfen manuel olarak muaf tutun.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
