import Foundation

/// Android `Roles.kt`: rol adı kurallarla (firestore.rules) TAM eşleşmeli; başka yazım geçersizdir.
enum Rol: String, CaseIterable {
    case admin, mudur, garson, mutfak, bar, komi

    var etiket: String {
        switch self {
        case .admin: return "Yönetici"
        case .mudur: return "Müdür"
        case .garson: return "Garson"
        case .mutfak: return "Mutfak"
        case .bar: return "Bar"
        case .komi: return "Komi"
        }
    }

    var hesapEtiketi: String { "\(etiket) Hesabı" }
}

struct Profil: Hashable {
    var uid: String
    var rol: Rol
    var subeId: String
    var ad: String
    var kullaniciAdi: String
}

extension Profil {
    /// Admin'in seçtiği şube adına çalışan profil: şubeye bağlı ekranlar ve yazmalar bununla açılır.
    func subesinde(_ id: String) -> Profil {
        var p = self
        p.subeId = id
        return p
    }
}
