package com.example.service

import com.example.utils.CallStatus
import com.example.utils.safeString
import com.example.utils.safeTimestamp
import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.utils.FormatUtils
import com.example.utils.SoundSettingsManager
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class CallsForegroundService : Service() {

    private var listenerRegistration: ListenerRegistration? = null
    private var announcementListenerRegistration: ListenerRegistration? = null
    private var directAnnouncementListenerRegistration: ListenerRegistration? = null
    private val serviceStartTime = System.currentTimeMillis()
    private val activeNotifications = mutableSetOf<String>()
    /** Bekleyen çağrı kimlikleri (yeni olsun olmasın): hiç kalmayınca çalan çağrı sesi durdurulur. */
    private val pendingCallIds = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE)
        val branchId = prefs.getString("branch_id", "") ?: ""

        // Show persistent notification to keep service alive
        val mainPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val persistentNotification = NotificationCompat.Builder(this, CHANNEL_STATUS_ID)
            .setContentTitle("QR Servis Çalışıyor")
            .setContentText("Masalardan gelen çağrılar dinleniyor.")
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentIntent(mainPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        // Start as foreground service
        // Android 15: dataSync süresi (6 saat/24 saat) dolduysa START_STICKY yeniden başlatması
        // ForegroundServiceStartNotAllowedException fırlatır; uygulama çökmesin, servis dursun.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_FOREGROUND_ID,
                    persistentNotification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_FOREGROUND_ID, persistentNotification)
            }
        } catch (e: Exception) {
            timber.log.Timber.tag("CallsFGS").w(e, "startForeground reddedildi")
            stopSelf()
            return START_NOT_STICKY
        }

        if (branchId.isNotEmpty()) {
            startListening(branchId)
        } else {
            stopSelf()
        }

        return START_STICKY
    }

    private fun startListening(branchId: String) {
        listenerRegistration?.remove()

        val db = FirebaseFirestore.getInstance()
        // Son 24 saat (createdAt). Eskiden şubenin tüm çağrı geçmişi okunuyordu.
        // İndeks: calls (branchId ASC, createdAt ASC).
        val since = com.google.firebase.Timestamp(java.util.Date(CallStatus.liveWindowStartMs()))
        listenerRegistration = db.collection("calls")
            .whereEqualTo("branchId", branchId)
            .whereGreaterThanOrEqualTo("createdAt", since)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener

                for (dc in snapshots.documentChanges) {
                    val doc = dc.document
                    val callId = doc.id
                    val masaNo = doc.safeString("masaNo") ?: ""
                    val tip = doc.safeString("tip") ?: ""
                    val durum = doc.safeString("durum") ?: ""
                    val createdAt = doc.safeTimestamp("createdAt")

                    @Suppress("UNCHECKED_CAST")
                    val itemsList = doc.get("items") as? List<Map<String, Any>>
                    val itemCount = itemsList?.size ?: 0

                    val isNew = if (createdAt != null) {
                        createdAt.toDate().time >= serviceStartTime
                    } else {
                        false
                    }

                    if (dc.type != DocumentChange.Type.REMOVED && CallStatus.isPending(durum)) pendingCallIds.add(callId)
                    else pendingCallIds.remove(callId)

                    when (dc.type) {
                        DocumentChange.Type.ADDED -> {
                            if (CallStatus.isPending(durum) && isNew) {
                                showCallNotification(callId, masaNo, tip, itemCount)
                            }
                        }
                        DocumentChange.Type.MODIFIED -> {
                            // Bekliyor dışındaki her durumda (onaylandi, WP'nin hazirlaniyor/serviste/
                            // tamamlandi'si, iptal) çağrı bildirimi kaldırılır. Eskiden yalnızca
                            // onaylandi'de kalkıyordu; WP'den işlenen çağrıların bildirimi asılı kalıyordu.
                            if (!CallStatus.isPending(durum)) {
                                cancelCallNotification(callId)
                            } else if (!activeNotifications.contains(callId) && isNew) {
                                showCallNotification(callId, masaNo, tip, itemCount)
                            }
                        }
                        DocumentChange.Type.REMOVED -> {
                            cancelCallNotification(callId)
                        }
                    }
                }
                // Çağrı onaylandı/iptal edildi (bu cihazdan veya başka cihazdan): bekleyen kalmadıysa ses dursun.
                SoundSettingsManager.onPendingCallsChanged(pendingCallIds.size)
            }

        // Listen for announcements in real-time
        val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""
        announcementListenerRegistration?.remove()
        directAnnouncementListenerRegistration?.remove()

        val branchFilterList = if (branchId.isNotEmpty() && branchId != "all") listOf(branchId, "all") else listOf("all")
        announcementListenerRegistration = db.collection("announcements")
            .whereIn("branchId", branchFilterList)
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener
                for (dc in snapshots.documentChanges) {
                    if (dc.type == DocumentChange.Type.ADDED) {
                        val doc = dc.document
                        val senderUid = doc.getString("senderUid") ?: ""
                        // Do not notify self for announcements sent by the current user
                        if (senderUid.isNotEmpty() && senderUid == currentUid) {
                            continue
                        }

                        val createdAt = doc.getTimestamp("createdAt")
                        val isNew = createdAt != null && createdAt.toDate().time >= serviceStartTime
                        val targetType = doc.getString("targetType") ?: "all"
                        val targetUserUid = doc.getString("targetUserUid") ?: doc.getString("targetUserId") ?: ""
                        @Suppress("UNCHECKED_CAST")
                        val readUids = doc.get("readUids") as? List<String> ?: emptyList()

                        val isForMe = targetType == "all" || targetType == "all_staff" || targetType == "branch" || targetUserUid == currentUid
                        val isUnread = !readUids.contains(currentUid)

                        if (isNew && isForMe && isUnread && !activeNotifications.contains(doc.id)) {
                            val title = doc.getString("title") ?: "Duyuru"
                            val message = doc.getString("message") ?: ""
                            val senderName = doc.getString("senderName") ?: "Yönetim"
                            val senderRole = doc.getString("senderRole") ?: "mudur"
                            val docBranchId = doc.getString("branchId") ?: ""
                            val isManagement = com.example.utils.Roles.isManagementAnnouncement(senderRole, targetType, docBranchId)
                            val sourceCategory = if (isManagement) "Yönetim Duyurusu" else "Müdür Duyurusu"
                            showAnnouncementNotification(doc.id, title, message, senderName, sourceCategory)
                        }
                    }
                }
            }

        // Direct user announcement listener (e.g. personal announcements from admin/manager)
        if (currentUid.isNotEmpty()) {
            directAnnouncementListenerRegistration = db.collection("announcements")
                .whereEqualTo("targetUserUid", currentUid)
                .whereEqualTo("active", true)
                .addSnapshotListener { snapshots, error ->
                    if (error != null || snapshots == null) return@addSnapshotListener
                    for (dc in snapshots.documentChanges) {
                        if (dc.type == DocumentChange.Type.ADDED) {
                            val doc = dc.document
                            val senderUid = doc.getString("senderUid") ?: ""
                            // Do not notify self for announcements sent by the current user
                            if (senderUid.isNotEmpty() && senderUid == currentUid) {
                                continue
                            }

                            val createdAt = doc.getTimestamp("createdAt")
                            val isNew = createdAt != null && createdAt.toDate().time >= serviceStartTime
                            @Suppress("UNCHECKED_CAST")
                            val readUids = doc.get("readUids") as? List<String> ?: emptyList()

                            if (isNew && !readUids.contains(currentUid) && !activeNotifications.contains(doc.id)) {
                                val title = doc.getString("title") ?: "Özel Duyuru"
                                val message = doc.getString("message") ?: ""
                                val senderName = doc.getString("senderName") ?: "Yönetim"
                                val senderRole = doc.getString("senderRole") ?: "mudur"
                                val docBranchId = doc.getString("branchId") ?: ""
                                val targetType = doc.getString("targetType") ?: "user"
                                val isManagement = com.example.utils.Roles.isManagementAnnouncement(senderRole, targetType, docBranchId)
                                val sourceCategory = if (isManagement) "Yönetim Duyurusu" else "Müdür Duyurusu"
                                showAnnouncementNotification(doc.id, title, message, senderName, sourceCategory)
                            }
                        }
                    }
                }
        }
    }

    private fun showAnnouncementNotification(
        announcementId: String,
        title: String,
        message: String,
        senderName: String,
        sourceCategory: String = "Duyuru"
    ) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "announcements")
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            announcementId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ANNOUNCEMENT_ID)
            .setContentTitle("📢 $sourceCategory: $title")
            .setContentText("$senderName: $message")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(announcementId.hashCode(), notification)
        activeNotifications.add(announcementId)
    }

    private fun showCallNotification(callId: String, masaNo: String, tip: String, itemCount: Int = 0) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            callId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val formattedMasa = FormatUtils.formatMasaTitle(masaNo)
        val (title, message) = when (tip) {
            "siparis" -> "$formattedMasa — Yeni Sipariş" to "$itemCount ürün"
            "hesap" -> formattedMasa to "Hesap istiyor"
            else -> formattedMasa to "Garson çağırıyor"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_CALL_ID)
            .setContentTitle(title)
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(pendingIntent)
            .setSound(null)
            .setVibrate(longArrayOf(0L))
            .setAutoCancel(true)
            // Bildirim kaydırılıp kapatılınca çalan çağrı sesi de susar.
            .setDeleteIntent(PendingIntent.getBroadcast(
                this, callId.hashCode(), Intent(this, CallSoundStopReceiver::class.java).setPackage(packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            ))
            .build()

        notificationManager.notify(callId.hashCode(), notification)
        activeNotifications.add(callId)

        // Play custom notification sound & vibration according to user settings
        SoundSettingsManager.playSoundAndVibrateForCallType(this, tip)
    }

    private fun cancelCallNotification(callId: String) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(callId.hashCode())
        activeNotifications.remove(callId)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Status channel for persistent notification
            val statusChannel = NotificationChannel(
                CHANNEL_STATUS_ID,
                "QR Servis Durumu",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Uygulamanın arka planda çalıştığını belirtir."
            }
            notificationManager.createNotificationChannel(statusChannel)

            // Call channel for active notifications (silent sound so MediaPlayer plays custom sound)
            val callChannel = NotificationChannel(
                CHANNEL_CALL_ID,
                "Masalardan Çağrılar",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Yeni garson veya hesap çağrılarını bildirir."
                enableLights(true)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(callChannel)

            // Announcement channel for Manager -> Waiter operations announcements (distinct from calls)
            val announcementChannel = NotificationChannel(
                CHANNEL_ANNOUNCEMENT_ID,
                "Müdür Duyuruları",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Müdürlerden personele operasyon duyuruları."
                enableLights(true)
            }
            notificationManager.createNotificationChannel(announcementChannel)

            // Sistem uyarıları (ör. Android 15 süre sınırı): varsayılan ses + titreşim.
            val systemAlertsChannel = NotificationChannel(
                CHANNEL_SYSTEM_ALERTS_ID,
                "Sistem uyarıları",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(systemAlertsChannel)
        }
    }

    // Android 15+: dataSync günlük süre sınırı doldu. Sistem birkaç saniye içinde stopSelf bekler;
    // aksi halde ANR/çökme. Dinleyiciler onDestroy'da kapanır; kullanıcıya bildirim gösterilir.
    override fun onTimeout(startId: Int, fgsType: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(
            NOTIFICATION_TIMEOUT_ID,
            NotificationCompat.Builder(this, CHANNEL_SYSTEM_ALERTS_ID)
                .setContentTitle("Çağrı dinleme durdu")
                .setContentText("Android arka plan süre sınırı doldu. Devam etmek için uygulamayı açın.")
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
        )
        stopSelf()
    }

    override fun onDestroy() {
        SoundSettingsManager.stopActiveSound()
        listenerRegistration?.remove()
        announcementListenerRegistration?.remove()
        directAnnouncementListenerRegistration?.remove()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_STATUS_ID = "com.aistudio.qrservis.pqwtzm.durum_kanali"
        const val CHANNEL_CALL_ID = "com.aistudio.qrservis.pqwtzm.cagri_kanali"
        const val CHANNEL_ANNOUNCEMENT_ID = "com.aistudio.qrservis.pqwtzm.duyuru_kanali"
        const val NOTIFICATION_FOREGROUND_ID = 9991
        const val CHANNEL_SYSTEM_ALERTS_ID = "system_alerts"
        const val NOTIFICATION_TIMEOUT_ID = 9992
    }
}
