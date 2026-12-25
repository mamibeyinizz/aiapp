import SwiftUI

/// Personel duyuruları (Android `WaiterAnnouncementsScreen`): tek liste, Tümü/Okunmamış; karta dokununca açılır ve okundu sayılır.
struct DuyurularEkrani: View {
    @ObservedObject var model: DuyurularModel

    var body: some View {
        DuyuruListesi(model: model, duyurular: model.duyurular, bosAciklama: "Yönetimden ve müdürden gelen duyurular burada görünür.").altSayfa("Duyurular")
    }
}

struct DuyuruListesi: View {
    @ObservedObject var model: DuyurularModel
    var duyurular: [Duyuru]
    var bosAciklama: String
    @State private var suzgec = 0

    var body: some View {
        let okunmamis = duyurular.filter { !$0.okundu(model.uid) }
        let liste = suzgec == 1 ? okunmamis : duyurular
        VStack(spacing: 0) {
            if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            SuzgecSatiri(secenekler: ["Tümü (\(duyurular.count))", "Okunmamış (\(okunmamis.count))"], secili: $suzgec, kimlik: "duyuru_suzgec")
                .okunurGenislik()
            if !liste.isEmpty {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(liste) { d in
                            DuyuruKarti(duyuru: d, okunmadi: !d.okundu(model.uid)) { Task { await model.okunduYap(d) } }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 16)
                    .okunurGenislik()
                }
            } else {
                Group {
                    if model.yuklendi {
                        BosDurum(ikon: "megaphone.fill", baslik: suzgec == 1 ? "Okunmamış duyuru yok" : "Henüz duyuru yok",
                                 aciklama: bosAciklama)
                            .accessibilityIdentifier("duyuru_bos")
                    } else if model.serit == nil {
                        ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
    }
}

private struct DuyuruKarti: View {
    var duyuru: Duyuru
    var okunmadi: Bool
    var okundu: () -> Void
    @State private var acik = false
    @State private var tamYukseklik: CGFloat = 0
    @State private var yukseklik: CGFloat = 0

    var body: some View {
        let yonetim = duyuru.yonetimden
        Button {
            acik.toggle()
            if okunmadi { okundu() }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Cip(metin: duyuru.kaynak, renk: yonetim ? Renk.altinAcik : Renk.metin,
                        zemin: yonetim ? Renk.altin.opacity(0.15) : Renk.yuzeyIkincil, kenar: yonetim ? Renk.altin.opacity(0.45) : Renk.kenar)
                    if okunmadi { Cip(metin: "Yeni", renk: Renk.kehribar, zemin: Renk.kehribar.opacity(0.15), kenar: Renk.kehribar.opacity(0.35)) }
                    if duyuru.hedefTipi == "user" { Cip(metin: "Size Özel") }
                }
                Text(duyuru.baslik).yazi(.titleMedium)
                Text(duyuru.metin).yazi(.bodyLarge, Renk.metin.opacity(0.9))
                    .lineLimit(acik ? nil : 4)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(olcer { yukseklik = $0 })
                    // Metnin tamamı görünmez ölçülür: 4 satıra sığmıyorsa "Devamı" çıkar.
                    .background(alignment: .top) {
                        Text(duyuru.metin).yazi(.bodyLarge).fixedSize(horizontal: false, vertical: true)
                            .background(olcer { tamYukseklik = $0 }).hidden().accessibilityHidden(true)
                    }
                if acik ? tamYukseklik > 4 * 25 : tamYukseklik > yukseklik + 1 {
                    Text(acik ? "Daha az" : "Devamı").yazi(.labelMedium, Renk.altinAcik)
                }
                Text(altBilgi).yazi(.bodySmall, Renk.metinIkincil)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .overlay(alignment: .leading) { if okunmadi { Rectangle().fill(Renk.kehribar).frame(width: 4) } }
            .kart(kenar: okunmadi ? Renk.kehribar.opacity(0.35) : Renk.kenar, kose: 12)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("announcement_card_\(duyuru.id)")
    }

    private var altBilgi: String {
        [duyuru.gonderen, duyuru.olusturma.map { GoreliZaman.metin($0, simdi: Date()) }].compactMap { $0 }.joined(separator: " · ")
    }

    private func olcer(_ yaz: @escaping (CGFloat) -> Void) -> some View {
        GeometryReader { g in
            Color.clear.onAppear { yaz(g.size.height) }.onChange(of: g.size.height) { yaz($0) }
        }
    }
}

/// Üst çubuktaki megafon + okunmamış sayısı.
struct DuyuruZili: View {
    @ObservedObject var model: DuyurularModel

    var body: some View {
        NavigationLink { DuyurularEkrani(model: model) } label: { ZilEtiketi(sayi: model.okunmamis) }
            .accessibilityLabel(Duyuru.zilAciklamasi(model.okunmamis))
            .accessibilityIdentifier("announcements_button")
    }
}

struct ZilEtiketi: View {
    var sayi: Int

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: "megaphone.fill")
            if sayi > 0 {
                Text(Duyuru.rozet(sayi)).font(.system(size: 12, weight: .bold)).foregroundColor(Renk.zemin)
                    .padding(.horizontal, 6).frame(minWidth: 20, minHeight: 20)
                    .background(Renk.altin).clipShape(Capsule())
            }
        }
        .frame(minWidth: 44, minHeight: 44)
        .contentShape(Rectangle())
    }
}
