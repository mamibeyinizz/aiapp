import SwiftUI

/// Rol ana ekranları (Android'deki sekme sırası ve adlarıyla). Faz 1'de yalnız garsonun Çağrılar sekmesi doludur.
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
    @StateObject private var cagrilar: CagrilarModel
    @Environment(\.scenePhase) private var faz
    @State private var sekme = 0

    init(profil: Profil, arkaUc: ArkaUc) {
        self.profil = profil
        _cagrilar = StateObject(wrappedValue: CagrilarModel(arkaUc: arkaUc, profil: profil))
    }

    var body: some View {
        TabView(selection: $sekme) {
            Sayfa(baslik: "Çağrılar") { CagrilarEkrani(model: cagrilar, vardiyamiAc: { sekme = 2 }) }
                .tabItem { Label("Çağrılar", systemImage: "bell.fill") }.tag(0)
            Sayfa(baslik: "İşlem Geçmişim") { YakindaEkrani(ikon: "clock.arrow.circlepath", faz: 2) }
                .tabItem { Label("Geçmiş", systemImage: "clock.arrow.circlepath") }.tag(1)
            Sayfa(baslik: "Vardiyam") { YakindaEkrani(ikon: "clock", faz: 2) }
                .tabItem { Label("Vardiyam", systemImage: "clock.fill") }.tag(2)
            Sayfa(baslik: "Profilim") { ProfilEkrani(profil: profil, vardiyaAcik: vardiyaAcik) }
                .tabItem { Label("Profilim", systemImage: "person.fill") }.tag(3)
        }
        .onAppear { cagrilar.baslat() }
        .onDisappear { cagrilar.durdur() }
        .onChange(of: faz) { yeni in if yeni == .active { cagrilar.baslat() } }
    }

    private var vardiyaAcik: Bool {
        if case .acik = cagrilar.vardiya { return true }
        return false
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

    var body: some View {
        TabView {
            Sayfa(baslik: profil.rol.etiket) {
                BosDurum(ikon: "fork.knife", baslik: "Yakında", aciklama: "\(profil.rol.etiket) ekranı hazırlanıyor.")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .tabItem { Label(profil.rol.etiket, systemImage: "fork.knife") }
            Sayfa(baslik: "Vardiyam") { YakindaEkrani(ikon: "clock", faz: 2) }
                .tabItem { Label("Vardiyam", systemImage: "clock.fill") }
            Sayfa(baslik: "Profilim") { ProfilEkrani(profil: profil, vardiyaAcik: false) }
                .tabItem { Label("Profilim", systemImage: "person.fill") }
        }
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
    var vardiyaAcik: Bool
    @EnvironmentObject private var oturum: OturumModel
    @State private var cikisOnayi = false

    var body: some View {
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

                Link(destination: Baglantilar.gizlilik) { satir(Baglantilar.gizlilikEtiketi, "lock.fill", Renk.metin) }
                Button { cikisOnayi = true } label: { satir("Çıkış Yap", "rectangle.portrait.and.arrow.right", Renk.kirmiziMetin) }
                    .accessibilityIdentifier("logout_button")
                Text("Sürüm \(Self.surum)").yazi(.bodySmall, Renk.metinIkincil)
            }
            .padding(16)
            .frame(maxWidth: 720)
            .frame(maxWidth: .infinity)
        }
        .alert("Çıkış Yap", isPresented: $cikisOnayi) {
            Button("Vazgeç", role: .cancel) {}
            Button("Çıkış Yap", role: .destructive) { oturum.cikisYap() }
        } message: {
            Text(vardiyaAcik
                 ? "Oturumunuzu kapatmak istediğinize emin misiniz? Vardiyanız açık; çıkış vardiyayı bitirmez."
                 : "Oturumunuzu kapatmak istediğinize emin misiniz?")
        }
    }

    private static var surum: String {
        let b = Bundle.main.infoDictionary
        return "\(b?["CFBundleShortVersionString"] as? String ?? "?") (\(b?["CFBundleVersion"] as? String ?? "?"))"
    }

    private func satir(_ metin: String, _ ikon: String, _ renk: Color) -> some View {
        HStack(spacing: 12) {
            Image(systemName: ikon).foregroundColor(renk).frame(width: 24)
            Text(metin).yazi(.titleMedium, renk).frame(maxWidth: .infinity, alignment: .leading)
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(Renk.metinIkincil)
        }
        .padding(16)
        .frame(minHeight: 56)
        .kart()
    }
}
