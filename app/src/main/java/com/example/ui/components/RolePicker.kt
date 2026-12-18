package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderColor
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandGreenHover
import com.example.ui.theme.BrandOffWhite
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.TextSecondary
import com.example.utils.Roles

/**
 * Kullanıcı Ekle rol seçici. [roles] sırayla gösterilir (bkz. Roles.creatableRoles); seçili rol
 * renk dışında da `selectedChip` semantiğiyle işaretlenir, dokunma hedefi en az 48dp.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RolePicker(
    roles: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        roles.forEach { r ->
            val isSel = r == selected
            Button(
                onClick = { onSelect(r) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .selectedChip(isSel)
                    .testTag("role_picker_$r"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSel) BrandGreenHover else DarkSurface,
                    contentColor = if (isSel) BrandOffWhite else TextSecondary
                ),
                border = BorderStroke(1.dp, if (isSel) BrandGold.copy(alpha = 0.6f) else BorderColor),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(Roles.label(r), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
