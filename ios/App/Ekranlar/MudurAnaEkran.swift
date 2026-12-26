import SwiftUI

/// Üst çubuktan ve şeritten açılan müdür sayfaları.
enum MudurHedefi: Hashable {
    case duyurular
    case ayarlar
    case rapor
    case konum
    case hesapSilme
    case kisi(EkipUyesi)
}

/// Android `ManagerMainScreen`: Çağrılar, Geçmiş, Ekip; duyuru zili ve ⋮ menüsü her sekmede.
struct MudurAnaEkran: View {
    private let profil: Profil
    private let arkaUc: ArkaUc
    private let konum: KonumServisi
    private let uyarilar: Uyarilar
    @StateObject private var cagrilar: CagrilarModel
    @StateObject private var gecmis: CagriGecmisiModel
    @StateObject private var ekip: EkipModel
    @StateObject private var duyurular: DuyurularModel
    @StateObject private var gonderilenler: GonderilenlerModel
    @Environment(\.scenePhase) private var faz

    init(profil: Profil, arkaUc: ArkaUc, cihaz: Cihaz) {
        self.profil = profil
        self.arkaUc = arkaUc
        konum = cihaz.konum
        uyarilar = cihaz.uyarilar
        _cagrilar = StateObject(wrappedValue: CagrilarModel(arkaUc: arkaUc, profil: profil, uyarici: cihaz.cagriUyaricisi()))
        _gecmis = StateObject(wrappedValue: CagriGecmisiModel(arkaUc: arkaUc, profil: profil))
        _ekip = StateObject(wrappedValue: EkipModel(arkaUc: arkaUc, profil: profil))
        _gonderilenler = StateObject(wrappedValue: GonderilenlerModel(arkaUc: arkaUc, profil: profil))
        _duyurular = StateObject(wrappedValue: DuyurularModel(arkaUc: arkaUc, profil: profil))
    }

    var body: some View {
        TabView {
            sayfa("Çağrılar") { git in MudurCagrilarEkrani(model: cagrilar, duyurular: duyurular) { git(.duyurular) } }
                .tabItem { Label("Çağrılar", systemImage: "bell.fill") }
            sayfa("Çağrı Geçmişi") { _ in CagriGecmisiEkrani(model: gecmis) }
                .tabItem { Label("Geçmiş", systemImage: "clock.arrow.circlepath") }
            sayfa("Ekip") { git in EkipEkrani(model: ekip) { git(.kisi($0)) } }
                .tabItem { Label("Ekip", systemImage: "person.2.fill") }
        }
        .onAppear(perform: baslat)
        .onDisappear {
            cagrilar.durdur()
            duyurular.durdur()
            ekip.durdur()
            gonderilenler.durdur()
            uyarilar.hepsiniDurdur()
        }
        .onChange(of: faz) { yeni in
            cagrilar.arkaPlanda(yeni == .background)
            if yeni == .active { baslat() }
            if yeni == .background { uyarilar.hepsiniDurdur() }
        }
    }

    /// Müdürde vardiya yok: liste ve çağrı sesi hep açık.
    private func baslat() {
        cagrilar.baslat()
        duyurular.baslat()
        ekip.baslat()
        gonderilenler.baslat()
        cagrilar.sesiAyarla(acik: true)
    }

    private func sayfa<I: View>(_ baslik: String, @ViewBuilder _ icerik: @escaping (@escaping (MudurHedefi) -> Void) -> I) -> some View {
        MudurSayfasi(baslik: baslik, duyurular: duyurular, icerik: icerik, hedef: hedef)
    }

    @ViewBuilder private func hedef(_ h: MudurHedefi) -> some View {
        switch h {
        case .duyurular: MudurDuyurulariEkrani(gelen: duyurular, giden: gonderilenler, ekip: ekip)
        case .ayarlar: AyarlarEkrani(uyarilar: uyarilar)
        case .rapor: GunRaporuEkrani(arkaUc: arkaUc, profil: profil)
        case .konum: SubeKonumuEkrani(arkaUc: arkaUc, konum: konum, profil: profil)
        case .hesapSilme: HesapSilmeEkrani(vardiyaAcik: false)
        case .kisi(let u): KisiDetayiEkrani(uye: u, ekip: ekip)
        }
    }
}

private struct MudurSayfasi<Icerik: View, Hedef: View>: View {
    var baslik: String
    @ObservedObject var duyurular: DuyurularModel
    var icerik: (@escaping (MudurHedefi) -> Void) -> Icerik
    var hedef: (MudurHedefi) -> Hedef
    @State private var yol: [MudurHedefi] = []

    var body: some View {
        let okunmamis = duyurular.okunmamisYonetim
        NavigationStack(path: $yol) {
            icerik { yol.append($0) }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Renk.zemin.ignoresSafeArea())
                .solBaslik(baslik)
                .navigationDestination(for: MudurHedefi.self, destination: hedef)
                .toolbar {
                    ToolbarItemGroup(placement: .navigationBarTrailing) {
                        Button { yol.append(.duyurular) } label: { ZilEtiketi(sayi: okunmamis) }
                            .accessibilityLabel(Duyuru.zilAciklamasi(okunmamis))
                            .accessibilityIdentifier("announcements_button")
                        HesapMenusu {
                            Button { yol.append(.rapor) } label: { Label("Gün Sonu Raporu", systemImage: "chart.bar.doc.horizontal") }
                            Button { yol.append(.ayarlar) } label: { Label("Ayarlar", systemImage: "speaker.wave.2") }
                            Button { yol.append(.konum) } label: { Label("Şube Konumu", systemImage: "mappin.and.ellipse") }
                            Button(role: .destructive) { yol.append(.hesapSilme) } label: { Label(HesapSilmeEkrani.baslik, systemImage: "trash") }
                        }
                    }
                }
        }
    }
}

/// Garsonla aynı canlı liste; vardiya şartı yok, "Onaylananları gizle" ve yönetim duyurusu şeridi var.
struct MudurCagrilarEkrani: View {
    @ObservedObject var model: CagrilarModel
    @ObservedObject var duyurular: DuyurularModel
    var duyurulariAc: () -> Void
    @State private var iptalEdilecek: Cagri?
    @State private var gizlemeOnayi = false

    var body: some View {
        VStack(spacing: 0) {
            if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            VStack(spacing: 8) {
                if duyurular.okunmamisYonetim > 0 { duyuruSeridi }
                HStack(spacing: 12) {
                    Text("Bekleyen ve son \(CagriDurumu.islenenGorunmeSuresi) saniyede onaylanan çağrılar")
                        .yazi(.bodyMedium, Renk.metinIkincil)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Button { gizlemeOnayi = true } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "eye.slash").font(.system(size: 14)).foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
                            Text("Onaylananları gizle").yazi(.labelMedium)
                        }
                        .padding(.horizontal, 12)
                        .frame(minHeight: 48)
                        .background(Renk.yuzeyIkincil)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(Renk.kenar))
                    }
                    .accessibilityIdentifier("clear_approved_button")
                }
                KapaliUygulamaNotu()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .okunurGenislik()
            CanliCagriListesi(model: model, serit: model.serit, iptalEdilecek: $iptalEdilecek)
        }
        .modifier(CagriKatmanlari(model: model, iptalEdilecek: $iptalEdilecek))
        .alert("Onaylananları gizle", isPresented: $gizlemeOnayi) {
            Button("Vazgeç", role: .cancel) {}
            Button("Gizle") { model.onaylananlariGizle() }
        } message: {
            Text("Onaylanan ve iptal edilen çağrılar bu listeden gizlensin mi? Çağrı Geçmişi'nde görünmeye devam eder.")
        }
    }

    private var duyuruSeridi: some View {
        Button(action: duyurulariAc) {
            HStack(spacing: 8) {
                Image(systemName: "megaphone.fill").font(.system(size: 14)).foregroundColor(Renk.altinAcik).accessibilityHidden(true)
                Text("Yönetimden \(duyurular.okunmamisYonetim) yeni duyurunuz var").yazi(.labelLarge)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text("Görüntüle").yazi(.labelMedium, Renk.altinAcik).accessibilityHidden(true)
                Image(systemName: "chevron.right").font(.system(size: 12, weight: .semibold)).foregroundColor(Renk.altinAcik).accessibilityHidden(true)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .frame(minHeight: 48)
            .kart(kenar: Renk.altin.opacity(0.45), kose: 12)
        }
        .accessibilityHint("Duyuruları açar")
        .accessibilityIdentifier("management_announcement_banner")
    }
}
