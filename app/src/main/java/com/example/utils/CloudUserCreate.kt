package com.example.utils

/**
 * createStaffUser (Cloud Functions, callable) için saf yardımcılar: adres, yanıt ayrıştırma ve
 * Türkçe hata eşleme. Ağ/Firebase bağımlılığı yok; birim testlidir.
 *
 * Protokol (https://firebase.google.com/docs/functions/callable-reference):
 *  - POST https://{region}-{projectId}.cloudfunctions.net/{name}
 *  - Başlıklar: Content-Type: application/json, Authorization: Bearer {Firebase ID token}
 *  - Gövde: {"data": {...}}; başarı: 200 {"result": {...}}; hata: 4xx/5xx {"error": {"message", "status"}}
 */
object CloudUserCreate {
    const val REGION = "europe-west1"
    const val FUNCTION_NAME = "createStaffUser"

    const val MSG_NETWORK = "Bağlantı kurulamadı. İnternet bağlantınızı kontrol edip tekrar deneyin."
    const val MSG_UNAUTHENTICATED = "Oturum süresi doldu. Çıkış yapıp tekrar giriş yapın."
    const val MSG_FORBIDDEN = "Bu işlem için yetkiniz yok."
    const val MSG_TOO_MANY = "Çok fazla deneme yapıldı. Birkaç dakika sonra tekrar deneyin."
    const val MSG_SERVER = "Sunucu şu anda yanıt vermiyor. Biraz sonra tekrar deneyin."
    const val MSG_NOT_FOUND = "Kullanıcı oluşturma servisi bulunamadı. Yöneticinize başvurun."
    const val MSG_UNKNOWN = "Kullanıcı oluşturulamadı."

    /** Sunucunun kendi yazdığı (Türkçe) mesajı gösterilebilen durumlar. */
    private val SERVER_MESSAGE_STATUSES = setOf(
        "INVALID_ARGUMENT", "ALREADY_EXISTS", "NOT_FOUND", "PERMISSION_DENIED", "RESOURCE_EXHAUSTED",
        // Sunucu bu durumda yalnızca kullanıcıya yönelik Türkçe metin yazar (ör. "Tükendi: Ayran", şubesiz hesap).
        "FAILED_PRECONDITION",
    )

    const val PASSWORD_FUNCTION_NAME = "updateStaffPassword"

    fun endpoint(projectId: String, functionName: String = FUNCTION_NAME): String =
        "https://$REGION-$projectId.cloudfunctions.net/$functionName"

    sealed class Result {
        data class Success(val uid: String) : Result()
        data class Error(val message: String) : Result()
    }

    /**
     * HTTP yanıtını sonuca çevirir. Hata mesajları Türkçedir; ham sunucu/İngilizce metin sızmaz.
     * 200 ama "result" yoksa başarı SAYILMAZ.
     */
    fun parseResponse(httpCode: Int, body: String?, requireUid: Boolean = true): Result {
        val text = body ?: ""
        if (httpCode in 200..299) {
            val uid = Regex("\"uid\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            val ok = text.contains("\"result\"") &&
                Regex("\"success\"\\s*:\\s*true").containsMatchIn(text)
            return if (ok && (uid != null || !requireUid)) Result.Success(uid ?: "") else Result.Error(MSG_UNKNOWN)
        }
        return Result.Error(errorMessage(httpCode, text, MSG_UNKNOWN, MSG_NOT_FOUND))
    }

    /** Callable hata gövdesindeki "status" (ör. FAILED_PRECONDITION) ya da null. */
    fun status(text: String): String? = Regex("\"status\"\\s*:\\s*\"([A-Z_]+)\"").find(text)?.groupValues?.get(1)

    /**
     * 2xx olmayan yanıt → Türkçe mesaj. Sunucunun kendi Türkçe mesajı yalnızca [SERVER_MESSAGE_STATUSES]
     * durumlarında gösterilir; diğerleri sabit metin ([unknown] / [notFound]).
     */
    fun errorMessage(httpCode: Int, text: String, unknown: String, notFound: String): String {
        val status = status(text)
        val serverMsg = extractMessage(text)
        return when {
            httpCode == 401 -> MSG_UNAUTHENTICATED
            httpCode == 403 ->
                if (status == "PERMISSION_DENIED" && !serverMsg.isNullOrBlank()) serverMsg else MSG_FORBIDDEN
            httpCode == 429 ->
                if (status == "RESOURCE_EXHAUSTED" && !serverMsg.isNullOrBlank()) serverMsg else MSG_TOO_MANY
            httpCode in 500..599 -> MSG_SERVER
            httpCode == 404 ->
                if (status == "NOT_FOUND" && !serverMsg.isNullOrBlank()) serverMsg else notFound
            status != null && status in SERVER_MESSAGE_STATUSES && !serverMsg.isNullOrBlank() -> serverMsg
            else -> unknown
        }
    }

    /** {"data": {...}} gövdesi (org.json'dan bağımsız: JVM testlerinde çalışır). Değerler string. */
    fun jsonBody(fields: Map<String, String>): String = jsonBodyOf(fields)

    /**
     * {"data": {...}} gövdesi; değerler String, Int/Long, Boolean, null, List ve Map olabilir (iç içe).
     * Desteklenmeyen tür → IllegalArgumentException (sessizce yanlış JSON üretilmez).
     */
    fun jsonBodyOf(fields: Map<String, Any?>): String = buildString {
        append("{\"data\":")
        appendJson(this, fields)
        append('}')
    }

    private fun appendJson(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> sb.append('"').append(escape(v)).append('"')
            is Boolean -> sb.append(v)
            is Int, is Long, is Short, is Byte -> sb.append(v)
            is Map<*, *> -> {
                sb.append('{')
                v.entries.forEachIndexed { i, (k, x) ->
                    if (i > 0) sb.append(',')
                    sb.append('"').append(escape(k.toString())).append("\":")
                    appendJson(sb, x)
                }
                sb.append('}')
            }
            is List<*> -> {
                sb.append('[')
                v.forEachIndexed { i, x -> if (i > 0) sb.append(','); appendJson(sb, x) }
                sb.append(']')
            }
            else -> throw IllegalArgumentException("Desteklenmeyen JSON türü: ${v::class.java.simpleName}")
        }
    }

    private fun escape(s: String): String = buildString {
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' -> append(String.format("\\u%04x", c.code))
            else -> append(c)
        }
    }

    /** Bağlantı kurma/okuma hatası → Türkçe mesaj (ham istisna metni gösterilmez). */
    fun networkErrorMessage(): String = MSG_NETWORK

    /** JSON dizesindeki "message" değeri (kaçışları çözülmüş) ya da null. */
    fun extractMessage(json: String): String? {
        val raw = Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1) ?: return null
        return unescape(raw)
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '"', '\\', '/' -> { sb.append(n); i += 2 }
                    'u' -> {
                        val hex = if (i + 6 <= s.length) s.substring(i + 2, i + 6) else ""
                        val cp = hex.toIntOrNull(16)
                        if (cp != null) { sb.append(cp.toChar()); i += 6 } else { sb.append(c); i++ }
                    }
                    else -> { sb.append(n); i += 2 }
                }
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }
}
