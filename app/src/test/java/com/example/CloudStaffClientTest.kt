package com.example

import com.example.utils.CallableTransport
import com.example.utils.CloudStaffClient
import com.example.utils.CloudUserCreate
import com.example.utils.CloudUserCreate.Result
import com.example.utils.FeatureFlags
import com.example.utils.TransportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException

/**
 * AppViewModel.addUserViaCloud / updatePasswordViaCloud'un delege ettiği yürütücü ([CloudStaffClient]);
 * HTTP katmanı SAHTE. (AppViewModel'in kendisi Firebase tekil nesneleri yüzünden JVM'de kurulamaz.)
 */
class CloudStaffClientTest {
    private class FakeTransport(private val script: List<TransportResult>) : CallableTransport {
        val calls = mutableListOf<Triple<String, String, String>>() // url, token, body
        override fun post(url: String, bearerToken: String, jsonBody: ByteArray): TransportResult {
            calls += Triple(url, bearerToken, String(jsonBody, Charsets.UTF_8))
            return script[(calls.size - 1).coerceAtMost(script.size - 1)]
        }
    }

    private val ok = TransportResult.Response(200, """{"result":{"success":true,"uid":"u1","rol":"bar"}}""")
    private val okPwd = TransportResult.Response(200, """{"result":{"success":true,"kayitYazildi":true}}""")
    private val connectFail = TransportResult.ConnectFailure(ConnectException("refused"))

    private fun client(t: CallableTransport, sleeps: MutableList<Long> = mutableListOf()) =
        CloudStaffClient(t, "demo-proj") { sleeps += it }

    private fun create(c: CloudStaffClient) =
        c.createUser("tok", "  Ali.Veli ", "sifre123", "bar", " Ali Veli ", "b1")

    @Test
    fun createUserSuccessSendsExpectedRequest() {
        val t = FakeTransport(listOf(ok))
        assertEquals(Result.Success("u1"), create(client(t)))
        assertEquals(1, t.calls.size)
        val (url, token, body) = t.calls[0]
        assertEquals("https://europe-west1-demo-proj.cloudfunctions.net/createStaffUser", url)
        assertEquals("tok", token)
        assertEquals(
            """{"data":{"kullaniciAdi":"ali.veli","sifre":"sifre123","rol":"bar","ad":"Ali Veli","branchId":"b1"}}""",
            body
        )
    }

    @Test
    fun createUserAlreadyExistsShowsServerTurkishMessageWithSingleCall() {
        val t = FakeTransport(listOf(TransportResult.Response(409,
            """{"error":{"message":"Bu kullanıcı adı zaten kullanılıyor.","status":"ALREADY_EXISTS"}}""")))
        val r = create(client(t))
        assertEquals(Result.Error("Bu kullanıcı adı zaten kullanılıyor."), r)
        assertEquals(1, t.calls.size)
    }

    @Test
    fun connectFailureIsRetriedThenSucceeds() {
        val t = FakeTransport(listOf(connectFail, connectFail, ok))
        val sleeps = mutableListOf<Long>()
        assertEquals(Result.Success("u1"), create(client(t, sleeps)))
        assertEquals(3, t.calls.size)
        assertEquals(listOf(1000L, 2000L), sleeps)
    }

    @Test
    fun connectFailureExhaustsRetriesWithTurkishNetworkMessage() {
        val t = FakeTransport(listOf(connectFail))
        val r = create(client(t))
        assertEquals(Result.Error(CloudUserCreate.MSG_NETWORK), r)
        assertEquals(3, t.calls.size) // ilk + 2 yeniden deneme
    }

    @Test
    fun serverErrors5xxAreNeverRetried() {
        listOf(500, 502, 503, 504).forEach { code ->
            val t = FakeTransport(listOf(TransportResult.Response(code, "<html>err</html>"), ok))
            val sleeps = mutableListOf<Long>()
            val r = create(client(t, sleeps))
            assertEquals(Result.Error(CloudUserCreate.MSG_SERVER), r)
            assertEquals("HTTP $code tek istek olmalı", 1, t.calls.size)
            assertTrue(sleeps.isEmpty())
        }
    }

    @Test
    fun writeOrReadFailureIsNeverRetried() {
        val t = FakeTransport(listOf(TransportResult.Failure(SocketException("reset")), ok))
        val r = create(client(t))
        assertEquals(Result.Error(CloudUserCreate.MSG_NETWORK), r)
        assertEquals(1, t.calls.size)
    }

    @Test
    fun transportExceptionIsMappedNotThrown() {
        val boom = CallableTransport { _, _, _ -> throw IllegalStateException("x") }
        assertEquals(Result.Error(CloudUserCreate.MSG_NETWORK), create(client(boom)))
    }

    @Test
    fun authAndLimitErrorsAreTurkish() {
        assertEquals(Result.Error(CloudUserCreate.MSG_UNAUTHENTICATED),
            create(client(FakeTransport(listOf(TransportResult.Response(401, "{}"))))))
        assertEquals(Result.Error(CloudUserCreate.MSG_TOO_MANY),
            create(client(FakeTransport(listOf(TransportResult.Response(429, "slow down"))))))
        assertEquals(Result.Error(CloudUserCreate.MSG_FORBIDDEN),
            create(client(FakeTransport(listOf(TransportResult.Response(403, "<html>"))))))
    }

    @Test
    fun blankProjectIdFailsWithoutNetwork() {
        val t = FakeTransport(listOf(ok))
        val r = CloudStaffClient(t, "") { }.createUser("tok", "a.b", "123456", "bar", "A", "b1")
        assertEquals(Result.Error(CloudUserCreate.MSG_NOT_FOUND), r)
        assertTrue(t.calls.isEmpty())
    }

    // ───────── şifre akışı ─────────
    @Test
    fun passwordUpdateSuccessAndRequest() {
        val t = FakeTransport(listOf(okPwd))
        val r = client(t).updatePassword("tok", "uid-9", "yeni\"sifre")
        assertTrue(r is Result.Success)
        val (url, token, body) = t.calls.single()
        assertEquals("https://europe-west1-demo-proj.cloudfunctions.net/updateStaffPassword", url)
        assertEquals("tok", token)
        assertEquals("""{"data":{"targetUid":"uid-9","sifre":"yeni\"sifre"}}""", body)
    }

    @Test
    fun passwordUpdateErrorsShareTheSameMapping() {
        val perm = TransportResult.Response(403,
            """{"error":{"message":"Yalnızca kendi şubenizdeki personelin şifresini değiştirebilirsiniz.","status":"PERMISSION_DENIED"}}""")
        assertEquals(Result.Error("Yalnızca kendi şubenizdeki personelin şifresini değiştirebilirsiniz."),
            client(FakeTransport(listOf(perm))).updatePassword("t", "u", "123456"))
        assertEquals(Result.Error(CloudUserCreate.MSG_TOO_MANY),
            client(FakeTransport(listOf(TransportResult.Response(429, "")))).updatePassword("t", "u", "123456"))
        val t = FakeTransport(listOf(TransportResult.Response(503, ""), okPwd))
        assertEquals(Result.Error(CloudUserCreate.MSG_SERVER), client(t).updatePassword("t", "u", "123456"))
        assertEquals(1, t.calls.size)
    }

    @Test
    fun passwordUpdateRetriesOnlyConnectFailures() {
        val t = FakeTransport(listOf(connectFail, okPwd))
        assertTrue(client(t).updatePassword("t", "u", "123456") is Result.Success)
        assertEquals(2, t.calls.size)
    }

    @Test
    fun passwordUpdateWith200ButNoSuccessIsError() {
        val t = FakeTransport(listOf(TransportResult.Response(200, "<html>proxy</html>")))
        assertEquals(Result.Error(CloudUserCreate.MSG_UNKNOWN), client(t).updatePassword("t", "u", "123456"))
    }

    @Test
    fun jsonBodyEscapesControlCharacters() {
        assertEquals("{\"data\":{\"a\":\"x\\\\y\\n\\t\\u0001\"}}", CloudUserCreate.jsonBody(mapOf("a" to "x\\y\n\t\u0001")))
    }

    @Test
    fun passwordFlagFollowsCloudFlag() {
        assertEquals(FeatureFlags.USE_CLOUD_USER_CREATE, FeatureFlags.PASSWORD_UPDATE_ENABLED)
    }
}
