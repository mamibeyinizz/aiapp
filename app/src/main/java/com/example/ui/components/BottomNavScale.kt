package com.example.ui

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density

/** Alt gezinme çubuğunda yazı ölçeğinin üst sınırı. */
const val NAV_MAX_FONT_SCALE = 1.3f

/**
 * Çubuk içindeki yazı ölçeğini en fazla [NAV_MAX_FONT_SCALE] yapar. [labels] verilirse, en uzun etiket
 * dar ekranda öğe genişliğine sığmıyorsa ölçek ayrıca o kadar düşürülür (1.0'ın altına inmez).
 * [content]'e verilen değer, sistem ölçeği sınırı aşıyorsa true: o zaman yalnızca seçili öğenin
 * etiketi gösterilmeli (alwaysShowLabel = false); diğerleri ikonun contentDescription'ı ile okunur.
 */
@Composable
fun CappedNavFontScale(labels: List<String> = emptyList(), content: @Composable (labelsOnlySelected: Boolean) -> Unit) {
    val d = LocalDensity.current
    val over = d.fontScale > NAV_MAX_FONT_SCALE
    var scale = d.fontScale.coerceAtMost(NAV_MAX_FONT_SCALE)
    if (labels.isNotEmpty() && scale > 1f) {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelMedium
        val base = Density(d.density, 1f)
        val longestAt1 = labels.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1, density = base).size.width }
        // Öğe genişliği: ekran / öğe sayısı, kenarlarda 4dp pay.
        val itemPx = with(d) { (LocalConfiguration.current.screenWidthDp.dp / labels.size - 8.dp).toPx() }
        if (longestAt1 > 0) scale = scale.coerceAtMost((itemPx / longestAt1).coerceAtLeast(1f))
    }
    CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
        content(over)
    }
}

/**
 * Kelime ortasından bölünmeyen, kesilme işareti (…) kullanmayan tek satır etiket.
 * M3 etiket yuvası öğeden dardır; unbounded genişlik etiketin öğenin kendi yatay boşluğunu kullanmasına izin verir.
 */
@Composable
fun NavLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.wrapContentWidth(unbounded = true).then(modifier)
    )
}
