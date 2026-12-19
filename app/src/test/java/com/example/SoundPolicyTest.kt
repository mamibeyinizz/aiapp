package com.example

import com.example.utils.AutoStop
import com.example.utils.SoundPolicy
import com.example.utils.StopScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ses durdurma: azami süre zamanlayıcısı ve "bekleyen çağrı kalmadı → stop" kararı. */
class SoundPolicyTest {
    private class FakeScheduler : StopScheduler {
        class Job(val delay: Long, val action: () -> Unit) { var cancelled = false }
        val jobs = mutableListOf<Job>()
        override fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
            val j = Job(delayMs, action); jobs += j
            return { j.cancelled = true }
        }
        fun fire(j: Job) { if (!j.cancelled) j.action() }
    }

    @Test fun `azami sure 10 sn`() = assertEquals(10_000L, SoundPolicy.MAX_PLAY_MS)

    @Test fun `zamanlayici azami sure sonra durdurur`() {
        val sch = FakeScheduler(); var stops = 0
        AutoStop(sch).start { stops++ }
        assertEquals(10_000L, sch.jobs.single().delay)
        sch.fire(sch.jobs.single())
        assertEquals(1, stops)
    }

    @Test fun `yeni ses gelince eski zamanlayici iptal edilir ve yenisini kesmez`() {
        val sch = FakeScheduler(); var stops = 0
        val a = AutoStop(sch)
        a.start { stops += 1 }
        a.start { stops += 10 }
        assertTrue(sch.jobs[0].cancelled)
        sch.fire(sch.jobs[0])                 // eski: etkisiz
        assertEquals(0, stops)
        sch.fire(sch.jobs[1])
        assertEquals(10, stops)
    }

    @Test fun `cancel zamanlayiciyi iptal eder`() {
        val sch = FakeScheduler(); var stops = 0
        val a = AutoStop(sch); a.start { stops++ }; a.cancel()
        sch.fire(sch.jobs[0])
        assertEquals(0, stops)
    }

    @Test fun `bekleyen cagri kalmadi - yalniz cagri sesi kesilir`() {
        assertTrue(SoundPolicy.shouldStopForCalls(0, SoundPolicy.KIND_CALL))
        assertFalse("bekleyen var", SoundPolicy.shouldStopForCalls(1, SoundPolicy.KIND_CALL))
        assertFalse("fiş uyarısı kesilmez", SoundPolicy.shouldStopForCalls(0, SoundPolicy.KIND_TICKET))
        assertFalse("önizleme kesilmez", SoundPolicy.shouldStopForCalls(0, SoundPolicy.KIND_PREVIEW))
        assertFalse("ses yok", SoundPolicy.shouldStopForCalls(0, null))
    }

    @Test fun `noPendingLeft yalniz bekleyenden yoka gecis`() {
        assertTrue(SoundPolicy.noPendingLeft(2, 0))
        assertTrue(SoundPolicy.noPendingLeft(1, 0))
        assertFalse(SoundPolicy.noPendingLeft(0, 0))
        assertFalse(SoundPolicy.noPendingLeft(2, 1))
    }
}
