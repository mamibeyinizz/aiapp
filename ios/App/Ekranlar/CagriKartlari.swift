import SwiftUI

/// Canlı çağrı kartları (Android `LiveCallCards.kt`). Süre yalnız kartın üst satırında saniyede bir tazelenir.
struct CanliSatirKarti: View {
    var satir: CanliSatir
    var islemde: Set<String>
    var onayla: (Cagri) -> Void
    var iptal: (Cagri) -> Void

    var body: some View {
        switch satir {
        case .tek(let c) where CagriDurumu.kapandi(c.durum): KapananCagriKarti(cagri: c)
        case .tek(let c): bekleyen(c, baslikli: true).padding(16).kart()
        case .grup(let masa, let cagrilar): grupKarti(masa, cagrilar)
        }
    }

    private func bekleyen(_ c: Cagri, baslikli: Bool) -> some View {
        BekleyenCagri(cagri: c, masaBasligi: baslikli, mesgul: islemde.contains(c.id), onayla: { onayla(c) }, iptal: { iptal(c) })
    }

    private func grupKarti(_ masa: String, _ cagrilar: [Cagri]) -> some View {
        let toplu = CanliCagrilar.topluOnaylanabilir(cagrilar)
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(CanliCagrilar.masaBasligi(masa)).yazi(.headlineSmall).accessibilityAddTraits(.isHeader)
                Spacer(minLength: 8)
                if toplu.count >= 2 {
                    Button { toplu.forEach(onayla) } label: {
                        Text("Tümünü onayla").yazi(.labelLarge, Renk.altinAcik).frame(minHeight: 48).contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("approve_all_\(masa)")
                }
            }
            ForEach(cagrilar) { c in
                Rectangle().fill(Renk.kenar).frame(height: 1).padding(.horizontal, -16)
                bekleyen(c, baslikli: false)
            }
        }
        .padding(16)
        .kart()
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("call_group_\(masa)")
    }
}

private struct BekleyenCagri: View {
    var cagri: Cagri
    var masaBasligi: Bool
    var mesgul: Bool
    var onayla: () -> Void
    var iptal: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            TimelineView(.periodic(from: .now, by: 1)) { t in
                let bekleme = CanliCagrilar.bekleme(cagri, t.date)
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 4) {
                        if masaBasligi { Text(CanliCagrilar.masaBasligi(cagri.masaNo)).yazi(.headlineSmall) }
                        TipSatiri(cagri: cagri, vurgulu: true)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    BeklemeRozeti(bekleme: bekleme)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(CanliCagrilar.kartAciklamasi(cagri, bekleme: bekleme))
                .accessibilityIdentifier("call_card_\(cagri.id)")
            }
            if cagri.siparisMi && !cagri.urunler.isEmpty {
                Rectangle().fill(Renk.kenar).frame(height: 1)
                SiparisUrunleri(urunler: cagri.urunler)
            }
            HStack(spacing: 8) {
                if cagri.siparisMi {
                    Button("İptal", action: iptal)
                        .buttonStyle(CerceveDugme())
                        .accessibilityLabel("İptal, \(CanliCagrilar.masaBasligi(cagri.masaNo))")
                        .accessibilityIdentifier("cancel_button_\(cagri.id)")
                }
                Button("Onayla", action: onayla)
                    .buttonStyle(DolguDugme())
                    .accessibilityLabel("Onayla, \(CanliCagrilar.masaBasligi(cagri.masaNo))")
                    .accessibilityIdentifier("approve_button_\(cagri.id)")
            }
            .disabled(mesgul)
        }
    }
}

private struct TipSatiri: View {
    var cagri: Cagri
    var vurgulu: Bool

    private var ikon: String {
        switch cagri.tip {
        case "siparis": return "cart.fill"
        case "hesap": return "doc.plaintext.fill"
        default: return "hand.raised.fill"
        }
    }

    var body: some View {
        let renk = vurgulu ? Renk.metin : Renk.metinIkincil
        HStack(spacing: 6) {
            Image(systemName: ikon).font(.system(size: vurgulu ? 16 : 13)).foregroundColor(renk).frame(width: vurgulu ? 20 : 16)
            Text(CanliCagrilar.tipEtiketi(cagri)).yazi(vurgulu ? .titleMedium : .bodyMedium, renk)
        }
    }
}

/// Renk tek başına bilgi taşımaz: dikkat → saat, acil → ünlem ikonu.
private struct BeklemeRozeti: View {
    var bekleme: TimeInterval

    var body: some View {
        let seviye = Aciliyet(bekleme: bekleme)
        let renk = seviye == .normal ? Renk.metinIkincil : (seviye == .dikkat ? Renk.kehribar : Renk.kirmiziMetin)
        HStack(spacing: 4) {
            if seviye != .normal {
                Image(systemName: seviye == .dikkat ? "clock" : "exclamationmark").font(.system(size: 12, weight: .bold)).foregroundColor(renk)
            }
            Text(CanliCagrilar.rozet(bekleme)).yazi(.labelMedium, renk)
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 5)
        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(seviye == .normal ? Renk.kenar : renk.opacity(0.6)))
        .fixedSize()
    }
}

private struct SiparisUrunleri: View {
    var urunler: [Cagri.Urun]

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(Array(urunler.enumerated()), id: \.offset) { _, u in
                VStack(alignment: .leading, spacing: 2) {
                    Text("• \(u.adet)x \(u.urunAdi)").yazi(.bodyMedium)
                    if let not = u.gosterilecekNot {
                        HStack(spacing: 6) {
                            Text("Not: \(not)").yazi(.bodyMedium, Renk.metinIkincil).italic()
                            if u.ceviriHata { Text("(çevrilemedi)").yazi(.labelMedium, Renk.kehribar).italic() }
                        }
                        .padding(.leading, 12)
                    }
                }
                .accessibilityElement(children: .combine)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct KapananCagriKarti: View {
    var cagri: Cagri

    var body: some View {
        let islendi = CagriDurumu.islendi(cagri.durum)
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 4) {
                Text(CanliCagrilar.masaBasligi(cagri.masaNo)).yazi(.headlineSmall)
                TipSatiri(cagri: cagri, vurgulu: false)
                if !islendi && !cagri.iptalNedeni.isEmpty {
                    Text("Neden: \(cagri.iptalNedeni)").yazi(.bodyMedium, Renk.kirmiziMetin).italic()
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if islendi {
                Text(cagri.durum == CagriDurumu.onaylandi
                     ? "✓ \(cagri.onaylayanAd.isEmpty ? "Personel" : cagri.onaylayanAd) onayladı"
                     : "✓ \(CagriDurumu.etiket(cagri.durum))")
                    .yazi(.bodySmall, Renk.yesilMetin)
            } else {
                HStack(spacing: 4) {
                    Image(systemName: "xmark").font(.system(size: 11, weight: .bold)).foregroundColor(Renk.kirmiziMetin)
                    Text("İptal").yazi(.labelMedium, Renk.kirmiziMetin)
                }
            }
        }
        .padding(16)
        .kart(kenar: (islendi ? Renk.yesil : Renk.kirmizi).opacity(0.4))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(CanliCagrilar.kapananAciklamasi(cagri))
        .accessibilityIdentifier("call_card_\(cagri.id)")
    }
}
