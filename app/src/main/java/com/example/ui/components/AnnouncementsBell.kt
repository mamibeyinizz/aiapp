package com.example.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

/** Rozet metni: 9'dan büyük sayılar "9+" (rozet dar kalır, ikonla çakışmaz). */
fun unreadBadgeText(count: Int): String = if (count > 9) "9+" else count.toString()

/**
 * Üst çubuktaki duyuru megafonu + okunmamış rozeti. Rozet 13dp sağa kaydırılır (BadgedBox varsayılanı ikona 12dp biner): sınırları ikonla KESİŞMEZ.
 * Okunmamış sayısı yalnızca burada ve Profilim > Duyurular satırında gösterilir.
 */
@Composable
fun AnnouncementsBellIcon(
    unreadCount: Int,
    modifier: Modifier = Modifier,
    badgeColor: Color = BrandGold,
    badgeContentColor: Color = BrandDeepForest,
    badgeTag: String = "announcements_badge"
) {
    val description = if (unreadCount > 0) "Duyurular, $unreadCount okunmamış" else "Duyurular"
    BadgedBox(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
        badge = {
            if (unreadCount > 0) {
                Badge(
                    containerColor = badgeColor,
                    contentColor = badgeContentColor,
                    modifier = Modifier.offset(x = 13.dp).testTag(badgeTag)
                ) {
                    Text(text = unreadBadgeText(unreadCount), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    ) {
        Icon(
            Icons.Default.Campaign,
            contentDescription = null,
            tint = if (unreadCount > 0) BrandGoldLight else TextSecondary,
            modifier = Modifier.testTag("announcements_bell_icon")
        )
    }
}
