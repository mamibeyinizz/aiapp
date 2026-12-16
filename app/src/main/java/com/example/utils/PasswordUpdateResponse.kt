package com.example.utils

/** update-password yanıtının değerlendirmesi (saf; birim testli). */
sealed class PasswordUpdateOutcome {
    data object Success : PasswordUpdateOutcome()
    data object NoRoute : PasswordUpdateOutcome()
    data class Failure(val message: String) : PasswordUpdateOutcome()
}

object PasswordUpdateResponse {
    private fun field(body: String, name: String): String? =
        Regex("\"$name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(body)?.groupValues?.get(1)

    private fun successFlag(body: String): Boolean? =
        Regex("\"success\"\\s*:\\s*(true|false)").find(body)?.groupValues?.get(1)?.toBooleanStrictOrNull()

    /**
     * Başarı: HTTP 2xx VE (gövdede success alanı yoksa ya da success:true).
     * HTTP 200 + success:false başarısızdır (eskiden başarılı sayılıyordu).
     */
    fun evaluate(code: Int, body: String): PasswordUpdateOutcome {
        if (AdminSite.isNoRoute(code, body)) return PasswordUpdateOutcome.NoRoute
        val flag = successFlag(body)
        if (code in 200..299 && flag != false) return PasswordUpdateOutcome.Success
        val msg = field(body, "msg")?.takeIf { it.isNotBlank() }
            ?: field(body, "message")?.takeIf { it.isNotBlank() }
            ?: field(body, "error")?.takeIf { it.isNotBlank() }
            ?: if (body.isNotBlank() && body.length < 300 && !body.trimStart().startsWith("{")) body
            else "Şifre güncellenemedi (HTTP $code)"
        return PasswordUpdateOutcome.Failure(msg)
    }
}
