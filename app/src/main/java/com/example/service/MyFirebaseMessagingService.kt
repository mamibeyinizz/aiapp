package com.example.service

import androidx.core.content.edit
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class MyFirebaseMessagingService : FirebaseMessagingService() {

    // firebase-messaging 25.1.0 bu API'yi deprecated işaretledi ama sınıfta yerine geçen bir API yok;
    // token yenileme hâlâ bu callback ile geliyor. Kaldırılırsa AUDIT.md'deki notu takip edin.
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        try {
            timber.log.Timber.tag("FCM").d("Yeni FCM token alındı")
            val prefs = getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE)
            prefs.edit { putString("fcm_token", token) }

            val currentUser = FirebaseAuth.getInstance().currentUser
            if (currentUser != null && token.isNotEmpty()) {
                FirebaseFirestore.getInstance().collection("users")
                    .document(currentUser.uid)
                    .update("fcmToken", token)
                    .addOnSuccessListener {
                        timber.log.Timber.tag("FCM").d("FCM token Firestore'a yazıldı")
                    }
                    .addOnFailureListener { e ->
                        timber.log.Timber.tag("FCM").d("Failed to update FCM token in Firestore: ${e.message}")
                    }
            }
        } catch (e: Exception) {
            timber.log.Timber.tag("FCM").d("Error handling onNewToken: ${e.message}")
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        timber.log.Timber.tag("FCM").d("FCM mesajı alındı")

        // F8: fiş bildirimleri (type=ticket_*). Bilinmeyen/başka tür → aşağıdaki mevcut duyuru yolu (geriye uyum).
        if (com.example.utils.TicketPush.isTicketMessage(remoteMessage.data)) {
            handleTicketMessage(remoteMessage.data)
            return
        }

        val rawRole = remoteMessage.data["senderRole"] ?: remoteMessage.data["source"] ?: ""
        val targetType = remoteMessage.data["targetType"] ?: ""
        val branchId = remoteMessage.data["branchId"] ?: ""
        val isManagement = com.example.utils.Roles.isManagementAnnouncement(rawRole, targetType, branchId)
        val sourceCategory = if (isManagement) "Yönetim Duyurusu" else "Müdür Duyurusu"

        val rawTitle = remoteMessage.data["title"] ?: remoteMessage.notification?.title
        val title = if (!rawTitle.isNullOrBlank()) {
            if (rawTitle.contains("Duyuru", ignoreCase = true)) rawTitle else "$sourceCategory: $rawTitle"
        } else {
            sourceCategory
        }

        val message = remoteMessage.data["message"]
            ?: remoteMessage.notification?.body
            ?: "Yeni bir operasyon duyurusu var."

        showAnnouncementNotification(title, message, remoteMessage.messageId)
    }

    private fun handleTicketMessage(data: Map<String, String>) {
        val prefs = getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE)
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val session = if (uid == null) null else com.example.utils.TicketPush.Session(
            uid = uid, role = prefs.getString("rol", "") ?: "", branchId = prefs.getString("branch_id", "") ?: ""
        )
        val decision = com.example.utils.TicketPush.decide(
            data, session,
            ordersEnabled = com.example.utils.FeatureFlags.ORDERS_ENABLED,
            alertsEnabled = com.example.utils.SoundSettingsManager.isTicketAlertsEnabled(this),
            suppressed = com.example.utils.AppForeground::suppresses,
        )
        when (decision) {
            is com.example.utils.TicketPush.Decision.Show -> showTicketNotification(decision.spec)
            is com.example.utils.TicketPush.Decision.Ignore -> timber.log.Timber.tag("FCM").d("Fiş bildirimi gösterilmedi: ${decision.reason}")
            com.example.utils.TicketPush.Decision.NotTicket -> Unit
        }
    }

    private fun showTicketNotification(spec: com.example.utils.TicketPush.Spec) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createTicketChannels(nm)
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(com.example.utils.TicketPush.EXTRA_TARGET, spec.target)
        }
        val pi = PendingIntent.getActivity(
            this, spec.tag.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, spec.channelId)
            .setContentTitle(spec.title)
            .setContentText(spec.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(spec.text))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        // Etiket = ticketId: aynı fişin yeni/hazır bildirimleri kanal bazında tek satır.
        nm.notify(spec.tag, spec.channelId.hashCode(), n)
    }

    /** "Yeni fiş" / "Hazır fiş": ayrı, yüksek önem, sesli (varsayılan ses; sonrası kullanıcının — Android kanal sesi). */
    private fun createTicketChannels(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        nm.createNotificationChannel(NotificationChannel(
            com.example.utils.TicketPush.CHANNEL_NEW, "Yeni fiş", NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Mutfak/bar: istasyonunuza yeni fiş geldiğinde."; enableVibration(true) })
        nm.createNotificationChannel(NotificationChannel(
            com.example.utils.TicketPush.CHANNEL_READY, "Hazır fiş", NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Garson/komi: fiş hazır olduğunda."; enableVibration(true) })
    }

    private fun showAnnouncementNotification(title: String, message: String, messageId: String?) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createAnnouncementChannel(notificationManager)

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "announcements")
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CallsForegroundService.CHANNEL_ANNOUNCEMENT_ID)
            .setContentTitle(title)
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        // Eski: currentTimeMillis % 100000 → ~100 sn'de bir aynı id, önceki duyuruyu eziyordu.
        // FGS'in çağrı (callId.hashCode) ve sabit (9991/9992) id'leriyle çakışma olasılığı ihmal edilebilir.
        val notificationId = (messageId ?: System.nanoTime().toString()).hashCode()
        notificationManager.notify(notificationId, notification)
    }

    private fun createAnnouncementChannel(notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CallsForegroundService.CHANNEL_ANNOUNCEMENT_ID,
                "Müdür Duyuruları",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Müdürlerden personele iletilen operasyon duyuruları."
                enableLights(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }
}
