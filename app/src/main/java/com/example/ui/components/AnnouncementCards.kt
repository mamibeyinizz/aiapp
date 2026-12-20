package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Announcement
import com.example.ui.theme.*

private const val COLLAPSED_LINES = 4

/**
 * Duyuru kartı (garson + müdür ekranları ortak).
 * Üst: kaynak çipi (+ "Yeni" çipi, + isteğe bağlı ek çip) · başlık (Kart Başlığı) · içerik (Gövde, en fazla 4 satır + "Devamı")
 * · alt satır "Yazan · tarih" (Dipnot). Okunmamış: sol kenar vurgu çizgisi + "Yeni" çipi (renk dışında da belli);
 * okunmuşta ek etiket yok (gürültü yok).
 */
@Composable
fun AnnouncementCard(
    item: Announcement,
    sourceLabel: String,
    sourceIsManagement: Boolean,
    senderFallback: String,
    unread: Boolean,
    modifier: Modifier = Modifier,
    extraChip: String? = null,
    footerEnd: String? = null,
    footerEndColor: Color = TextSecondary,
    /** Verilirse alt bilgi (ör. "3/5 okudu") 48dp dokunma alanlı düğme olur (okuyan listesi). */
    onFooterClick: (() -> Unit)? = null,
    onMarkRead: (() -> Unit)? = null,
    /** true: karta dokunmak içeriği genişletir ve (okunmamışsa) okundu işaretler. */
    expandOnTap: Boolean = false,
) {
    val dateStr = remember(item.createdAt) {
        item.createdAt?.toDate()?.let { com.example.utils.RelativeTime.format(it.time, System.currentTimeMillis()) } ?: ""
    }
    var expanded by remember(item.id) { mutableStateOf(false) }
    var overflows by remember(item.id) { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (expandOnTap) {
                    Modifier.clickable {
                        expanded = !expanded
                        if (unread) onMarkRead?.invoke()
                    }
                } else if (unread && onMarkRead != null) Modifier.clickable { onMarkRead() } else Modifier
            ),
        colors = CardDefaults.cardColors(containerColor = if (unread) BrandSecondaryForest else DarkSurface),
        border = BorderStroke(1.dp, if (unread) StatusAmber.copy(alpha = 0.35f) else BorderColor),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            if (unread) {
                // Okunmamış: sol kenar vurgu çizgisi
                Box(modifier = Modifier.width(4.dp).fillMaxHeight().background(StatusAmber))
            }
            Column(modifier = Modifier.weight(1f).padding(14.dp)) {
                // Çipler: kaynak (+ "Yeni"); ek çip (Size Özel / hedef) gerekirse alt satırda — FlowRow kullanılmaz
                // (test çalışma zamanında foundation-layout FlowRow imzası uyuşmuyor).
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnnouncementChip(
                        text = sourceLabel,
                        color = if (sourceIsManagement) BrandGoldLight else BrandOffWhite,
                        background = if (sourceIsManagement) BrandGold.copy(alpha = 0.15f) else BrandGreenHover,
                        border = if (sourceIsManagement) BrandGold.copy(alpha = 0.45f) else BorderColor
                    )
                    if (unread) {
                        // Dokunma alanı 48dp (görsel çip küçük kalır); okundu işaretleme yalnız onMarkRead varsa.
                        Box(
                            modifier = if (onMarkRead != null) {
                                Modifier.clickable { onMarkRead() }.minimumInteractiveComponentSize().testTag("mark_read_button_${item.id}")
                            } else Modifier,
                            contentAlignment = Alignment.Center
                        ) {
                            AnnouncementChip(
                                text = "Yeni",
                                color = StatusAmber,
                                background = StatusAmber.copy(alpha = 0.15f),
                                border = StatusAmber.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
                if (extraChip != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    AnnouncementChip(text = extraChip, color = BrandTextMuted, background = BrandGreenHover, border = BorderColor)
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = item.title,
                    color = BrandOffWhite,
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.message,
                    color = BrandOffWhite.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow }
                )
                if (overflows || expanded) {
                    Text(
                        text = if (expanded) "Daha az" else "Devamı",
                        color = BrandGoldLight,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable { expanded = !expanded }
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .testTag("announcement_expand_${item.id}")
                    )
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.senderName.ifEmpty { senderFallback }} · $dateStr",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (footerEnd != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        if (onFooterClick != null) {
                            Text(
                                text = footerEnd, color = footerEndColor, style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier
                                    .semantics { role = Role.Button }
                                    .clickable(onClickLabel = "Okuyanları göster") { onFooterClick() }
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .wrapContentHeight(Alignment.CenterVertically)
                                    .testTag("announcement_reads_${item.id}")
                            )
                        } else {
                            Text(text = footerEnd, color = footerEndColor, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementChip(
    text: String,
    color: Color,
    background: Color,
    border: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = background,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, border),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/** Boş durum: ikon + başlık + tek satır açıklama (ortak [EmptyStateMessage]). */
@Composable
fun AnnouncementEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) = EmptyStateMessage(icon = icon, title = title, description = description, modifier = modifier)
