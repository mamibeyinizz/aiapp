package com.example

import com.example.utils.ShiftDateTimeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DurationToPersistTest {
    private val h = 3600_000L
    @Test fun nullYazilmaz() = assertNull(ShiftDateTimeUtils.durationToPersist(null))
    @Test fun negatifYazilmaz() = assertNull(ShiftDateTimeUtils.durationToPersist(-1))
    @Test fun yirmiDokuzSaatYazilir() = assertEquals("29 saat", ShiftDateTimeUtils.durationToPersist(29 * h))
    @Test fun otuzSaatYazilir() = assertEquals("30 saat", ShiftDateTimeUtils.durationToPersist(30 * h))
    @Test fun otuzBirSaatYazilmaz() = assertNull(ShiftDateTimeUtils.durationToPersist(31 * h))
}
