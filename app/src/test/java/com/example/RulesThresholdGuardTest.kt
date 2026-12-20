package com.example

import com.example.utils.ForgottenShift
import com.example.utils.ShiftDateTimeUtils
import com.google.firebase.Timestamp
import com.example.data.Shift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Unutulmuş vardiya" eşiği iki yerde yaşar: arayüz (ShiftDateTimeUtils.LONG_SHIFT_MS) ve kural taslağı
 * (firestore.rules.f1-taslak > managerClosesForgottenShift > duration.value(N, 'h')). Biri değişip diğeri
 * kalırsa müdür düğmeyi görür ama kural reddeder (ya da tersi). Bu test kural dosyasındaki sayıyı okur.
 */
class RulesThresholdGuardTest {
    private fun rulesFile(): File =
        listOf(File("firestore.rules.f1-taslak"), File("../firestore.rules.f1-taslak")).first { it.isFile }

    private fun functionBody(text: String, name: String): String {
        val start = text.indexOf("function $name(")
        assertTrue("$name kural dosyasında bulunamadı", start >= 0)
        val open = text.indexOf('{', start)
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) { '{' -> depth++; '}' -> { depth--; if (depth == 0) return text.substring(open, i + 1) } }
            i++
        }
        error("$name gövdesi kapanmıyor")
    }

    @Test fun `kural dosyasindaki saat esigi LONG_SHIFT_MS ile ayni`() {
        val body = functionBody(rulesFile().readText(), "managerClosesForgottenShift")
        val m = Regex("""request\.time\s*>=\s*resource\.data\.baslangic\s*\+\s*duration\.value\(\s*(\d+)\s*,\s*'h'\s*\)""").find(body)
        assertNotNull("managerClosesForgottenShift içinde `request.time >= resource.data.baslangic + duration.value(N, 'h')` şartı yok", m)
        val hours = m!!.groupValues[1].toLong()
        assertEquals("kural eşiği (saat) ile arayüz eşiği uyuşmuyor", ShiftDateTimeUtils.LONG_SHIFT_MS, hours * 3600 * 1000L)
        assertEquals("tek bir süre şartı olmalı", 1, Regex("""duration\.value""").findAll(body).count())
    }

    @Test fun `arayuz kapatma dugmesi tam esikte gorunur`() {
        val t0 = 1_700_000_000_000L
        val shift = Shift(id = "s", baslangic = Timestamp(t0 / 1000, 0), durum = "acik")
        assertFalse(ForgottenShift.canClose(shift, t0 + ShiftDateTimeUtils.LONG_SHIFT_MS - 1))
        assertTrue(ForgottenShift.canClose(shift, t0 + ShiftDateTimeUtils.LONG_SHIFT_MS))
    }
}
