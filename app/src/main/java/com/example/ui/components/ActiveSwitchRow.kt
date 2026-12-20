package com.example.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BrandOffWhite
import com.example.ui.theme.DarkSurfaceSecondary
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.TextSecondary

/**
 * Kullanıcı Aktif/Pasif anahtarı: müdür (Ekip) ve admin (Şube > Kullanıcılar) ekranlarında AYNI bileşen.
 * Satırın tamamı tek odak ve ≥48dp: TalkBack "Mehmet aktif, Anahtar, Açık" okur (etiket + toggleableState);
 * görünen "Aktif/Pasif" yazısı durumu renk dışında da gösterir. Pasife alma onayı çağıranda (ActiveToggle).
 */
@Composable
fun ActiveSwitchRow(
    name: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    gap: Dp = 8.dp,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 48.dp)
            .labeledSwitch(activeSwitchLabel(name), checked, onChange = onChange)
            .testTag(tag)
    ) {
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BrandOffWhite, checkedTrackColor = StatusGreen,
                uncheckedThumbColor = TextSecondary, uncheckedTrackColor = DarkSurfaceSecondary
            )
        )
        Spacer(Modifier.width(gap))
        Text(if (checked) "Aktif" else "Pasif", color = TextSecondary, style = textStyle)
    }
}
