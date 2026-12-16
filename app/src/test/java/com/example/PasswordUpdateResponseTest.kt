package com.example

import com.example.utils.PasswordUpdateOutcome
import com.example.utils.PasswordUpdateResponse
import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordUpdateResponseTest {
    private fun ev(code: Int, body: String) = PasswordUpdateResponse.evaluate(code, body)

    @Test fun basari() {
        assertEquals(PasswordUpdateOutcome.Success, ev(200, """{"success":true}"""))
        assertEquals(PasswordUpdateOutcome.Success, ev(200, ""))
    }
    @Test fun http200AmaSuccessFalseBasarisiz() {
        assertEquals(PasswordUpdateOutcome.Failure("Yetkiniz yok"), ev(200, """{"success":false,"msg":"Yetkiniz yok"}"""))
        assertEquals(PasswordUpdateOutcome.Failure("Şifre güncellenemedi (HTTP 200)"), ev(200, """{"success": false}"""))
    }
    @Test fun httpHatasi() {
        assertEquals(PasswordUpdateOutcome.Failure("bad"), ev(400, """{"message":"bad"}"""))
        assertEquals(PasswordUpdateOutcome.Failure("Şifre güncellenemedi (HTTP 500)"), ev(500, """{"x":1}"""))
    }
    @Test fun noRoute() {
        assertEquals(PasswordUpdateOutcome.NoRoute, ev(404, """{"code":"rest_no_route"}"""))
    }
}
