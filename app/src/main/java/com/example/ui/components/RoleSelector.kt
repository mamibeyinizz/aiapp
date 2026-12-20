package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderColor
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandGreenHover
import com.example.ui.theme.BrandOffWhite
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.TextSecondary
import com.example.utils.Roles

/** Bir segment satırındaki en fazla rol sayısı; daha fazlası alt satıra geçer (segment genişliği her satırda aynı kalır). */
internal const val ROLE_SELECTOR_PER_ROW = 3

/** [roles] listesini satırlara böler; her satır [ROLE_SELECTOR_PER_ROW] segmente kadar. Saf mantık (birim testli). */
internal fun roleSelectorRows(roles: List<String>): List<List<String>> = roles.chunked(ROLE_SELECTOR_PER_ROW)

/**
 * Kullanıcı Ekle ve Kullanıcıyı Düzenle pencerelerinin ORTAK rol seçicisi: eşit genişlikte segmentler.
 * [roles] sırayla gösterilir; seçili rol renk dışında da `selectedChip` semantiğiyle işaretlenir (✓),
 * dokunma hedefi en az 48dp. [selected] listede yoksa (ör. istasyon rolü) hiçbir segment seçili görünmez.
 * Segment sayısı satırda 3'ü aşarsa alt satıra geçer; son satırın boş yerleri aynı genişlikte boş bırakılır.
 */
@Composable
fun RoleSelector(
    roles: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        roleSelectorRows(roles).forEach { rowRoles ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowRoles.forEach { r -> RoleSegment(r, r == selected, onSelect) }
                // Eksik segment yerine boşluk: son satırdaki segmentler üsttekilerle aynı genişlikte kalır.
                val filler = if (roles.size > ROLE_SELECTOR_PER_ROW) ROLE_SELECTOR_PER_ROW - rowRoles.size else 0
                repeat(filler) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RowScope.RoleSegment(role: String, isSel: Boolean, onSelect: (String) -> Unit) {
    Button(
        onClick = { onSelect(role) },
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .selectedChip(isSel, Role.RadioButton)
            .testTag("role_picker_$role"),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSel) BrandGreenHover else DarkSurface,
            contentColor = if (isSel) BrandOffWhite else TextSecondary
        ),
        border = if (isSel) BorderStroke(2.dp, BrandGold) else BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
    ) {
        SelectedCheck(isSel, gap = 4.dp)
        Text(
            text = Roles.label(role),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}
