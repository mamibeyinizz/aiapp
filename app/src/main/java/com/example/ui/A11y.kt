package com.example.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/**
 * TalkBack yardımcıları (garson, müdür, admin ekranları ortak).
 *
 * - [screenHeading]: ekran/pencere başlığı → "başlık" olarak duyulur, başlık gezintisinde atlanabilir.
 * - [liveStatus]: ekranda değişen durum/hata/başarı metni → TalkBack, odağı taşımadan nazikçe (Polite) okur.
 * - [labeledSwitch]: etiketli anahtar satırı; durum (`toggleableState`) toggleable'dan gelir, etiket "Mehmet aktif".
 */
fun Modifier.screenHeading(): Modifier = this.semantics { heading() }

fun Modifier.liveStatus(): Modifier = this.semantics { liveRegion = LiveRegionMode.Polite }

fun Modifier.labeledSwitch(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit): Modifier =
    this
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .semantics { contentDescription = label }

/** Anahtar etiketi: "Mehmet aktif" (durum Açık/Kapalı ayrıca okunur). */
fun activeSwitchLabel(name: String): String = "$name aktif"

/**
 * Alt gezinme simgesi: sekme adı etiketten okunur (NavigationBarItem etiketi + Sekme rolü + seçili durumu);
 * simge ayrıca adlandırılırsa "Çağrılar, Çağrılar" diye iki kez okunur. Yalnızca etiketin GİZLENDİĞİ durumda
 * (büyük yazı ölçeğinde seçili olmayan sekme) simge adı taşır.
 */
fun navIconDescription(label: String, isSelected: Boolean, labelsOnlySelected: Boolean): String? =
    if (labelsOnlySelected && !isSelected) label else null
