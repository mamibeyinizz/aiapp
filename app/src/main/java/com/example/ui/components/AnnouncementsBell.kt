package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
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

/** TalkBack adı: rozet sayısı metin olarak duyulur ("Duyurular, 3 okunmamış"). */
fun announcementsDescription(unreadCount: Int): String =
    if (unreadCount > 0) "Duyurular, $unreadCount okunmamış" else "Duyurular"

/**
 * Üst çubuktaki duyuru megafonu + okunmamış rozeti (M3 BadgedBox + Badge). Rozet 13dp sağa kaydırılır (BadgedBox varsayılanı ikona 12dp biner): sınırları ikonla KESİŞMEZ.
 * Okunmamış sayısı yalnızca burada ve Profilim > Duyurular satırında gösterilir.
 * İkon rengi her zaman diğer üst çubuk simgeleriyle (⋮, Pano) aynı (TextSecondary); okunmamış varsa YALNIZCA rozet vurgulu.
 * Rozet taşan kısmı IconButton'ın daire kırpmasına takılırdı (yarım daire): çubukta [AnnouncementsBellButton] kullanın.
 */
@Composable
fun AnnouncementsBellIcon(
    unreadCount: Int,
    modifier: Modifier = Modifier,
    badgeColor: Color = BrandGold,
    badgeContentColor: Color = BrandDeepForest,
    badgeTag: String = "announcements_badge",
    /** false: ad/birleştirme KAPSAYAN tıklanabilir öğeye bırakılır (iç içe birleşen iki düğüm oluşmaz). */
    ownSemantics: Boolean = true
) {
    val description = announcementsDescription(unreadCount)
    BadgedBox(
        modifier = if (ownSemantics) modifier.semantics(mergeDescendants = true) { contentDescription = description } else modifier,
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
            tint = TextSecondary,
            modifier = Modifier.testTag("announcements_bell_icon")
        )
    }
}

/**
 * Üst çubuk duyuru düğmesi: 48dp dokunma alanı, KIRPMASIZ (IconButton daire şeklinde kırpar ve taşan rozeti keser).
 * Rozet kutunun sağına en çok ~17dp taşar ("9+"): [trailingSpace] bu taşma için boş bırakılır (komşu simgeye/ekran kenarına değmesin).
 * Çubuğun SON eylemiyse 16dp, arkasında başka simge varsa 8dp verin. [modifier] (testTag vb.) dokunma alanına uygulanır.
 */
@Composable
fun AnnouncementsBellButton(
    unreadCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeColor: Color = BrandGold,
    badgeContentColor: Color = BrandDeepForest,
    badgeTag: String = "announcements_badge",
    trailingSpace: Dp = 8.dp
) {
    Box(modifier = Modifier.padding(end = trailingSpace)) {
        Box(
            modifier = modifier
                .size(48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 24.dp),
                    role = Role.Button,
                    onClick = onClick
                )
                // Ad + rozet sayısı TIKLANABİLİR düğümün kendisinde: TalkBack tek odak, "Duyurular, 4 okunmamış, düğme"
                .semantics(mergeDescendants = true) { contentDescription = announcementsDescription(unreadCount) },
            contentAlignment = Alignment.Center
        ) {
            AnnouncementsBellIcon(
                unreadCount = unreadCount,
                badgeColor = badgeColor,
                badgeContentColor = badgeContentColor,
                badgeTag = badgeTag,
                ownSemantics = false
            )
        }
    }
}
