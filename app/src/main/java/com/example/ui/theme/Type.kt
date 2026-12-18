package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.aistudio.qrservis.pqwtzm.R

/**
 * Tek font ailesi: Inter 4.1 (SIL OFL 1.1, lisans: assets/licenses/Inter-OFL.txt).
 * Statik, gömülü (indirilebilir font değil), Latin + Latin-ext alt kümesi. Yalnızca 400/600/700.
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/**
 * Tek yerden rol üretimi. lineHeight en az fontSize*1.25 (TypographyTest doğrular); satır kutusu
 * LineHeightStyle(Center, Trim.None) ile glifi ortalar → Türkçe İ Ş Ğ işaretleri üstten/alttan kesilmez,
 * başlık/alt başlık yan yana dururken sıkışmaz. includeFontPadding kapalı (Inter'in büyük ascent/descent'i
 * ek boşluk üretmesin).
 */
private fun style(
    size: Int,
    line: Int,
    weight: FontWeight,
    letterSpacing: Float = 0f,
    tnum: Boolean = false,
    lineBreak: LineBreak = LineBreak.Unspecified,
    hyphens: Hyphens = Hyphens.Unspecified,
) =
    TextStyle(
        fontFamily = Inter,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = letterSpacing.sp,
        fontFeatureSettings = if (tnum) "tnum" else null,
        lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.None),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineBreak = lineBreak,
        hyphens = hyphens,
    )

// Uygulamanın metin hiyerarşisi. Ekranlarda yalnızca bu roller kullanılır (MaterialTheme.typography.X).
private val EkranBasligi = style(28, 35, FontWeight.Bold)        // headlineMedium
private val VurguBaslik = style(24, 30, FontWeight.Bold)         // headlineSmall
private val KartBasligi = style(17, 24, FontWeight.SemiBold)     // titleMedium
private val Govde = style(16, 24, FontWeight.Normal, lineBreak = LineBreak.Paragraph)             // bodyLarge
private val IkincilGovde = style(14, 20, FontWeight.Normal, lineBreak = LineBreak.Paragraph)      // bodyMedium
private val EtiketButon = style(15, 20, FontWeight.SemiBold, lineBreak = LineBreak.Simple, hyphens = Hyphens.None)     // labelLarge (Button varsayılanı)
private val CipDurum = style(13, 17, FontWeight.SemiBold, tnum = true, lineBreak = LineBreak.Simple, hyphens = Hyphens.None)        // labelMedium
private val SayisalVurgu = style(20, 28, FontWeight.SemiBold, tnum = true) // titleLarge
// Tasarımda 500; yalnızca 400/600/700 gömüldüğü için 400 (sahte kalınlaştırma yok).
private val Dipnot = style(12, 16, FontWeight.Normal, lineBreak = LineBreak.Paragraph)            // bodySmall
private val MarkaDipnot = style(11, 16, FontWeight.Normal, letterSpacing = 1.5f, lineBreak = LineBreak.Simple, hyphens = Hyphens.None) // labelSmall (yalnızca QRMENUOFFICIAL)

// Tanımsız roller (displayLarge/Medium/Small, headlineLarge, titleSmall) hiçbir ekranda ve M3 bileşeninde
// (Tab/TabRow ve M3 DatePicker kullanılmıyor) kullanılmıyor; kullanılırsa M3 varsayılan fontuna düşer.
// TypographyGuardTest bu rollerin kullanımını engeller.
val Typography = Typography(
    headlineMedium = EkranBasligi,
    headlineSmall = VurguBaslik,
    titleLarge = SayisalVurgu,
    titleMedium = KartBasligi,
    bodyLarge = Govde,
    bodyMedium = IkincilGovde,
    bodySmall = Dipnot,
    labelLarge = EtiketButon,
    labelMedium = CipDurum,
    labelSmall = MarkaDipnot,
)
