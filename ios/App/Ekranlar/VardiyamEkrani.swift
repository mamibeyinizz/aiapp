import SwiftUI

/// Vardiyam sekmesi (Android `WaiterShiftTab`): başlat, molaya çık/dön, bitir, mola geçmişi.
struct VardiyamEkrani: View {
    @ObservedObject var model: VardiyaModel
    @State private var bitirOnayi = false
    @State private var kisaMolaOnayi = false

    var body: some View {
        VStack(spacing: 0) {
            if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            switch model.durum {
            case .bilinmiyor:
                if model.serit == nil { ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor") }
            case .kapali:
                ScrollView { kapali.padding(16).okunurGenislik() }
            case .acik(let v):
                ScrollView {
                    VStack(spacing: 16) {
                        // Süreler saniyede bir yenilenir; yalnız bu iki kart yeniden çizilir.
                        TimelineView(.periodic(from: .now, by: 1)) { t in DurumKarti(vardiya: v, simdi: t.date) }
                        islemler(v)
                        TimelineView(.periodic(from: .now, by: 1)) { t in MolaGecmisi(molalar: model.molalar, simdi: t.date) }
                    }
                    .padding(16)
                    .okunurGenislik()
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .bildirim($model.bildirim)
    }

    private var kapali: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Circle().fill(Renk.metinIkincil.opacity(0.5)).frame(width: 10, height: 10)
                Text("Vardiya Kapalı").yazi(.titleMedium)
            }
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("vardiya_kapali")
            Text("Vardiyanızı başlattığınızda çağrı bildirimlerini almaya başlar ve masalardan gelen istekleri yanıtlayabilirsiniz.")
                .yazi(.bodyMedium, Renk.metinIkincil)
            VardiyayiBaslatDugmesi(model: model).accessibilityIdentifier("start_shift_button_tab")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kose: 14)
    }

    private func islemler(_ v: Vardiya) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Vardiya İşlemleri").yazi(.titleMedium).accessibilityAddTraits(.isHeader)
            HStack(spacing: 10) {
                Button {
                    if model.kisaMola { kisaMolaOnayi = true } else { Task { await model.molaDegistir() } }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: v.molada ? "play.fill" : "pause.fill").foregroundColor(v.molada ? Renk.yesil : Renk.kehribar)
                        Text(v.molada ? "Moladan Dön" : "Molaya Çık")
                    }
                }
                .buttonStyle(DolguDugme(zemin: Renk.yuzeyIkincil, metin: Renk.metin, kenar: (v.molada ? Renk.yesil : Renk.kehribar).opacity(0.5)))
                .disabled(model.mesgul)
                .accessibilityIdentifier(v.molada ? "end_break_button_tab" : "start_break_button_tab")
                .alert("Moladan Dön", isPresented: $kisaMolaOnayi) {
                    Button("Vazgeç", role: .cancel) {}
                    Button("Bitir") { Task { await model.molaDegistir() } }
                } message: { Text("Mola 30 saniyeden kısa, yine de bitirilsin mi?") }

                Button("Vardiyayı Bitir") { bitirOnayi = true }
                    .buttonStyle(DolguDugme(zemin: .clear, metin: Renk.kirmiziMetin, kenar: Renk.kirmizi.opacity(0.5)))
                    .disabled(model.mesgul)
                    .accessibilityIdentifier("end_shift_button_tab")
                    .alert("Vardiyayı Bitir", isPresented: $bitirOnayi) {
                        Button("Vazgeç", role: .cancel) {}
                        Button("Vardiyayı Bitir", role: .destructive) { Task { await model.vardiyayiBitir() } }
                    } message: {
                        Text("Aktif vardiyanızı bitirmek istediğinize emin misiniz? Çağrı bildirimleri durdurulacaktır.")
                    }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kose: 14)
    }
}

/// Çağrılar ve Vardiyam ekranlarının ortak düğmesi.
struct VardiyayiBaslatDugmesi: View {
    @ObservedObject var model: VardiyaModel

    var body: some View {
        Button { Task { await model.vardiyayiBaslat() } } label: {
            HStack(spacing: 8) {
                if model.mesgul { ProgressView().tint(Renk.altinAcik) } else { Image(systemName: "play.fill").foregroundColor(Renk.altinAcik) }
                Text("Vardiyayı Başlat")
            }
        }
        .buttonStyle(DolguDugme(zemin: Renk.yuzeyIkincil, metin: Renk.metin, kenar: Renk.altin.opacity(0.5)))
        .disabled(model.mesgul)
    }
}

private struct DurumKarti: View {
    var vardiya: Vardiya
    var simdi: Date

    var body: some View {
        let onem = VardiyaSeridi(vardiya, simdi: simdi).onem
        let vurgu: Color? = onem == .cokUzun ? Renk.kirmiziMetin : (onem == .uzun ? Renk.kehribar : nil)
        let uzunMola = vardiya.molada ? VardiyaZamani.uzunMolaEtiketi(vardiya.molaBaslangic, simdi: simdi) : nil
        let gecen = VardiyaZamani.gecenSure(vardiya.baslangic, simdi: simdi)
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Circle().fill(vardiya.molada ? Renk.kehribar : Renk.yesil).frame(width: 10, height: 10)
                Text(vardiya.molada ? (uzunMola ?? "Molada") : "Vardiya Açık — Çalışıyor")
                    .yazi(.titleMedium, uzunMola == nil ? Renk.metin : Renk.kehribar)
            }
            HStack(alignment: .top) {
                deger("Başlangıç Zamanı", vardiya.baslangic.map { GoreliZaman.vardiyaBaslangici($0, simdi: simdi) } ?? "--:--", Renk.metin, .leading)
                Spacer()
                deger("Geçen Süre", sure(gecen), vurgu ?? Renk.altinAcik, .trailing)
            }
            switch gecen {
            case .cokUzun: uyari(VardiyaZamani.cokUzunMesaji, Renk.kehribar)
            case .okunamadi: uyari(VardiyaZamani.okunamadiMesaji, Renk.metinIkincil)
            case .sure: if let vurgu { uyari(VardiyaSeridi.uzunVardiyaMesaji, vurgu) }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kenar: vurgu?.opacity(0.7) ?? (vardiya.molada ? Renk.kehribar : Renk.yesil).opacity(0.4), kose: 14)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("shift_hero_card")
    }

    private func sure(_ g: VardiyaZamani.GecenSure) -> String {
        if case .sure(let m) = g { return m }
        return "--"
    }

    private func deger(_ baslik: String, _ metin: String, _ renk: Color, _ hiza: HorizontalAlignment) -> some View {
        VStack(alignment: hiza, spacing: 0) {
            Text(baslik).yazi(.bodyMedium, Renk.metinIkincil)
            Text(metin).yazi(.titleLarge, renk)
        }
        .multilineTextAlignment(hiza == .trailing ? .trailing : .leading)
    }

    private func uyari(_ m: String, _ renk: Color) -> some View { Text(m).yazi(.bodyMedium, renk) }
}

private struct MolaGecmisi: View {
    var molalar: [Mola]
    var simdi: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Mola Geçmişi").yazi(.titleMedium).accessibilityAddTraits(.isHeader)
                Spacer()
                Text(VardiyaZamani.molaSayisi(molalar)).yazi(.bodyMedium, Renk.metinIkincil).accessibilityIdentifier("mola_sayisi")
            }
            if molalar.isEmpty {
                Text("Bu vardiyada henüz molaya çıkılmadı.").yazi(.bodyMedium, Renk.metinIkincil).padding(.vertical, 8)
            }
            ForEach(Array(molalar.enumerated()), id: \.element.id) { i, m in
                let satir = VardiyaZamani.molaSatiri(m, simdi: simdi)
                if i > 0 { Divider().overlay(Renk.kenar) }
                HStack(alignment: .firstTextBaseline) {
                    Text("Mola \(molalar.count - i)").yazi(.bodyMedium)
                    Spacer(minLength: 12)
                    Text(satir.metin).yazi(.bodyMedium, satir.uyari ? Renk.kehribar : Renk.metinIkincil).multilineTextAlignment(.trailing)
                }
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("mola_satiri_\(i)")
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kose: 14)
    }
}

/// Konum izni açıklaması / kapalı izin seçenekleri. Vardiya iki sekmeden başlatılabildiği için sekmelerin üstünde durur.
struct KonumPenceresi: ViewModifier {
    @ObservedObject var model: VardiyaModel
    @Environment(\.openURL) private var ac

    func body(content: Content) -> some View {
        content.alert("Konum izni", isPresented: Binding(get: { model.konumSorusu != nil }, set: { if !$0 { model.konumSorusu = nil } }),
                      presenting: model.konumSorusu) { soru in
            switch soru {
            case .aciklama:
                // App Store 5.1.1(iv): sistem penceresinden önceki açıklamada yalnız "devam" bulunur; kararı sistem penceresi alır.
                Button("Devam") { Task { await model.izinIsteVeBaslat() } }
            case .izinKapali:
                Button("Konumsuz Başlat") { Task { await model.konumsuzBaslat() } }
                Button("Ayarları Aç") { if let u = URL(string: UIApplication.openSettingsURLString) { ac(u) } }
                Button("Vazgeç", role: .cancel) {}
            }
        } message: { Text($0.metin) }
    }
}
