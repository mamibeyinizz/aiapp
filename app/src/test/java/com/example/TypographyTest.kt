package com.example

import androidx.compose.ui.text.TextStyle
import com.example.ui.theme.Inter
import com.example.ui.theme.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyTest {
    /** Ekranlarda kullanılan roller (Type.kt'deki hiyerarşi). */
    private val roles: Map<String, TextStyle> = mapOf(
        "headlineMedium" to Typography.headlineMedium,
        "headlineSmall" to Typography.headlineSmall,
        "titleLarge" to Typography.titleLarge,
        "titleMedium" to Typography.titleMedium,
        "bodyLarge" to Typography.bodyLarge,
        "bodyMedium" to Typography.bodyMedium,
        "bodySmall" to Typography.bodySmall,
        "labelLarge" to Typography.labelLarge,
        "labelMedium" to Typography.labelMedium,
        "labelSmall" to Typography.labelSmall,
    )

    @Test fun lineHeightEnAzFontSizeCarpi1_25() {
        for ((name, st) in roles) {
            val size = st.fontSize.value
            val line = st.lineHeight.value
            assertTrue("$name: lineHeight $line < ${size * 1.25f} (fontSize $size)", line >= size * 1.25f)
        }
    }

    @Test fun onIkiSpMetinIcinSatirYuksekligi16Altinainmez() {
        for ((name, st) in roles) if (st.fontSize.value <= 12f) {
            assertTrue("$name: 12sp altı roller için lineHeight >= 16", st.lineHeight.value >= 16f)
        }
    }

    @Test fun herRolInterKullanir() {
        for ((name, st) in roles) assertEquals("$name fontFamily", Inter, st.fontFamily)
    }

    @Test fun enKucukMetin12spVeMarkaIstisnasi11sp() {
        for ((name, st) in roles) {
            val min = if (name == "labelSmall") 11f else 12f
            assertTrue("$name: ${st.fontSize.value}sp < $min", st.fontSize.value >= min)
        }
    }

    @Test fun satirKirma_etiketSimpleHyphensNone_govdeParagraph() {
        for (n in listOf("labelLarge", "labelMedium", "labelSmall")) {
            assertEquals("$n lineBreak", androidx.compose.ui.text.style.LineBreak.Simple, roles.getValue(n).lineBreak)
            assertEquals("$n hyphens", androidx.compose.ui.text.style.Hyphens.None, roles.getValue(n).hyphens)
        }
        for (n in listOf("bodyLarge", "bodyMedium", "bodySmall")) {
            assertEquals("$n lineBreak", androidx.compose.ui.text.style.LineBreak.Paragraph, roles.getValue(n).lineBreak)
        }
    }
}
