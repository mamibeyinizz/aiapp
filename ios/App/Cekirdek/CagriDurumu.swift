import Foundation

/// Android `CallStatus.kt`. iOS yalnız bekliyor → onaylandi / iptal yazar; ara durumları WordPress paneli yazar.
enum CagriDurumu {
    static let bekliyor = "bekliyor"
    static let onaylandi = "onaylandi"
    static let hazirlaniyor = "hazirlaniyor"
    static let serviste = "serviste"
    static let tamamlandi = "tamamlandi"
    static let iptal = "iptal"

    /// İşlenmiş/iptal çağrının canlı listede kalma süresi.
    static let islenenGorunmeSuresi = 20

    /// Çağrı Geçmişi sorgusundaki durumlar.
    static let kapananlar = [onaylandi, hazirlaniyor, serviste, tamamlandi, iptal]

    static func islendi(_ d: String) -> Bool { [onaylandi, hazirlaniyor, serviste, tamamlandi].contains(d) }
    static func iptalMi(_ d: String) -> Bool { d == iptal }
    /// Garsonun önünden kalkmış (işleme alınmış veya iptal).
    static func kapandi(_ d: String) -> Bool { islendi(d) || iptalMi(d) }

    static func etiket(_ d: String) -> String {
        switch d {
        case bekliyor: return "Bekliyor"
        case onaylandi: return "Onaylandı"
        case hazirlaniyor: return "Hazırlanıyor"
        case serviste: return "Serviste"
        case tamamlandi: return "Tamamlandı"
        case iptal: return "İptal"
        case "": return "Bilinmiyor"
        default: return d
        }
    }

    /// Canlı pencere: şimdi − 24 saat, saat başına yuvarlanmış (Android ile aynı sorgu).
    static func canliPencereBaslangici(_ simdi: Date) -> Date {
        let saat = 3600.0
        return Date(timeIntervalSince1970: ((simdi.timeIntervalSince1970 - 24 * saat) / saat).rounded(.down) * saat)
    }

    /// onaylandiAt/iptalAt → bu cihazda geçişin görüldüğü an → createdAt.
    static func kapanmaAni(_ c: Cagri, gorulme: Date?) -> Date {
        (iptalMi(c.durum) ? c.iptalZamani : c.onaylanma) ?? gorulme ?? c.olusturma ?? .distantPast
    }

    static func halaGorunur(_ kapanma: Date, _ simdi: Date) -> Bool {
        Int(simdi.timeIntervalSince(kapanma)) <= islenenGorunmeSuresi
    }
}
