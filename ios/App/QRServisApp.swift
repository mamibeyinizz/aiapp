import SwiftUI

@main
struct QRServisApp: App {
    private let arkaUc: ArkaUc?

    init() {
        Gorunum.uygula()
        arkaUc = Self.arkaUcSec()
    }

    var body: some Scene {
        WindowGroup {
            if let arkaUc { KokEkran(arkaUc: arkaUc) } else { Color.black }
        }
    }

    private static func arkaUcSec() -> ArkaUc? {
        #if DEBUG
        let surec = ProcessInfo.processInfo
        // Birim testlerinin taşıyıcısıyken uygulama kendi başına hiçbir şey yapmaz.
        if surec.environment["XCTestConfigurationFilePath"] != nil { return nil }
        if surec.arguments.contains("-temizOturum"), let ad = Bundle.main.bundleIdentifier {
            UserDefaults.standard.removePersistentDomain(forName: ad)
        }
        if surec.arguments.contains("-demoVeri") { return DemoArkaUc() }
        if surec.arguments.contains("-emulator") { return FirebaseArkaUc(emulator: true) }
        #endif
        return FirebaseArkaUc()
    }
}

/// Oturuma göre giriş ekranı ya da rolün ana ekranı.
struct KokEkran: View {
    @StateObject private var oturum: OturumModel

    init(arkaUc: ArkaUc) { _oturum = StateObject(wrappedValue: OturumModel(arkaUc: arkaUc)) }

    var body: some View {
        Group {
            switch oturum.durum {
            case .cikis: GirisEkrani()
            case .acik(let p):
                AnaEkran(profil: p, arkaUc: oturum.arkaUc)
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

    var body: some View {
        switch profil.rol {
        case .garson: GarsonAnaEkran(profil: profil, arkaUc: arkaUc)
        case .mudur: MudurAnaEkran(profil: profil)
        case .admin: AdminAnaEkran(profil: profil)
        case .mutfak, .bar, .komi: PersonelAnaEkran(profil: profil)
        }
    }
}

enum Baglantilar {
    /// Android `Gizlilik.POLITIKA_URL`.
    static let gizlilik = URL(string: "https://qrmenuofficial.com/gizlilik/personel-uygulamasi/")!
    static let gizlilikEtiketi = "Gizlilik politikası"
}
