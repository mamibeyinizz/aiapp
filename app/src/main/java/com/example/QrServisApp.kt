package com.example

import android.app.Application
import com.aistudio.qrservis.pqwtzm.BuildConfig
import timber.log.Timber

/**
 * Log yalnızca debug derlemede basılır; release'de hiçbir Tree yok.
 * FCM token, konum, e-posta ve UID hiçbir seviyede loglanmaz (çağrı yerlerinde yazılmıyor).
 */
class QrServisApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
    }
}
