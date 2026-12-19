package com.example.utils

import androidx.core.content.edit
import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast

data class SoundOption(
    val id: String,
    val name: String,
    val soundUri: Uri?
)

object SoundSettingsManager {
    const val PREFS_NAME = "qr_servis_settings"

    const val KEY_SOUND_GARSON = "sound_garson"
    const val KEY_SOUND_HESAP = "sound_hesap"
    const val KEY_SOUND_SIPARIS = "sound_siparis"
    const val KEY_VOLUME = "volume"
    const val KEY_VIBRATION = "vibration"
    /** F3: yeni fiş (istasyon) ve hazır fiş (garson) uyarıları; varsayılan açık. */
    const val KEY_TICKET_ALERTS = "ticket_alerts"
    /** Açıkken ses ve titreşim USAGE_ALARM ile çalınır: sessiz mod ve DND'de susmaz. */
    const val KEY_PLAY_IN_SILENT = "play_in_silent_mode"

    private var activeRingtone: Ringtone? = null
    private var activeKind: String? = null
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val autoStop = AutoStop(object : StopScheduler {
        override fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
            val r = Runnable { action() }
            mainHandler.postDelayed(r, delayMs)
            return { mainHandler.removeCallbacks(r) }
        }
    })

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    /**
     * Çalan sesi durdurur ve otomatik-durdurma zamanlayıcısını iptal eder (main thread güvenli, tekrar çağrılabilir).
     * Çağrı onaylanınca/iptal edilince, bekleyen çağrı kalmayınca, uygulama öne gelince, FGS bildirimi kapanınca,
     * servis durunca ve çıkışta çağrılır.
     */
    fun stopActiveSound() = onMain {
        autoStop.cancel()
        try { activeRingtone?.stop() } catch (e: Exception) {
            timber.log.Timber.tag("SoundSettingsManager").w(e, "Ses durdurulamadı")
        }
        activeRingtone = null
        activeKind = null
    }

    /** Çalan ses bir ÇAĞRI sesiyse durdurur (çağrı listesi göründü / bildirim kapandı); fiş uyarısına ve önizlemeye dokunmaz. */
    fun stopCallSound() = onMain { if (activeKind == SoundPolicy.KIND_CALL) stopActiveSound() }

    private val handlerScheduler = object : StopScheduler {
        override fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
            val r = Runnable { action() }
            mainHandler.postDelayed(r, delayMs)
            return { mainHandler.removeCallbacks(r) }
        }
    }
    private var alertContext: Context? = null

    /**
     * Çağrı uyarı politikası (CallAlertPolicy): servis ve uygulama içi dinleyici AYNI örneği besler → çift ses yok.
     * Bekleyen çağrı kalmayınca çalan çağrı sesi de durur.
     */
    private val alerts by lazy {
        CallAlertCoordinator(
            clock = System::currentTimeMillis,
            scheduler = handlerScheduler,
            play = { tip -> alertContext?.let { playSoundAndVibrateForCallType(it, tip) } },
            onNoPending = { if (SoundPolicy.shouldStopForCalls(0, activeKind)) stopActiveSound() },
        )
    }

    /** [source] ("fgs" / "app") kaynağının GÜNCEL bekleyen çağrı listesi (boş liste = hiç bekleyen yok). */
    fun updateCallAlerts(context: Context, source: String, calls: List<CallAlertCoordinator.Input>) = onMain {
        alertContext = context.applicationContext
        alerts.update(source, calls)
    }

    fun clearCallAlerts(source: String) = onMain { alerts.clearSource(source) }

    private val FALLBACK_NOTIFICATION_URI: Uri? = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    /**
     * Çan/Ding/Klasik eskiden aynı varsayılan bildirim URI'sini kullanıyordu (üçü özdeş ses).
     * Cihazın sistem bildirim seslerinden birbirinden farklı üç URI seçilir; bulunamazsa
     * varsayılan bildirim sesine düşülür. Sıra deterministik (cursor sırası).
     */
    @Volatile private var distinctNotificationUris: List<Uri>? = null

    private fun notificationUris(context: Context): List<Uri> {
        distinctNotificationUris?.let { return it }
        val result = mutableListOf<Uri>()
        try {
            val rm = RingtoneManager(context.applicationContext)
            rm.setType(RingtoneManager.TYPE_NOTIFICATION)
            val cursor = rm.cursor
            val default = FALLBACK_NOTIFICATION_URI?.let { RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION) }
            while (cursor.moveToNext() && result.size < 3) {
                val uri = rm.getRingtoneUri(cursor.position) ?: continue
                if (uri != default && uri !in result) result.add(uri)
            }
        } catch (e: Exception) {
            timber.log.Timber.tag("SoundSettingsManager").w(e, "Bildirim sesleri listelenemedi")
        }
        distinctNotificationUris = result
        return result
    }

    private fun uriFor(context: Context, soundId: String): Uri? = when (soundId) {
        "sys_ringtone" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        "sys_klasik" -> FALLBACK_NOTIFICATION_URI
        "sys_can" -> notificationUris(context).getOrNull(0) ?: FALLBACK_NOTIFICATION_URI
        "sys_ding" -> notificationUris(context).getOrNull(1) ?: FALLBACK_NOTIFICATION_URI
        "sys_alarm" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        "silent" -> null
        else -> FALLBACK_NOTIFICATION_URI
    }

    /** Görüntü listesi; gerçek URI çalma anında [uriFor] ile çözülür (Context gerekir). */
    val SOUND_OPTIONS = listOf(
        SoundOption("sys_ringtone", "Zil", RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)),
        SoundOption("sys_can", "Çan", FALLBACK_NOTIFICATION_URI),
        SoundOption("sys_ding", "Ding", FALLBACK_NOTIFICATION_URI),
        SoundOption("sys_klasik", "Klasik Bildirim", FALLBACK_NOTIFICATION_URI),
        SoundOption("sys_alarm", "Alarm", RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)),
        SoundOption("silent", "Sessiz", null)
    )

    fun isPlayInSilentMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_PLAY_IN_SILENT, true)

    fun setPlayInSilentMode(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_PLAY_IN_SILENT, enabled) }
    }

    private fun audioUsage(context: Context): Int =
        if (isPlayInSilentMode(context)) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION

    fun getSoundForCallType(context: Context, callType: String): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaultId = when (callType) {
            "garson" -> "sys_ringtone"
            "hesap" -> "sys_can"
            "siparis" -> "sys_ding"
            else -> "sys_klasik"
        }
        val stored = when (callType) {
            "garson" -> prefs.getString(KEY_SOUND_GARSON, defaultId)
            "hesap" -> prefs.getString(KEY_SOUND_HESAP, defaultId)
            "siparis" -> prefs.getString(KEY_SOUND_SIPARIS, defaultId)
            else -> prefs.getString(KEY_SOUND_GARSON, defaultId)
        } ?: defaultId

        // Migration from legacy sound IDs
        val migrated = when (stored) {
            "sound_zil" -> "sys_ringtone"
            "sound_can" -> "sys_can"
            "sound_ding" -> "sys_ding"
            "sound_alarm" -> "sys_alarm"
            "sound_klasik" -> "sys_klasik"
            else -> stored
        }

        if (migrated != stored) {
            setSoundForCallType(context, callType, migrated)
        }

        return migrated
    }

    fun setSoundForCallType(context: Context, callType: String, soundId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = when (callType) {
            "garson" -> KEY_SOUND_GARSON
            "hesap" -> KEY_SOUND_HESAP
            "siparis" -> KEY_SOUND_SIPARIS
            else -> KEY_SOUND_GARSON
        }
        prefs.edit { putString(key, soundId) }
    }

    fun getVolume(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_VOLUME, 80)
    }

    fun setVolume(context: Context, volume: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putInt(KEY_VOLUME, volume.coerceIn(0, 100)) }
    }

    fun isVibrationEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_VIBRATION, true)
    }

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putBoolean(KEY_VIBRATION, enabled) }
    }

    private fun showToast(context: Context, text: String, length: Int = Toast.LENGTH_SHORT) {
        try {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context.applicationContext, text, length).show()
            }
        } catch (_: Exception) {}
    }

    fun playSoundById(context: Context, soundId: String, volume: Int, kind: String = SoundPolicy.KIND_PREVIEW) {
        if (soundId == "silent" || volume <= 0) {
            return
        }

        val soundUri: Uri? = uriFor(context, soundId)

        if (soundUri == null) {
            timber.log.Timber.tag("SoundSettingsManager").e("soundUri null for soundId: $soundId")
            showToast(context, "Seçilen ses dosyası bulunamadı", Toast.LENGTH_SHORT)
            return
        }

        try {
            stopActiveSound()

            val ringtone = RingtoneManager.getRingtone(context, soundUri)
            if (ringtone == null) {
                timber.log.Timber.tag("SoundSettingsManager").e("RingtoneManager.getRingtone returned null for uri $soundUri")
                showToast(context, "Ses çalınamadı", Toast.LENGTH_SHORT)
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.volume = (volume / 100f).coerceIn(0f, 1f)
            }
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(audioUsage(context))
                .build()

            activeRingtone = ringtone
            activeKind = kind
            ringtone.play()
            // Azami süre: yeni ses gelince eski zamanlayıcı iptal edilir (stopActiveSound yukarıda).
            autoStop.start { stopActiveSound() }
        } catch (e: Exception) {
            timber.log.Timber.tag("SoundSettingsManager").e(e, "Error in playSoundById for sound $soundId")
            showToast(context, "Ses çalınırken bir sorun oluştu", Toast.LENGTH_SHORT)
        }
    }

    fun isTicketAlertsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_TICKET_ALERTS, true)

    fun setTicketAlertsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_TICKET_ALERTS, enabled) }
    }

    /** Fiş uyarısı (tek ses+titreşim): anahtar kapalıysa sessiz. Ses/hacim/titreşim ayarları "siparis" sesiyle aynı. */
    fun playTicketAlert(context: Context) {
        if (!isTicketAlertsEnabled(context)) return
        playSoundAndVibrateForCallType(context, "siparis", SoundPolicy.KIND_TICKET)
    }

    fun playSoundAndVibrateForCallType(context: Context, callType: String, kind: String = SoundPolicy.KIND_CALL) {
        try {
            val soundId = getSoundForCallType(context, callType)
            val volume = getVolume(context)
            val vibration = isVibrationEnabled(context)

            if (soundId != "silent" && volume > 0) {
                playSoundById(context, soundId, volume, kind)
            }

            if (vibration) {
                vibrateDevice(context)
            }
        } catch (e: Exception) {
            timber.log.Timber.tag("SoundSettingsManager").e(e, "Error in playSoundAndVibrateForCallType")
            showToast(context, "Bildirim testi sırasında hata oluştu", Toast.LENGTH_SHORT)
        }
    }

    fun vibrateDevice(context: Context) {
        try {
            val usage = audioUsage(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                val vUsage = if (usage == AudioAttributes.USAGE_ALARM) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_NOTIFICATION
                vibratorManager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE),
                    VibrationAttributes.createForUsage(vUsage)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE), attrs)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(500)
                }
            }
        } catch (e: Exception) {
            timber.log.Timber.tag("SoundSettingsManager").e(e, "Titreşim hatası")
        }
    }
}
