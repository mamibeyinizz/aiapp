package com.example.utils

/**
 * F8: fiş bildirimi (FCM data mesajı) → gösterim kararı. Saf; servis ve testler kullanır.
 * Gönderen: functions/src/ticketPush.ts. Tüm data değerleri string.
 */
object TicketPush {
    const val TYPE_NEW = "ticket_new"
    const val TYPE_READY = "ticket_ready"
    const val CHANNEL_NEW = "orders_new"
    const val CHANNEL_READY = "orders_ready"
    const val EXTRA_TARGET = "push_target"
    const val TARGET_STATION = "station"
    const val TARGET_KOMI = "komi"
    const val TARGET_MY_TICKETS = "my_tickets"
    const val TARGET_HOME = "home"

    /** Cihazda şu an oturum açık kullanıcı (ortak tablette eski token koruması için). */
    data class Session(val uid: String, val role: String, val branchId: String)

    data class Spec(val channelId: String, val title: String, val text: String, val tag: String, val target: String)

    sealed interface Decision {
        /** Fiş mesajı değil: mevcut (duyuru) yolu işler. */
        data object NotTicket : Decision
        data class Ignore(val reason: String) : Decision
        data class Show(val spec: Spec) : Decision
    }

    fun isTicketMessage(data: Map<String, String>): Boolean = data["type"]?.startsWith("ticket_") == true

    fun decide(
        data: Map<String, String>,
        session: Session?,
        ordersEnabled: Boolean,
        alertsEnabled: Boolean,
        suppressed: (String) -> Boolean,
    ): Decision {
        if (!isTicketMessage(data)) return Decision.NotTicket
        if (!ordersEnabled) return Decision.Ignore("bayrak kapalı")
        val type = data["type"].orEmpty()
        if (type != TYPE_NEW && type != TYPE_READY) return Decision.Ignore("bilinmeyen tür")
        if (session == null || session.uid.isBlank() || session.role.isBlank()) return Decision.Ignore("oturum yok")
        if (data["branchId"].orEmpty() != session.branchId) return Decision.Ignore("şube farklı")
        if (!targets(data["hedef"].orEmpty(), session)) return Decision.Ignore("hedef bu kullanıcı değil")
        if (!alertsEnabled) return Decision.Ignore("anahtar kapalı")
        if (suppressed(type)) return Decision.Ignore("ön planda uygulama içi ses var")
        val masa = data["masaAd"].orEmpty().ifBlank { "Masa" }
        val ist = TicketStatus.istasyonLabel(data["istasyon"].orEmpty())
        val ozet = data["ozet"].orEmpty()
        val tag = data["ticketId"].orEmpty()
        return Decision.Show(
            if (type == TYPE_NEW) Spec(CHANNEL_NEW, "$masa · $ist — yeni fiş", ozet, tag, TARGET_STATION)
            else Spec(CHANNEL_READY, "$masa · $ist hazır", ozet, tag, readyTarget(session.role))
        )
    }

    /** "rol:mutfak" → rol eşleşmeli; "uid:x" → uid eşleşmeli; başka biçim → gösterme. */
    internal fun targets(hedef: String, s: Session): Boolean = when {
        hedef.startsWith("rol:") -> hedef.removePrefix("rol:") == s.role
        hedef.startsWith("uid:") -> hedef.removePrefix("uid:") == s.uid
        else -> false
    }

    internal fun readyTarget(role: String): String = when (role) {
        Roles.KOMI -> TARGET_KOMI
        Roles.GARSON -> TARGET_MY_TICKETS
        else -> TARGET_HOME
    }
}
