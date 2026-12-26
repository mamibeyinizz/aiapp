import Foundation

/// Android `GirisPlani.kt`: kod varsa önce kodlu e-posta, yalnız kimlik hatasında bir kez eski biçim. En çok 2 Auth isteği.
enum GirisPlani {
    static let maxDeneme = 2
    static let genelHata = "Kullanıcı adı, işletme kodu veya şifre hatalı."
    static let bosHata = "Kullanıcı adı ve şifre boş olamaz."

    struct Plan: Equatable {
        var epostalar: [String]
        var kod: String?
    }

    struct PlanHatasi: Error, Equatable { var mesaj: String }

    static func olustur(kullaniciAdi girdi: String, kod kodGirdi: String = "") -> Result<Plan, PlanHatasi> {
        let a = IsletmeKodu.ayristir(girdi)
        if a.kullaniciAdi.isEmpty { return .failure(PlanHatasi(mesaj: bosHata)) }
        let alanKodu = String(IsletmeKodu.normalize(kodGirdi).filter { !$0.isWhitespace })
        guard let kod = a.kod ?? (alanKodu.isEmpty ? nil : alanKodu) else {
            return .success(Plan(epostalar: [IsletmeKodu.eskiEposta(a.kullaniciAdi)], kod: nil))
        }
        do {
            // Önce kod denetlenir (Android ile aynı mesaj sırası).
            if let hata = IsletmeKodu.dogrula(kod) { throw hata }
            let kodlu = try IsletmeKodu.eposta(kullaniciAdi: a.kullaniciAdi, kod: kod)
            return .success(Plan(epostalar: [kodlu, IsletmeKodu.eskiEposta(a.kullaniciAdi)], kod: kod))
        } catch {
            return .failure(PlanHatasi(mesaj: (error as? IsletmeKodu.Hata)?.mesaj ?? genelHata))
        }
    }

    /// Planı sırayla dener. İkinci deneme yalnız ilk hata kimlik hatasıysa yapılır.
    @MainActor
    static func yurut(_ plan: Plan, dene: (String) async throws -> String) async throws -> String {
        var son: Error = GirisHatasi.diger
        for (i, eposta) in plan.epostalar.prefix(maxDeneme).enumerated() {
            if i > 0 && (son as? GirisHatasi) != .kimlik { break }
            do { return try await dene(eposta) } catch { son = error }
        }
        throw son
    }

    /// Kodlu planda kimlik hatası tek genel mesajdır: hangi denemenin düştüğü sızmaz.
    static func hataMesaji(_ plan: Plan, _ hata: Error) -> String {
        let giris = hata as? GirisHatasi ?? .diger
        return plan.kod != nil && giris == .kimlik ? genelHata : giris.mesaj
    }
}

/// Auth hatasının uygulamadaki karşılığı; metinler Android `ErrorUtils.kt` ile aynı.
enum GirisHatasi: Error, Equatable {
    case kimlik, ag, cokDeneme, gecersizGirdi, devreDisi, diger
    /// Jeton eskimiş ya da iptal edilmiş: işlem için yeniden giriş gerekir.
    case oturumGecersiz
    /// Sahte (deneme) Firebase yapılandırmasıyla derlenmiş uygulama; canlı sisteme bağlanamaz.
    case yapilandirmaYok

    var mesaj: String {
        switch self {
        case .kimlik, .diger: return "Kullanıcı adı veya şifre hatalı"
        case .ag: return "Bağlantı hatası, tekrar deneyin"
        case .cokDeneme: return "Çok fazla deneme yapıldı, lütfen biraz bekleyin"
        case .gecersizGirdi: return "Giriş bilgileri geçersiz"
        case .devreDisi: return "Kullanıcı hesabı devre dışı bırakılmış"
        case .oturumGecersiz: return "Oturumunuzun süresi doldu. Yeniden giriş yapın."
        case .yapilandirmaYok: return "Bu deneme sürümü canlı sisteme bağlı değil (Firebase yapılandırması eklenmemiş)."
        }
    }

    /// FirebaseAuth `AuthErrorCode` ham değerleri. SDK'ya bağlı olmadığı için Linux'ta da test edilir.
    init(authKodu: Int) {
        switch authKodu {
        case 17004, 17009, 17011, 17024: self = .kimlik  // invalidCredential, wrongPassword, userNotFound, userMismatch
        case 17020: self = .ag
        case 17010: self = .cokDeneme
        case 17008: self = .gecersizGirdi
        case 17005: self = .devreDisi
        case 17014, 17017, 17021: self = .oturumGecersiz  // requiresRecentLogin, invalidUserToken, userTokenExpired
        default: self = .diger
        }
    }
}
