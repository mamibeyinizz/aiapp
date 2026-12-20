package com.example.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.example.ui.theme.BrandGoldLight

/**
 * Seçimi renk dışında da gösterir (WCAG 1.4.1): sekme → alt çizgi, çip → ✓ ikonu.
 * Her ikisi de erişilebilirlik için selected semantiği verir.
 */
fun Modifier.selectedTab(selected: Boolean, color: Color = BrandGoldLight): Modifier =
    this
        .semantics { this.selected = selected; this.role = Role.Tab }
        .drawWithContent {
            drawContent()
            if (selected) {
                val h = 3.dp.toPx()
                drawRect(color, topLeft = Offset(size.width * 0.2f, size.height - h), size = Size(size.width * 0.6f, h))
            }
        }

/**
 * Seçili/seçili değil + rol: sekme benzeri satırlar [Role.Tab] ("Sekme, seçili"), çoklu seçenek satırları
 * (rol seçici, gün çipi) [Role.RadioButton] verir; TalkBack "seçili"yi ve rolü duyurur.
 */
fun Modifier.selectedChip(selected: Boolean, role: Role = Role.Tab): Modifier =
    this.semantics { this.selected = selected; this.role = role }

/** Seçili çipte metnin önüne ✓ koyar; seçili değilse hiçbir şey çizmez. */
@Composable
fun SelectedCheck(selected: Boolean, tint: Color = BrandGoldLight, gap: Dp = 4.dp) {
    if (selected) {
        Icon(Icons.Default.Check, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp).testTag("selected_check_icon"))
        Spacer(Modifier.width(gap))
    }
}
