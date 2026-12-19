package com.example

import com.example.utils.LogoutSequence
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F8: çıkış sırası — token temizliği signOut'tan ÖNCE; hata/zaman aşımında çıkış sürer. */
class LogoutSequenceTest {
    private class Rec(val remote: suspend () -> Unit = {}, val local: suspend () -> Unit = {}, val clear: () -> Unit = {}) : LogoutSequence.Steps {
        val calls = mutableListOf<String>()
        override suspend fun clearRemoteToken() { calls += "remote"; remote() }
        override suspend fun deleteLocalToken() { calls += "deleteToken"; local() }
        override fun clearLocalSession() { calls += "prefs"; clear() }
        override fun signOut() { calls += "signOut" }
    }

    @Test fun `sira - fcmToken, deleteToken, tercihler, signOut`() = runBlocking {
        val r = Rec(); val logs = mutableListOf<String>()
        LogoutSequence.run(r, { logs += it })
        assertEquals(listOf("remote", "deleteToken", "prefs", "signOut"), r.calls)
        assertTrue(logs.isEmpty())
    }

    @Test fun `hata durumunda cikis surer ve loglanir`() = runBlocking {
        val r = Rec(remote = { error("izin yok") }, local = { throw java.io.IOException("ağ") }, clear = { error("prefs") })
        val logs = mutableListOf<String>()
        LogoutSequence.run(r, { logs += it })
        assertEquals(listOf("remote", "deleteToken", "prefs", "signOut"), r.calls)
        assertEquals(3, logs.size)
    }

    @Test fun `zaman asiminda en cok timeout beklenir ve cikis surer`() = runBlocking {
        val r = Rec(remote = { delay(10_000) }, local = { delay(10_000) })
        val logs = mutableListOf<String>()
        val t0 = System.currentTimeMillis()
        LogoutSequence.run(r, { logs += it }, timeoutMs = 100)
        assertTrue(System.currentTimeMillis() - t0 < 2_000)
        assertEquals("signOut", r.calls.last())
        assertTrue(logs.all { "zaman aşımı" in it } && logs.size == 2)
    }

    @Test fun `varsayilan adim zaman asimi 3 sn`() = assertEquals(3000L, LogoutSequence.STEP_TIMEOUT_MS)
}
