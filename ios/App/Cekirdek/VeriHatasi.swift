import Foundation

/// Firestore hatasının kullanıcıya gösterilen modeli (Android `UiError`). Öncelik: izin > diğer > ağ.
enum VeriHatasi: Error, Equatable {
    case izin, ag, bulunamadi, diger

    /// Firestore gRPC hata kodu.
    init(firestoreKodu: Int) {
        switch firestoreKodu {
        case 7, 16: self = .izin       // permissionDenied, unauthenticated
        case 4, 14: self = .ag         // deadlineExceeded, unavailable
        case 5: self = .bulunamadi     // notFound
        default: self = .diger
        }
    }

    static func donustur(_ hata: Error) -> VeriHatasi { hata as? VeriHatasi ?? .diger }

    /// Dinleyici şeridindeki metin.
    var seritMesaji: String {
        switch self {
        case .izin: return "Bu veriyi görme yetkiniz yok. Yöneticinize başvurun."
        case .ag: return "Bağlantı yok. Bağlantı gelince veriler otomatik yenilenecek."
        case .bulunamadi, .diger: return "Veriler yüklenemedi. Tekrar deneyin."
        }
    }

    /// Canlı dinlenmeyen (elle yenilenen) ekranın metni.
    func yuklemeMesaji(_ varsayilan: String) -> String {
        switch self {
        case .izin: return seritMesaji
        case .ag: return "Bağlantı yok. İnternet gelince tekrar deneyin."
        case .bulunamadi, .diger: return varsayilan
        }
    }

    var tekrarDenenebilir: Bool { self == .diger || self == .bulunamadi }

    /// Tek seferlik işlem (onay, iptal, profil okuma) hatasının metni.
    func islemMesaji(_ varsayilan: String) -> String {
        switch self {
        case .izin: return "Erişim izniniz yok"
        case .ag: return "Bağlantı hatası, tekrar deneyin"
        case .bulunamadi: return "Kayıt bulunamadı"
        case .diger: return varsayilan
        }
    }

    private var oncelik: Int {
        switch self {
        case .izin: return 0
        case .bulunamadi, .diger: return 1
        case .ag: return 2
        }
    }

    static func enOnemli(_ hatalar: some Sequence<VeriHatasi>) -> VeriHatasi? { hatalar.min { $0.oncelik < $1.oncelik } }
}
