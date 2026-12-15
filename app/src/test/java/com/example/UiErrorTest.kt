package com.example

import com.example.utils.UiError
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiErrorTest {
    @Test fun eslemeler() {
        assertEquals(UiError.Permission, UiError.from(Code.PERMISSION_DENIED))
        assertEquals(UiError.Permission, UiError.from(Code.UNAUTHENTICATED))
        assertEquals(UiError.Network, UiError.from(Code.UNAVAILABLE))
        assertEquals(UiError.Other, UiError.from(Code.FAILED_PRECONDITION))
        assertEquals(UiError.Other, UiError.from(null as Code?))
        assertEquals(UiError.Other, UiError.from(RuntimeException("x")))
    }
    @Test fun yalnizcaDigerTekrarDenenebilir() {
        assertEquals(listOf(false, false, true), listOf(UiError.Permission, UiError.Network, UiError.Other).map { it.retryable })
    }
    @Test fun indeksLinki() {
        val m = "FAILED_PRECONDITION: The query requires an index. You can create it here: https://console.firebase.google.com/v1/r/project/p/firestore/indexes?create_composite=abc"
        assertEquals("https://console.firebase.google.com/v1/r/project/p/firestore/indexes?create_composite=abc", UiError.indexLink(m))
        assertNull(UiError.indexLink("baska"))
    }
}
