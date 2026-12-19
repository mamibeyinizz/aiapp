package com.example.utils

/**
 * Ses durdurma kuralları (saf; Android bağımlılığı yok).
 * Cihaz testinde "Zil"/"Alarm" çağrı onaylansa da 1 dk+ çalıyordu: sesin sahibi (çağrı / fiş / önizleme) ve azami süre tanımlı.
 */
object SoundPolicy {
    /** Her ses en çok bu kadar çalar (Handler ile otomatik stop). */
    const val MAX_PLAY_MS = 10_000L

    const val KIND_CALL = "call"
    const val KIND_TICKET = "ticket"
    const val KIND_PREVIEW = "preview"

    /**
     * "Bekleyen çağrı kalmadı → stop" kararı. Yalnızca ÇAĞRI sesi kesilir: aynı anda çalan kısa fiş uyarısı/önizleme
     * son çağrı onaylandı diye susmaz (onların kendi 10 sn sınırı var).
     */
    fun shouldStopForCalls(pendingCalls: Int, activeKind: String?): Boolean =
        pendingCalls <= 0 && activeKind == KIND_CALL

    /** Çağrı sayısı değişmeden (ör. yalnızca listeye dönüş) tekrar tekrar durdurmamak için geçiş: bekleyen var → yok. */
    fun noPendingLeft(previous: Int, current: Int): Boolean = previous > 0 && current <= 0
}

/** Zamanlayıcı soyutlaması (üretimde main Handler, testte sahte). */
interface StopScheduler {
    fun schedule(delayMs: Long, action: () -> Unit): () -> Unit
}

/**
 * Tek aktif otomatik durdurma: yeni ses gelince eski zamanlayıcı iptal edilir (eski sesin zamanlayıcısı yenisini kesmez).
 */
class AutoStop(private val scheduler: StopScheduler, private val maxMs: Long = SoundPolicy.MAX_PLAY_MS) {
    private var cancel: (() -> Unit)? = null

    fun start(onStop: () -> Unit) {
        cancel?.invoke()
        var self: (() -> Unit)? = null
        self = scheduler.schedule(maxMs) {
            if (cancel === self) cancel = null
            onStop()
        }
        cancel = self
    }

    fun cancel() { cancel?.invoke(); cancel = null }
}
