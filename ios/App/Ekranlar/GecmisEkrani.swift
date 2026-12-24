import SwiftUI

/// Garsonun kendi işlemleri (Android `WaiterHistoryTab`).
struct GecmisEkrani: View {
    @ObservedObject var model: CagrilarModel
    @State private var suzgec = 0

    var body: some View {
        VStack(spacing: 0) {
            if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            SuzgecSatiri(secenekler: ["Tümü", "Bugün"], secili: $suzgec, kimlik: "history_filter_tab")
            TimelineView(.periodic(from: .now, by: 60)) { t in
                let liste = model.gecmis(yalnizBugun: suzgec == 1)
                if !liste.isEmpty {
                    ScrollView {
                        LazyVStack(spacing: 8) {
                            ForEach(liste) { GecmisKarti(cagri: $0, simdi: t.date) }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 16)
                        .okunurGenislik()
                    }
                } else if model.yuklendi {
                    BosDurum(ikon: "clock.arrow.circlepath", baslik: "İşlem geçmişiniz bulunmuyor",
                             aciklama: "Onayladığınız veya işlem yaptığınız çağrılar burada listelenir.")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .accessibilityIdentifier("gecmis_bos")
                } else if model.serit == nil {
                    ProgressView().tint(Renk.altin).frame(maxWidth: .infinity, maxHeight: .infinity).accessibilityLabel("Yükleniyor")
                }
            }
            .frame(maxHeight: .infinity)
        }
    }
}

private struct GecmisKarti: View {
    var cagri: Cagri
    var simdi: Date

    var body: some View {
        let islendi = CagriDurumu.islendi(cagri.durum)
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Text(CanliCagrilar.masaBasligi(cagri.masaNo)).yazi(.headlineSmall)
                Cip(metin: IslemGecmisi.tipEtiketi(cagri.tip))
                Spacer(minLength: 0)
                HStack(spacing: 4) {
                    Image(systemName: islendi ? "checkmark" : "xmark").font(.system(size: 12, weight: .bold)).foregroundColor(islendi ? Renk.yesilMetin : Renk.kirmizi)
                    Text(CagriDurumu.etiket(cagri.durum)).yazi(.labelMedium, islendi ? Renk.yesilMetin : Renk.kirmiziMetin)
                }
            }
            HStack {
                Text(IslemGecmisi.islemAni(cagri).map { GoreliZaman.metin($0, simdi: simdi) } ?? "").yazi(.bodySmall, Renk.metinIkincil)
                Spacer()
                if cagri.siparisMi && !cagri.urunler.isEmpty { Text("\(cagri.urunler.count) ürün").yazi(.bodySmall, Renk.metinIkincil) }
            }
            if let o = IslemGecmisi.odemeSatiri(cagri) { Text(o).yazi(.bodySmall, Renk.metinIkincil) }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .kart(kenar: (islendi ? Renk.yesil : Renk.kirmizi).opacity(0.35), kose: 12)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("history_card_\(cagri.id)")
    }
}
