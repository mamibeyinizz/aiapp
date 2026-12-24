package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Form, ayar ve liste ekranlarında içeriğin en büyük genişliği. */
val OKUNUR_GENISLIK: Dp = 720.dp

/** Kartların en dar hâli: tek sütunlu telefondan geniş ekranda bu kadar yer oldukça yeni sütun açılır. */
val KART_EN_AZ: Dp = 340.dp

/** Tablet/yatay ekranda içerik kenardan kenara uzamaz: en çok [max] genişlikte ortalanır. Telefonda etkisizdir. */
fun Modifier.okunurGenislik(max: Dp = OKUNUR_GENISLIK): Modifier =
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/** Kart ızgarası: telefonda tek sütun, tablette/yatayda sığdığı kadar sütun. Sıra soldan sağa korunur. */
@Composable
fun KartIzgarasi(
    modifier: Modifier = Modifier,
    altBosluk: Dp = 16.dp,
    content: LazyStaggeredGridScope.() -> Unit
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(KART_EN_AZ),
        modifier = modifier,
        contentPadding = PaddingValues(bottom = altBosluk),
        verticalItemSpacing = 12.dp,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}
