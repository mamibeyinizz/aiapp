package com.example.utils

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * F8: ön plan bastırması. FCM fiş bildirimi YALNIZCA uygulama ön plandayken (MainActivity onStart..onStop)
 * VE o tür için uygulama içi ses kaynağı etkinken (istasyon / komi / garson ekranı kompozisyonda) bastırılır.
 * Ön planda ama başka ekrandaki kullanıcı (ör. Ayarlar) bildirimi yine alır: sessiz kalma yok, çift ses yok.
 */
object AppForeground {
    private val started = AtomicInteger(0)
    private val sources = ConcurrentHashMap<String, AtomicInteger>()

    fun onStart() { started.incrementAndGet() }
    fun onStop() { started.updateAndGet { maxOf(0, it - 1) } }

    /** Uygulama içi ses kaynağı kaydı; dönen işlev kaydı kaldırır (DisposableEffect.onDispose). */
    fun register(type: String): () -> Unit {
        val c = sources.getOrPut(type) { AtomicInteger(0) }
        c.incrementAndGet()
        var done = false
        return { if (!done) { done = true; c.updateAndGet { maxOf(0, it - 1) } } }
    }

    fun suppresses(type: String): Boolean = started.get() > 0 && (sources[type]?.get() ?: 0) > 0

    internal fun resetForTest() { started.set(0); sources.clear() }
}
