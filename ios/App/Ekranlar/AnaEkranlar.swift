import SwiftUI

/// Rol ana ekranları (Android'deki sekme sırası ve adlarıyla). Müdür ve admin sekmeleri Faz 3–4'te dolar.
private struct Sayfa<Icerik: View>: View {
    var baslik: String
    @ViewBuilder var icerik: Icerik

    var body: some View {
        NavigationStack {
            icerik
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Renk.zemin.ignoresSafeArea())
                .navigationTitle(baslik)
                // iOS 26, kökü ScrollView olan ekranda büyük başlığı çizmiyor; küçük başlık her ekranda görünür.
                .navigationBarTitleDisplayMode(.inline)
        }
    }
}

struct YakindaEkrani: View {
    var ikon: String
    var faz: Int

    var body: some View {
        BosDurum(ikon: ikon, baslik: "Yakında", aciklama: "Bu ekran iPhone sürümüne \(faz). fazda gelecek.")
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityIdentifier("yakinda")
    }
}

struct GarsonAnaEkran: View {
    var profil: Profil
    let uyarilar: Uyarilar
    @StateObject private var cagrilar: CagrilarModel
    @StateObject private var vardiya: VardiyaModel
    @StateObject private var duyurular: DuyurularModel
    @Environment(\.scenePhase) private var faz
    @State private var sekme = 0

    init(profil: Profil, arkaUc: ArkaUc, cihaz: Cihaz) {
        self.profil = profil
        uyarilar = cihaz.uyarilar
        _cagrilar = StateObject(wrappedValue: CagrilarModel(arkaUc: arkaUc, profil: profil, uyarici: cihaz.cagriUyaricisi()))
        _vardiya = StateObject(wrappedValue: VardiyaModel(arkaUc: arkaUc, konum: cihaz.konum, profil: profil))
        _duyurular = StateObject(wrappedValue: DuyurularModel(arkaUc: arkaUc, profil: profil))
    }

    var body: some View {
        TabView(selection: $sekme) {
            Sayfa(baslik: "Çağrılar") {
                CagrilarEkrani(model: cagrilar, vardiya: vardiya, vardiyamiAc: { sekme = 2 })
                    .toolbar { ToolbarItem(placement: .navigationBarTrailing) { DuyuruZili(model: duyurular) } }
            }
            .tabItem { Label("Çağrılar", systemImage: "bell.fill") }.tag(0)
            Sayfa(baslik: "İşlem Geçmişim") { GecmisEkrani(model: cagrilar) }
                .tabItem { Label("Geçmiş", systemImage: "clock.arrow.circlepath") }.tag(1)
            Sayfa(baslik: "Vardiyam") { VardiyamEkrani(model: vardiya) }
                .tabItem { Label("Vardiyam", systemImage: "clock.fill") }.tag(2)
            Sayfa(baslik: "Profilim") { ProfilEkrani(profil: profil, vardiya: vardiya, duyurular: duyurular, uyarilar: uyarilar) }
                .tabItem { Label("Profilim", systemImage: "person.fill") }.tag(3)
        }
        .modifier(KonumPenceresi(model: vardiya))
        .onAppear(perform: baslat)
        .onDisappear {
            cagrilar.durdur()
            vardiya.durdur()
            duyurular.durdur()
            uyarilar.hepsiniDurdur()
        }
        .onChange(of: vardiya.calisiyor) { cagrilar.sesiAyarla(acik: $0) }
        .onChange(of: faz) { yeni in
            cagrilar.arkaPlanda(yeni == .background)
            if yeni == .active { baslat() }
            if yeni == .background { uyarilar.hepsiniDurdur() }
        }
    }

    private func baslat() {
        vardiya.baslat()
        cagrilar.baslat()
        duyurular.baslat()
        cagrilar.sesiAyarla(acik: vardiya.calisiyor)
    }
}

struct MudurAnaEkran: View {
    var profil: Profil

    var body: some View {
        TabView {
            Sayfa(baslik: "Çağrılar") { YakindaEkrani(ikon: "bell", faz: 3).hesapMenusu() }
                .tabItem { Label("Çağrılar", systemImage: "bell.fill") }
            Sayfa(baslik: "Çağrı Geçmişi") { YakindaEkrani(ikon: "clock.arrow.circlepath", faz: 3).hesapMenusu() }
                .tabItem { Label("Geçmiş", systemImage: "clock.arrow.circlepath") }
            Sayfa(baslik: "Ekip") { YakindaEkrani(ikon: "person.2", faz: 3).hesapMenusu() }
                .tabItem { Label("Ekip", systemImage: "person.2.fill") }
        }
    }
}

struct AdminAnaEkran: View {
    var profil: Profil

    var body: some View {
        Sayfa(baslik: "Şubeler") { YakindaEkrani(ikon: "building.2", faz: 4).hesapMenusu() }
    }
}

/// Mutfak / bar / komi: sipariş özelliği (ORDERS_ENABLED) kapalı olduğu için ilk sekme Android'de de "Yakında".
struct PersonelAnaEkran: View {
    var profil: Profil
    let uyarilar: Uyarilar
    @StateObject private var vardiya: VardiyaModel
    @StateObject private var duyurular: DuyurularModel
    @Environment(\.scenePhase) private var faz

    init(profil: Profil, arkaUc: ArkaUc, cihaz: Cihaz) {
        self.profil = profil
        uyarilar = cihaz.uyarilar
        _vardiya = StateObject(wrappedValue: VardiyaModel(arkaUc: arkaUc, konum: cihaz.konum, profil: profil))
        _duyurular = StateObject(wrappedValue: DuyurularModel(arkaUc: arkaUc, profil: profil))
    }

    var body: some View {
        TabView {
            Sayfa(baslik: profil.rol.etiket) {
                BosDurum(ikon: "fork.knife", baslik: "Yakında",
                         aciklama: "\(profil.rol.etiket) ekranı hazırlanıyor. Vardiya ve mola işlemleriniz şimdiden çalışır.")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .tabItem { Label(profil.rol.etiket, systemImage: "fork.knife") }
            Sayfa(baslik: "Vardiyam") { VardiyamEkrani(model: vardiya) }
                .tabItem { Label("Vardiyam", systemImage: "clock.fill") }
            Sayfa(baslik: "Profilim") { ProfilEkrani(profil: profil, vardiya: vardiya, duyurular: duyurular, uyarilar: uyarilar) }
                .tabItem { Label("Profilim", systemImage: "person.fill") }
        }
        .modifier(KonumPenceresi(model: vardiya))
        .onAppear(perform: baslat)
        .onDisappear {
            vardiya.durdur()
            duyurular.durdur()
            uyarilar.hepsiniDurdur()
        }
        .onChange(of: faz) { yeni in
            if yeni == .active { baslat() }
            if yeni == .background { uyarilar.hepsiniDurdur() }
        }
    }

    private func baslat() {
        vardiya.baslat()
        duyurular.baslat()
    }
}

/// Müdür ve admin üst çubuğundaki ⋮ menüsü.
private struct HesapMenusu: View {
    @EnvironmentObject private var oturum: OturumModel
    @State private var cikisOnayi = false

    var body: some View {
        Menu {
            Link(destination: Baglantilar.gizlilik) { Label(Baglantilar.gizlilikEtiketi, systemImage: "lock") }
            Button(role: .destructive) { cikisOnayi = true } label: {
                Label("Çıkış Yap", systemImage: "rectangle.portrait.and.arrow.right")
            }
        } label: {
            Image(systemName: "ellipsis").frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .accessibilityLabel("Diğer işlemler")
        .accessibilityIdentifier("hesap_menusu")
        .alert("Çıkış Yap", isPresented: $cikisOnayi) {
            Button("Vazgeç", role: .cancel) {}
            Button("Çıkış Yap", role: .destructive) { oturum.cikisYap() }
        } message: { Text("Çıkış yapılsın mı?") }
    }
}

private extension View {
    func hesapMenusu() -> some View {
        toolbar { ToolbarItem(placement: .navigationBarTrailing) { HesapMenusu() } }
    }
}

struct ProfilEkrani: View {
    var profil: Profil
    @ObservedObject var vardiya: VardiyaModel
    @ObservedObject var duyurular: DuyurularModel
    let uyarilar: Uyarilar
    @EnvironmentObject private var oturum: OturumModel
    @State private var cikisOnayi = false

    var body: some View {
        let okunmamis = duyurular.okunmamis
        ScrollView {
            VStack(spacing: 16) {
                VStack(spacing: 4) {
                    Image(systemName: "person.crop.circle.fill").font(.system(size: 56)).foregroundColor(Renk.altinAcik).accessibilityHidden(true)
                    Text(profil.ad.isEmpty ? profil.kullaniciAdi : profil.ad).yazi(.headlineSmall)
                    Text("@\(profil.kullaniciAdi) · \(profil.rol.hesapEtiketi)").yazi(.bodyMedium, Renk.metinIkincil)
                }
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(20)
                .kart()
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("profil_karti")

                VStack(spacing: 0) {
                    NavigationLink { DuyurularEkrani(model: duyurular) } label: {
                        MenuSatiri(ikon: "megaphone.fill", baslik: "Duyurular", aciklama: "Yönetim ve müdür duyuruları",
                                   rozet: okunmamis > 0 ? "\(okunmamis) yeni" : nil)
                    }
                    .accessibilityIdentifier("profile_announcements")
                    Divider().overlay(Renk.kenar)
                    NavigationLink { AyarlarEkrani(uyarilar: uyarilar) } label: {
                        MenuSatiri(ikon: "speaker.wave.2.fill", baslik: "Ses ve Bildirim Ayarları", aciklama: "Zil sesleri, ses seviyesi ve titreşim")
                    }
                    .accessibilityIdentifier("profile_settings")
                    Divider().overlay(Renk.kenar)
                    NavigationLink { HakkindaEkrani() } label: {
                        MenuSatiri(ikon: "info.circle.fill", baslik: "Uygulama Hakkında", aciklama: "QR Servis · v\(Surum.metin)")
                    }
                    .accessibilityIdentifier("profile_about")
                    Divider().overlay(Renk.kenar)
                    Link(destination: Baglantilar.gizlilik) {
                        MenuSatiri(ikon: "lock.fill", baslik: Baglantilar.gizlilikEtiketi, aciklama: "Tarayıcıda açılır")
                    }
                    Divider().overlay(Renk.kenar)
                    Button { cikisOnayi = true } label: {
                        MenuSatiri(ikon: "rectangle.portrait.and.arrow.right", baslik: "Çıkış Yap", aciklama: "Hesaptan güvenli çıkış yapın", renk: Renk.kirmiziMetin)
                    }
                    .accessibilityIdentifier("logout_button")
                }
                .kart()
            }
            .padding(16)
            .okunurGenislik()
        }
        .alert("Çıkış Yap", isPresented: $cikisOnayi) {
            Button("Vazgeç", role: .cancel) {}
            Button("Çıkış Yap", role: .destructive) { oturum.cikisYap() }
        } message: {
            Text(vardiya.acikVardiya != nil
                 ? "Oturumunuzu kapatmak istediğinize emin misiniz? Vardiyanız açık; çıkış vardiyayı bitirmez. Önce Vardiyam sekmesinden bitirmeniz önerilir."
                 : "Oturumunuzu kapatmak istediğinize emin misiniz?")
        }
    }
}
