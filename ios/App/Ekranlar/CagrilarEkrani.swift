import SwiftUI

/// Garson > Çağrılar (Android `NotificationsTab`). Vardiya kapalıyken çağrılar gizlidir.
struct CagrilarEkrani: View {
    @ObservedObject var model: CagrilarModel
    @ObservedObject var vardiya: VardiyaModel
    var vardiyamiAc: () -> Void
    @State private var iptalEdilecek: Cagri?

    var body: some View {
        VStack(spacing: 0) {
            if let h = serit {
                HataSeridi(hata: h) {
                    model.tekrarDene()
                    vardiya.tekrarDene()
                }
            }
            switch vardiya.durum {
            case .bilinmiyor:
                if serit == nil { ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor") }
            case .kapali:
                ScrollView { KapaliVardiyaKarti(vardiya: vardiya).padding(16).okunurGenislik() }
            case .acik(let v):
                AcikVardiyaSeridi(vardiya: v, ac: vardiyamiAc)
                KapaliUygulamaNotu().padding(.horizontal, 16).padding(.bottom, 8)
                CanliCagriListesi(model: model, serit: serit, iptalEdilecek: $iptalEdilecek)
            }
        }
        .modifier(CagriKatmanlari(model: model, iptalEdilecek: $iptalEdilecek))
        .bildirim($vardiya.bildirim)
    }

    private var serit: VeriHatasi? { VeriHatasi.enOnemli([model.serit, vardiya.serit].compactMap { $0 }) }
}

/// Canlı kartlar ya da "Bekleyen çağrı yok" (garson ve müdür).
struct CanliCagriListesi: View {
    @ObservedObject var model: CagrilarModel
    var serit: VeriHatasi?
    @Binding var iptalEdilecek: Cagri?

    @ViewBuilder var body: some View {
        if !model.satirlar.isEmpty {
            ScrollView {
                LazyVStack(spacing: 12) {
                    ForEach(model.satirlar) { s in
                        CanliSatirKarti(satir: s, islemde: model.islemde,
                                        onayla: { c in Task { await model.onayla(c) } }, iptal: { iptalEdilecek = $0 })
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
                .frame(maxWidth: 720)
                .frame(maxWidth: .infinity)
            }
        } else {
            Spacer()
            if model.yuklendi {
                BosDurum(ikon: "bell", baslik: "Bekleyen çağrı yok",
                         aciklama: "Masalardan gelen garson, hesap ve sipariş çağrıları anında burada belirir.")
                    .accessibilityIdentifier("calls_empty_state")
            } else if serit == nil {
                ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
            }
            Spacer()
        }
    }
}

/// Çağrı listesinin üstündeki katmanlar: onay şeridi, bildirim, iptal nedeni.
struct CagriKatmanlari: ViewModifier {
    @ObservedObject var model: CagrilarModel
    @Binding var iptalEdilecek: Cagri?

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
            .background(Renk.zemin)
            .overlay(alignment: .top) { onaySeridi }
            .animation(.easeOut(duration: 0.25), value: model.satirlar)
            .bildirim($model.bildirim)
            .sheet(item: $iptalEdilecek) { c in
                SiparisIptalSayfasi { neden in Task { await model.iptalEt(c, neden: neden) } }
            }
    }

    @ViewBuilder private var onaySeridi: some View {
        if let o = model.onayOlayi {
            HStack(spacing: 12) {
                Image(systemName: "checkmark.circle.fill").font(.system(size: 26)).foregroundColor(Renk.yesil)
                VStack(alignment: .leading, spacing: 0) {
                    Text("\(CanliCagrilar.masaBasligi(o.masaNo)) Onaylandı").yazi(.titleMedium)
                    Text("\(o.onaylayanAd.isEmpty ? "Personel" : o.onaylayanAd) tarafından onaylandı.").yazi(.bodyMedium, Renk.metinIkincil)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(16)
            .kart(kenar: Renk.altin.opacity(0.4))
            .shadow(radius: 6)
            .padding(16)
            .frame(maxWidth: 720)
            .transition(.move(edge: .top).combined(with: .opacity))
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("live_approval_banner")
            .task(id: "\(o)") {
                UIAccessibility.post(notification: .announcement, argument: "\(CanliCagrilar.masaBasligi(o.masaNo)) onaylandı")
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                if !Task.isCancelled { withAnimation { model.onayOlayi = nil } }
            }
        }
    }
}

/// Faz 2.5'teki anlık bildirime kadar garsonun ve müdürün bilmesi gereken sınır.
struct KapaliUygulamaNotu: View {
    var body: some View {
        HStack(spacing: 6) {
            Image(systemName: "bell.slash").font(.system(size: 12)).foregroundColor(Renk.kehribar).accessibilityHidden(true)
            Text("Uygulama kapalıyken çağrı bildirimi gelmez.").yazi(.bodySmall, Renk.metinIkincil)
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("kapali_uygulama_notu")
    }
}

private struct KapaliVardiyaKarti: View {
    @ObservedObject var vardiya: VardiyaModel

    var body: some View {
        let konumKontrolu = vardiya.sube?.konumKontrolu ?? true
        VStack(spacing: 24) {
            VStack(spacing: 14) {
                VStack(spacing: 14) {
                    HStack(spacing: 6) {
                        Image(systemName: konumKontrolu ? "location.fill" : "location.slash")
                            .font(.system(size: 12)).foregroundColor(konumKontrolu ? Renk.yesil : Renk.metinIkincil)
                        Text(konumKontrolu ? "Konum Doğrulaması Aktif" : "Konum Doğrulaması Kapalı")
                            .yazi(.labelMedium, konumKontrolu ? Renk.metin : Renk.metinIkincil)
                    }
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(Renk.yuzeyIkincil.opacity(konumKontrolu ? 1 : 0.5))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(Renk.kenar))
                    Text("Vardiyanı başlatınca çağrılar görünecek").yazi(.titleMedium)
                }
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("shift_card_closed")
                VardiyayiBaslatDugmesi(model: vardiya).accessibilityIdentifier("start_shift_button")
                KapaliUygulamaNotu()
            }
            .multilineTextAlignment(.center)
            .padding(20)
            .frame(maxWidth: .infinity)
            .kart()
            BosDurum(ikon: "clock", baslik: "Vardiya Kapalı")
        }
    }
}

private struct AcikVardiyaSeridi: View {
    var vardiya: Vardiya
    var ac: () -> Void

    var body: some View {
        TimelineView(.periodic(from: .now, by: 15)) { t in
            let s = VardiyaSeridi(vardiya, simdi: t.date)
            let uzun = s.onem != .normal
            let renk = s.onem == .cokUzun ? Renk.kirmiziMetin : (s.uyari ? Renk.kehribar : Renk.metin)
            Button(action: ac) {
                HStack(spacing: 8) {
                    Circle().fill(vardiya.molada ? Renk.kehribar : Renk.yesil).frame(width: 8, height: 8)
                    VStack(alignment: .leading, spacing: 0) {
                        Text(s.metin).yazi(.labelLarge, renk)
                        if uzun { Text(VardiyaSeridi.uzunVardiyaMesaji).yazi(.bodySmall, renk) }
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(Renk.metinIkincil)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .frame(minHeight: 48)
                .kart(kenar: uzun ? renk : Renk.kenar, kalinlik: uzun ? 2 : 1, kose: 12)
            }
            .accessibilityLabel([s.metin.replacingOccurrences(of: " · ", with: ", "), uzun ? VardiyaSeridi.uzunVardiyaMesaji : nil]
                .compactMap { $0 }.joined(separator: ". "))
            .accessibilityHint("Vardiyam sekmesini açar")
            .accessibilityIdentifier("shift_card_open")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .frame(maxWidth: 720)
    }
}

private struct SiparisIptalSayfasi: View {
    var iptalEt: (String) -> Void
    @Environment(\.dismiss) private var kapat
    @State private var neden = ""
    @State private var hataVar = false
    @FocusState private var odakta: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Siparişi İptal Et").yazi(.titleMedium).accessibilityAddTraits(.isHeader)
                Text("Lütfen siparişin iptal edilme nedenini giriniz:").yazi(.bodyMedium, Renk.metinIkincil)
                TextField("", text: $neden, prompt: Text("İptal nedeni").foregroundColor(Renk.metinIkincil), axis: .vertical)
                    .lineLimit(1...3)
                    .yazi(.bodyLarge)
                    .focused($odakta)
                    .padding(14)
                    .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(hataVar ? Renk.kirmizi : (odakta ? Renk.metin : Renk.metinIkincil)))
                    .onChange(of: neden) { _ in hataVar = false }
                    .accessibilityLabel("İptal nedeni")
                    .accessibilityIdentifier("cancel_reason_input")
                if hataVar { Text("Lütfen iptal nedenini giriniz.").yazi(.bodyMedium, Renk.kirmiziMetin) }
                HStack(spacing: 8) {
                    Button("Vazgeç") { kapat() }
                        .buttonStyle(CerceveDugme(renk: Renk.metinIkincil, kenar: .clear))
                        .accessibilityIdentifier("dismiss_cancel_button")
                    Button("İptal Et") {
                        let n = neden.trimmingCharacters(in: .whitespacesAndNewlines)
                        if n.isEmpty { hataVar = true; return }
                        iptalEt(n)
                        kapat()
                    }
                    .buttonStyle(DolguDugme(zemin: Renk.kirmizi, metin: Renk.metin))
                    .accessibilityIdentifier("confirm_cancel_button")
                }
            }
            .padding(20)
        }
        .background(Renk.yuzey.ignoresSafeArea())
        .presentationDetents([.medium])
        .preferredColorScheme(.dark)
        .onAppear { odakta = true }
    }
}
