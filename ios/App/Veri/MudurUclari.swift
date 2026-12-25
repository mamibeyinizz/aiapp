import Foundation

/// Tek sayfa çağrı geçmişi. `devam` nil ise daha eski kayıt yok; içeriği yalnız veri kaynağı bilir.
struct GecmisSayfasi {
    static let boyut = 50
    var cagrilar: [Cagri]
    var devam: Any?
}

/// Müdür ekranlarının veri kaynağı. Tek seferlik okumalar sunucudan yapılır: çevrimdışıyken eksik önbellek yerine `.ag` hatası gelir.
@MainActor
protocol MudurUclari: AnyObject {
    /// Onaylanan ve iptal edilen çağrılar, en yeni üstte. [bas, son)
    func cagriGecmisi(subeId: String, bas: Date, son: Date?, devam: Any?) async throws -> GecmisSayfasi
}
