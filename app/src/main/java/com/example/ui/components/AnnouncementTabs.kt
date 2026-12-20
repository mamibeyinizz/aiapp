package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

/** Kaynak sekmesi: başlık + ikon + test etiketi. */
data class SourceTab(val title: String, val icon: ImageVector, val tag: String)

/**
 * Duyuru kaynak sekme satırı (Yönetim / Müdür vb.).
 * Yükseklik İÇERİĞE göre (min 48dp): içerikte fillMaxSize KULLANILMAZ — Surface'ın max yüksekliği
 * ekran yüksekliği olduğundan fillMaxSize satırı tüm ekrana yayıyordu (listeyi dışarı itiyordu).
 */
@Composable
fun AnnouncementSourceTabs(
    tabs: List<SourceTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .selectedChip(selected)
                    .testTag(tab.tag),
                // TEK seçim göstergesi: altın çerçeve (✓ ve dolgu farkı yok).
                color = Color.Transparent,
                border = if (selected) BorderStroke(2.dp, BrandGold) else null,
                shape = RoundedCornerShape(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (selected) BrandGoldLight else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tab.title,
                        color = if (selected) BrandOffWhite else TextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
