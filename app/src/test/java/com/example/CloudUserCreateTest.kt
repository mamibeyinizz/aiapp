package com.example

import com.example.utils.Attempt
import com.example.utils.CloudUserCreate
import com.example.utils.CloudUserCreate.Result
import com.example.utils.FeatureFlags
import com.example.utils.retrying
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudUserCreateTest {
    @Test
    fun flagIsOffByDefault() {
        assertFalse(FeatureFlags.USE_CLOUD_USER_CREATE)
    }

    @Test
    fun endpointUsesEuropeWest1() {
        assertEquals(
            "https://europe-west1-demo-proj.cloudfunctions.net/createStaffUser",
            CloudUserCreate.endpoint("demo-proj")
        )
    }

    @Test
    fun successParsesUid() {
        val r = CloudUserCreate.parseResponse(200, """{"result":{"success":true,"uid":"abc123","rol":"bar"}}""")
        assertEquals(Result.Success("abc123"), r)
    }

    @Test
    fun okWithoutResultIsNotSuccess() {
        assertTrue(CloudUserCreate.parseResponse(200, "<html>proxy</html>") is Result.Error)
        assertTrue(CloudUserCreate.parseResponse(200, """{"result":{"success":false}}""") is Result.Error)
        assertTrue(CloudUserCreate.parseResponse(200, null) is Result.Error)
    }

    private fun err(code: Int, body: String?) = (CloudUserCreate.parseResponse(code, body) as Result.Error).message

    @Test
    fun http401MapsToTurkishSessionMessage() {
        assertEquals(CloudUserCreate.MSG_UNAUTHENTICATED, err(401, """{"error":{"message":"Unauthenticated","status":"UNAUTHENTICATED"}}"""))
    }

    @Test
    fun http403UsesServerTurkishMessageElseGeneric() {
        assertEquals(
            "Müdür yalnızca garson, mutfak, bar ve komi hesabı oluşturabilir.",
            err(403, """{"error":{"message":"Müdür yalnızca garson, mutfak, bar ve komi hesabı oluşturabilir.","status":"PERMISSION_DENIED"}}""")
        )
        assertEquals(CloudUserCreate.MSG_FORBIDDEN, err(403, "<html>Forbidden</html>"))
        assertEquals(CloudUserCreate.MSG_FORBIDDEN, err(403, """{"error":{"message":"Forbidden","status":"OTHER"}}"""))
    }

    @Test
    fun http429MapsToTooMany() {
        assertEquals(CloudUserCreate.MSG_TOO_MANY, err(429, "Too Many Requests"))
        assertEquals(
            "Çok fazla kullanıcı oluşturma denemesi. Lütfen birkaç dakika sonra tekrar deneyin.",
            err(429, """{"error":{"message":"Çok fazla kullanıcı oluşturma denemesi. Lütfen birkaç dakika sonra tekrar deneyin.","status":"RESOURCE_EXHAUSTED"}}""")
        )
    }

    @Test
    fun http5xxMapsToServerMessageAndNeverLeaksEnglish() {
        listOf(500, 502, 503, 504).forEach {
            assertEquals(CloudUserCreate.MSG_SERVER, err(it, """{"error":{"message":"INTERNAL","status":"INTERNAL"}}"""))
        }
    }

    @Test
    fun alreadyExistsAndInvalidArgumentShowServerMessage() {
        assertEquals("Bu kullanıcı adı zaten kullanılıyor.",
            err(409, """{"error":{"message":"Bu kullanıcı adı zaten kullanılıyor.","status":"ALREADY_EXISTS"}}"""))
        assertEquals("Şifre en az 6 karakter olmalı.",
            err(400, """{"error":{"message":"Şifre en az 6 karakter olmalı.","status":"INVALID_ARGUMENT"}}"""))
    }

    @Test
    fun http404WithoutJsonMeansFunctionNotFound() {
        assertEquals(CloudUserCreate.MSG_NOT_FOUND, err(404, "<html>Not Found</html>"))
        assertEquals("Şube bulunamadı.", err(404, """{"error":{"message":"Şube bulunamadı.","status":"NOT_FOUND"}}"""))
    }

    @Test
    fun unknownStatusIsGenericTurkish() {
        assertEquals(CloudUserCreate.MSG_UNKNOWN, err(418, "teapot"))
        assertEquals(CloudUserCreate.MSG_UNKNOWN, err(400, null))
    }

    @Test
    fun messageEscapesAreDecoded() {
        assertEquals("a \"b\" \u00fc\nc", CloudUserCreate.extractMessage("""{"error":{"message":"a \"b\" \u00fc\nc"}}"""))
    }

    /** İstek şeması: yalnızca bağlantı kurulamadığında yeniden deneme; yanıt gelince (5xx dahil) tek istek. */
    @Test
    fun retryOnlyOnConnectFailureNeverAfterResponse() {
        var calls = 0
        val sleeps = mutableListOf<Long>()
        // Yanıt alındı (503): Final → bir kez
        val out = retrying(maxRetries = 2, delayMs = { 1000L * it }, sleep = { sleeps.add(it) }) {
            calls++
            Attempt.Final("503")
        }
        assertEquals("503", out); assertEquals(1, calls); assertTrue(sleeps.isEmpty())
        // Bağlantı kurulamadı: en fazla 2 yeniden deneme
        calls = 0
        retrying(maxRetries = 2, delayMs = { 1000L * it }, sleep = { sleeps.add(it) }) {
            calls++
            Attempt.Transient("connect")
        }
        assertEquals(3, calls); assertEquals(listOf(1000L, 2000L), sleeps)
    }
}
