package com.example.utils

/**
 * Çağrı uyarısı (ses + titreşim) kararı — saf, Android bağımlılığı yok.
 *
 * Kurallar:
 * - Her çağrı sesi en çok [MAX_PLAY_MS] (SoundPolicy.MAX_PLAY_MS ile aynı).
 * - Bir çağrı [REMIND_AFTER_MS] sonra hâlâ bekliyorsa BİR kez hatırlatma; sonra bir daha çalmaz.
 * - İki ses arası en az [MIN_GAP_MS]. Bu pencerede gelen YENİ çağrılar ayrı ses çalmaz (açılış sesi o pencerenin
 *   sesi sayılır). Penceredeki HATIRLATMALAR ertelenir ve pencere bitince tek sesle birleşir.
 * - Titreşim sesle aynı karara bağlıdır (çalan = ses + titreşim).
 */
object CallAlertPolicy {
    const val MAX_PLAY_MS = SoundPolicy.MAX_PLAY_MS
    const val MIN_GAP_MS = 5_000L
    const val REMIND_AFTER_MS = 30_000L

    /** [alertable]=false: servis/uygulama açılmadan önce oluşmuş çağrı → ses/hatırlatma yok (yalnız ekranda). */
    data class PendingCall(val id: String, val tip: String, val firstSeenMs: Long, val alertable: Boolean = true)

    data class State(
        val lastSoundMs: Long? = null,
        /** Açılış sesi çalındı VEYA pencereye emildi. */
        val initialDone: Set<String> = emptySet(),
        val reminded: Set<String> = emptySet(),
    )

    data class Decision(
        val play: Boolean,
        /** Bu sesi tetikleyen çağrılar (açılış + hatırlatma), girdi sırasıyla. */
        val playIds: List<String>,
        val state: State,
        /** Bir sonraki değerlendirme zamanı (hatırlatma vadesi veya kısma penceresi sonu); yoksa null. */
        val nextCheckAtMs: Long?,
    )

    fun decide(nowMs: Long, pending: List<PendingCall>, state: State): Decision {
        val ids = pending.mapTo(HashSet()) { it.id }
        var initialDone = state.initialDone.filterTo(HashSet()) { it in ids }   // onay/iptal → plan düşer
        var reminded = state.reminded.filterTo(HashSet()) { it in ids }
        var last = state.lastSoundMs

        val alertable = pending.filter { it.alertable }
        val fresh = alertable.filter { it.id !in initialDone }
        val due = alertable.filter {
            it.id in initialDone && it.id !in reminded && nowMs - it.firstSeenMs >= REMIND_AFTER_MS
        }
        val gapOk = last == null || nowMs - last >= MIN_GAP_MS

        var play = false
        var playIds = emptyList<String>()
        if (fresh.isNotEmpty() || due.isNotEmpty()) {
            if (gapOk) {
                play = true
                playIds = (fresh + due).map { it.id }
                initialDone.addAll(fresh.map { it.id })
                reminded.addAll(due.map { it.id })
                last = nowMs
            } else {
                // Pencere içi yeni çağrı: ayrı ses yok, o pencerenin sesi sayılır. Vadesi gelen hatırlatma ertelenir.
                initialDone.addAll(fresh.map { it.id })
            }
        }

        var next: Long? = null
        fun cand(t: Long) { if (next == null || t < next!!) next = t }
        alertable.forEach {
            if (it.id in initialDone && it.id !in reminded) {
                val dueAt = it.firstSeenMs + REMIND_AFTER_MS
                // Vadesi geçmiş ama pencerede bekleyen hatırlatma: pencere sonunda.
                cand(if (dueAt > nowMs) dueAt else (last ?: nowMs) + MIN_GAP_MS)
            }
        }
        return Decision(play, playIds, State(last, initialDone, reminded), next)
    }
}

/** Bildirim çekmecesi özeti (tek bildirim). */
object CallSummary {
    data class Item(val masa: String, val tip: String, val itemCount: Int = 0)
    data class Text(val title: String, val body: String)

    private const val MAX_LISTED = 4

    fun format(items: List<Item>): Text? {
        if (items.isEmpty()) return null
        if (items.size == 1) {
            val c = items[0]
            return when (c.tip) {
                "siparis" -> Text("${c.masa} — Yeni Sipariş", "${c.itemCount} ürün")
                "hesap" -> Text(c.masa, "Hesap istiyor")
                else -> Text(c.masa, "Garson çağırıyor")
            }
        }
        val listed = items.take(MAX_LISTED).joinToString(", ") { it.masa }
        val rest = items.size - MAX_LISTED
        return Text("${items.size} bekleyen çağrı", if (rest > 0) "$listed +$rest" else listed)
    }
}

/**
 * [CallAlertPolicy]'yi çalıştıran durum makinesi. Hem CallsForegroundService hem uygulama içi dinleyici
 * AYNI örneği ([source] anahtarıyla) besler; çağrılar kimliğe göre birleştirildiği için çift ses olmaz.
 * Tek iş parçacığı (main) varsayar.
 */
class CallAlertCoordinator(
    private val clock: () -> Long,
    private val scheduler: StopScheduler,
    private val play: (tip: String) -> Unit,
    private val onNoPending: () -> Unit,
) {
    data class Input(val id: String, val tip: String, val alertable: Boolean)

    private val sources = HashMap<String, List<Input>>()
    private val firstSeen = HashMap<String, Long>()
    private var state = CallAlertPolicy.State()
    private var cancelTimer: (() -> Unit)? = null

    fun update(source: String, calls: List<Input>) {
        sources[source] = calls
        evaluate()
    }

    fun clearSource(source: String) {
        if (sources.remove(source) != null) evaluate()
    }

    private fun evaluate() {
        cancelTimer?.invoke(); cancelTimer = null
        val merged = LinkedHashMap<String, Input>()
        for (list in sources.values) for (c in list) {
            val prev = merged[c.id]
            merged[c.id] = if (prev == null) c else prev.copy(alertable = prev.alertable || c.alertable)
        }
        val now = clock()
        firstSeen.keys.retainAll(merged.keys)
        merged.values.forEach { if (it.alertable) firstSeen.getOrPut(it.id) { now } }
        if (merged.isEmpty()) {
            state = CallAlertPolicy.State(lastSoundMs = state.lastSoundMs)
            onNoPending()
            return
        }
        val pending = merged.values.map {
            CallAlertPolicy.PendingCall(it.id, it.tip, firstSeen[it.id] ?: now, it.alertable)
        }
        val d = CallAlertPolicy.decide(now, pending, state)
        state = d.state
        if (d.play) {
            val tip = d.playIds.firstNotNullOfOrNull { id -> merged[id]?.tip } ?: "garson"
            play(tip)
        }
        d.nextCheckAtMs?.let { at ->
            cancelTimer = scheduler.schedule((at - now).coerceAtLeast(0L)) { cancelTimer = null; evaluate() }
        }
    }
}
