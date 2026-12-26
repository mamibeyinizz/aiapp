import SwiftUI

@main
struct QRServisApp: App {
    private let arkaUc: ArkaUc?
    private let cihaz: Cihaz

    init() {
        Gorunum.uygula()
        arkaUc = Self.arkaUcSec()
        cihaz = Cihaz(konum: Self.konumSec(), ses: SesMotoru(), ayarlar: SesAyarlari())
    }

    var body: some Scene {
        WindowGroup {
            if let arkaUc { KokEkran(arkaUc: arkaUc, cihaz: cihaz) } else { Color.black }
        }
    }

    private static func konumSec() -> KonumServisi {
        #if DEBUG
        let secenekler = ProcessInfo.processInfo.arguments
        if secenekler.contains("-demoVeri") {
            // -demoKonum izin | red | uzak | kapali
            switch secenekler.firstIndex(of: "-demoKonum").flatMap({ secenekler.indices.contains($0 + 1) ? secenekler[$0 + 1] : nil }) {
            case "red": return DemoKonum(izinYaniti: .reddedildi)
            case "uzak": return DemoKonum(sonuc: .success(DemoKonum.uzakta))
            case "kapali": return DemoKonum(izin: .reddedildi)
            default: return DemoKonum()
            }
        }
        #endif
        return CihazKonumu()
    }

    private static func arkaUcSec() -> ArkaUc? {
        #if DEBUG
        let surec = ProcessInfo.processInfo
        // Birim testlerinin taşıyıcısıyken uygulama kendi başına hiçbir şey yapmaz.
        if surec.environment["XCTestConfigurationFilePath"] != nil { return nil }
        if surec.arguments.contains("-temizOturum"), let ad = Bundle.main.bundleIdentifier {
            UserDefaults.standard.removePersistentDomain(forName: ad)
        }
        if surec.arguments.contains("-demoVeri") {
            // -demoOturum <kullanıcı adı>: konusu giriş olmayan testler oturumu açık başlar. Yalnız bellek içi demo sunucusunda vardır.
            let i = surec.arguments.firstIndex(of: "-demoOturum")
            return DemoArkaUc(hazirOturum: i.flatMap { surec.arguments.indices.contains($0 + 1) ? surec.arguments[$0 + 1] : nil })
        }
        if surec.arguments.contains("-emulator") { return FirebaseArkaUc(emulator: true) }
        #endif
        return FirebaseArkaUc()
    }
}

/// Oturuma göre giriş ekranı ya da rolün ana ekranı.
struct KokEkran: View {
    @StateObject private var oturum: OturumModel
    private let cihaz: Cihaz

    init(arkaUc: ArkaUc, cihaz: Cihaz) {
        _oturum = StateObject(wrappedValue: OturumModel(arkaUc: arkaUc))
        self.cihaz = cihaz
    }

    var body: some View {
        Group {
            switch oturum.durum {
            case .cikis: GirisEkrani()
            case .silmeYarim: SilmeYarimEkrani()
            case .acik(let p):
                AnaEkran(profil: p, arkaUc: oturum.arkaUc, cihaz: cihaz)
                    .id("\(p.uid)|\(p.rol.rawValue)|\(p.subeId)")  // hesap/rol/şube değişince dinleyiciler baştan kurulur
            }
        }
        .environmentObject(oturum)
        .preferredColorScheme(.dark)
        .tint(Renk.altinAcik)
    }
}

struct AnaEkran: View {
    var profil: Profil
    var arkaUc: ArkaUc
    var cihaz: Cihaz

    var body: some View {
        switch profil.rol {
        case .garson: GarsonAnaEkran(profil: profil, arkaUc: arkaUc, cihaz: cihaz)
        case .mudur: MudurAnaEkran(profil: profil, arkaUc: arkaUc, cihaz: cihaz)
        case .admin: AdminAnaEkran(profil: profil, arkaUc: arkaUc, cihaz: cihaz)
        case .mutfak, .bar, .komi: PersonelAnaEkran(profil: profil, arkaUc: arkaUc, cihaz: cihaz)
        }
    }
}

enum Baglantilar {
    /// Android `Gizlilik.POLITIKA_URL`.
    static let gizlilik = URL(string: "https://qrmenuofficial.com/gizlilik/personel-uygulamasi/")!
    static let gizlilikEtiketi = "Gizlilik politikası"
}
