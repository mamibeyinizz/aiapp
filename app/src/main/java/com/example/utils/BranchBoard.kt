package com.example.utils

import com.example.data.Ticket

/** F4: şube geneli fiş dinleyicisi penceresi (createdAt >= şimdi−12 sa; QR onay bekleyen sorgusu da aynı). */
object BranchWindow {
    const val WINDOW_MS = 12 * 60 * 60_000L
    const val REQUERY_MS = 15 * 60_000L
    const val TICKET_LIMIT = 200
    const val PENDING_QR_LIMIT = 50
    /** F7: açık siparişler dinleyicisi (pencere YOK: 24 sa+ unutulmuş masalar da görünmeli). */
    const val OPEN_ORDER_LIMIT = 200

    fun cutoffMs(nowMs: Long): Long = nowMs - WINDOW_MS
}

private fun Ticket.createdMs(): Long? = createdAt?.toDate()?.time
private fun Ticket.hazirMs(): Long? = hazirAt?.toDate()?.time

/** Komi kuyruğu: yalnızca hazır fişler, en eski hazır üstte (hazirAt yoksa en sona). */
object KomiQueue {
    fun order(tickets: List<Ticket>): List<Ticket> =
        tickets.filter { it.durum == TicketStatus.HAZIR }
            .sortedWith(compareBy<Ticket> { it.hazirMs() == null }.thenBy { it.hazirMs() ?: 0L }.thenBy { it.id })

    /** Hazır fişin teslim bekleme süresi (ms); hazirAt yoksa createdAt, o da yoksa 0. */
    fun waitMs(t: Ticket, nowMs: Long): Long {
        val from = t.hazirMs() ?: t.createdMs() ?: return 0L
        return (nowMs - from).coerceAtLeast(0L)
    }
}

/** Fişin ekrandaki aciliyeti: hazırda 5/10 dk (teslim bekleme), diğerlerinde istasyon eşikleri (oluşturulmadan beri). */
object TicketUrgency {
    fun level(t: Ticket, nowMs: Long): UrgencyLevel = when (t.durum) {
        TicketStatus.HAZIR -> StationUrgency.hazirLevel(KomiQueue.waitMs(t, nowMs))
        TicketStatus.YENI, TicketStatus.HAZIRLANIYOR -> {
            val c = t.createdMs()
            if (c == null) UrgencyLevel.NORMAL else StationUrgency.level(t.istasyon, (nowMs - c).coerceAtLeast(0L))
        }
        else -> UrgencyLevel.NORMAL
    }
}

/** F7: açık sipariş (orders.durum == "acik"); masa görünümünde fişi kalmamış masaları da gösterir (hesap için). */
data class OpenOrder(
    val id: String,
    val tableId: String,
    val masaAd: String,
    val createdAtMs: Long?,
    /** 24 sa'ten uzun açık kaldı (zamanlanmış temizlik işaretler): müdür panosunda "unutulmuş masa". */
    val acikKaldi: Boolean,
)

/** Masa özeti (garson + müdür): masa başına açık fişler ve açık siparişler. */
data class TableSummary(
    val key: String,
    val masaAd: String,
    val yeni: Int,
    val hazirlaniyor: Int,
    val hazir: Int,
    /** En eski AÇIK fişin beklemesi (ms); createdAt'i olmayan fiş sayılmaz. null → bilinmiyor. */
    val oldestWaitMs: Long?,
    val hasQr: Boolean,
    val tickets: List<Ticket>,
    /** Hesap için masa kimliği (boş → hesap düğmesi yok). */
    val tableId: String = "",
    val acikSiparis: Int = 0,
    /** En eski AÇIK fişin oluşturulma anı (ms): kart bekleme süresini paylaşılan saatten kendisi hesaplar. */
    val oldestCreatedMs: Long? = null,
    val acikKaldi: Boolean = false,
) {
    val total: Int get() = yeni + hazirlaniyor + hazir
    val canBill: Boolean get() = tableId.isNotBlank() && acikSiparis > 0
}

object TableSummaries {
    private val OPEN = setOf(TicketStatus.YENI, TicketStatus.HAZIRLANIYOR, TicketStatus.HAZIR)

    /**
     * Fişleri masaya göre gruplar (tableId; yoksa masaAd). Sıra: önce teslim bekleyen (hazır) fişi olan masalar,
     * sonra en uzun bekleyen, sonra masa adı. `olusturanUid`'e BAKILMAZ: WP panelinden onaylanan QR fişleri
     * (olusturanUid = WP numarası) dahil şubenin tüm açık fişleri görünür.
     */
    fun build(tickets: List<Ticket>, nowMs: Long, orders: List<OpenOrder> = emptyList()): List<TableSummary> {
        val byTable = orders.filter { it.tableId.isNotBlank() }.groupBy { it.tableId }
        val fromTickets = tickets.filter { it.durum in OPEN }
            .groupBy { it.tableId.ifBlank { it.masaAd } }
            .map { (key, list) ->
                val oldest = list.mapNotNull { it.createdMs() }.minOrNull()
                val tableId = list.firstOrNull { it.tableId.isNotBlank() }?.tableId.orEmpty()
                val own = byTable[tableId].orEmpty()
                TableSummary(
                    key = key,
                    tableId = tableId, acikSiparis = own.size, acikKaldi = own.any { it.acikKaldi },
                    masaAd = list.firstOrNull { it.masaAd.isNotBlank() }?.masaAd ?: key,
                    yeni = list.count { it.durum == TicketStatus.YENI },
                    hazirlaniyor = list.count { it.durum == TicketStatus.HAZIRLANIYOR },
                    hazir = list.count { it.durum == TicketStatus.HAZIR },
                    oldestWaitMs = oldest?.let { (nowMs - it).coerceAtLeast(0L) },
                    oldestCreatedMs = oldest,
                    hasQr = list.any { QrTicket.isQr(it.kaynak) },
                    tickets = list.sortedWith(compareBy<Ticket> { it.createdMs() ?: Long.MAX_VALUE }.thenBy { it.id })
                )
            }
        // Fişi kalmamış (hepsi teslim) ama açık siparişi olan masalar: hesap bekler.
        val seen = fromTickets.map { it.tableId }.toSet()
        val orderOnly = byTable.filterKeys { it !in seen }.map { (tableId, own) ->
            TableSummary(
                key = tableId, masaAd = own.firstOrNull { it.masaAd.isNotBlank() }?.masaAd ?: tableId,
                yeni = 0, hazirlaniyor = 0, hazir = 0, oldestWaitMs = null, hasQr = false, tickets = emptyList(),
                tableId = tableId, acikSiparis = own.size, acikKaldi = own.any { it.acikKaldi },
            )
        }
        return (fromTickets + orderOnly).sortedWith(
            compareByDescending<TableSummary> { it.hazir > 0 }
                .thenByDescending { it.oldestWaitMs ?: -1L }
                .thenBy { it.masaAd }
        )
    }

    /** Müdür panosu: 24 sa'ten uzun açık kalan siparişi olan masalar (sunucu işaretler: acikKaldi). */
    fun forgotten(orders: List<OpenOrder>): List<Pair<String, Int>> =
        orders.filter { it.acikKaldi }.groupBy { it.masaAd.ifBlank { it.tableId } }.map { (ad, l) -> ad to l.size }.sortedBy { it.first }
}

/** Müdür panosu sayaçları ve dikkat gerektiren fişler. */
data class StationCounts(val istasyon: String, val yeni: Int, val hazirlaniyor: Int, val hazir: Int, val gecikti: Int)

object ManagerBoard {
    val STATIONS = listOf("mutfak", "bar")

    fun counts(tickets: List<Ticket>, nowMs: Long): List<StationCounts> = STATIONS.map { ist ->
        val own = tickets.filter { it.istasyon == ist }
        StationCounts(
            istasyon = ist,
            yeni = own.count { it.durum == TicketStatus.YENI },
            hazirlaniyor = own.count { it.durum == TicketStatus.HAZIRLANIYOR },
            hazir = own.count { it.durum == TicketStatus.HAZIR },
            gecikti = own.count { TicketUrgency.level(it, nowMs) == UrgencyLevel.URGENT }
        )
    }

    /** Dikkat (≥ dikkat eşiği) ve gecikmiş fişler; en uzun bekleyen üstte. Yeni/hazırlanıyor: oluşturulmadan beri, hazır: teslim bekleme. */
    fun overdue(tickets: List<Ticket>, nowMs: Long): List<Ticket> =
        tickets.filter { it.durum in setOf(TicketStatus.YENI, TicketStatus.HAZIRLANIYOR, TicketStatus.HAZIR) }
            .filter { TicketUrgency.level(it, nowMs) != UrgencyLevel.NORMAL }
            .sortedByDescending { if (it.durum == TicketStatus.HAZIR) KomiQueue.waitMs(it, nowMs) else (it.createdMs()?.let { c -> nowMs - c } ?: 0L) }
}

/** Onay bekleyen QR siparişi (orders.durum == "onay_bekliyor"). */
data class PendingQrOrder(
    val id: String,
    val masaAd: String,
    val createdAtMs: Long?,
    val kalemSayisi: Int,
    val uyariliSayisi: Int,
    val musteriNotu: String
) {
    fun waitMs(nowMs: Long): Long? = createdAtMs?.let { (nowMs - it).coerceAtLeast(0L) }
}
