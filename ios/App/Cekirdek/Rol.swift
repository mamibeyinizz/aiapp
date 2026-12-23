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

struct Profil: Equatable {
    var uid: String
    var rol: Rol
    var subeId: String
    var ad: String
    var kullaniciAdi: String
}
