import SwiftUI

/// Müdür > Geçmiş (Android `CallHistoryTab`): şubenin onaylanan ve iptal edilen çağrıları.
struct CagriGecmisiEkrani: View {
    @ObservedObject var model: CagriGecmisiModel

    var body: some View {
        VStack(spacing: 0) {
            DonemSecici(donem: model.donem, kimlik: "gecmis_donem") { d in Task { await model.sec(d) } }
            if !model.cagrilar.isEmpty {
                TimelineView(.periodic(from: .now, by: 60)) { t in
                    ScrollView {
                        KartIzgarasi {
                            ForEach(model.cagrilar) { c in
                                GecmisCagriKarti(cagri: c, simdi: t.date).task { await model.satirGorundu(c) }
                            }
                        }
                        if let h = model.hata {
                            YuklenemediDurumu(hata: h, varsayilan: "Çağrı geçmişi yüklenemedi.", tekrarDene: model.tekrarDene)
                        } else if model.yukleniyor {
                            ProgressView().tint(Renk.altin).padding(16).accessibilityLabel("Yükleniyor")
                        }
                    }
                    .refreshable { await model.yenile() }
                }
            } else {
                Group {
                    if let h = model.hata {
                        YuklenemediDurumu(hata: h, varsayilan: "Çağrı geçmişi yüklenemedi.", tekrarDene: model.tekrarDene)
                    } else if model.yuklendi {
                        BosDurum(ikon: "clock.arrow.circlepath", baslik: "Bu aralıkta kayıt yok",
                                 aciklama: "Onaylanan ve iptal edilen çağrılar burada listelenir.")
                            .accessibilityIdentifier("cagri_gecmisi_bos")
                    } else {
                        ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .task { await model.gorundu() }
    }
}

private struct GecmisCagriKarti: View {
    var cagri: Cagri
    var simdi: Date
    @State private var acik = false

    var body: some View {
        let urunlu = cagri.siparisMi && !cagri.urunler.isEmpty
        VStack(alignment: .leading, spacing: 10) {
            if urunlu {
                Button { acik.toggle() } label: { ozet(oklu: true) }
                    .buttonStyle(.plain)
                    .accessibilityValue(acik ? "Ürünler açık" : "Ürünler kapalı")
                    .accessibilityIdentifier("history_call_card_\(cagri.id)")
                if acik {
                    Rectangle().fill(Renk.kenar).frame(height: 1)
                    SiparisUrunleri(urunler: cagri.urunler)
                }
            } else {
                ozet(oklu: false)
                    .accessibilityElement(children: .combine)
                    .accessibilityIdentifier("history_call_card_\(cagri.id)")
            }
        }
        .padding(14)
        .kart(kose: 12)
    }

    private func ozet(oklu: Bool) -> some View {
        let iptal = CagriDurumu.iptalMi(cagri.durum)
        let renk = cagri.siparisMi ? Renk.yesilMetin : (cagri.tip == "hesap" ? Renk.kehribar : Renk.altinAcik)
        return HStack(spacing: 12) {
            SatirIkonu(ad: cagri.siparisMi ? "fork.knife" : (cagri.tip == "hesap" ? "doc.text" : "bell.fill"), renk: renk)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    Text(IslemGecmisi.gecmisBasligi(cagri)).yazi(.titleMedium, renk)
                    if iptal { Cip(metin: "İptal", renk: Renk.kirmiziMetin, zemin: Renk.kirmizi.opacity(0.15), kenar: Renk.kirmizi.opacity(0.35)) }
                }
                Text(CanliCagrilar.masaBasligi(cagri.masaNo)).yazi(.bodyMedium)
                Text(IslemGecmisi.islemMetni(cagri, simdi: simdi)).yazi(.bodySmall, iptal ? Renk.kirmiziMetin : Renk.metinIkincil)
                if iptal && !cagri.iptalNedeni.isEmpty { Text("Neden: \(cagri.iptalNedeni)").yazi(.bodySmall, Renk.metinIkincil) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if oklu {
                Image(systemName: acik ? "chevron.up" : "chevron.down").font(.system(size: 14, weight: .semibold))
                    .foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
            }
        }
        .frame(minHeight: 44)
        .contentShape(Rectangle())
    }
}
