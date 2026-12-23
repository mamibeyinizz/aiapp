import Foundation

/// Dinleyiciyi kapatır.
typealias DinlemeyiBitir = @MainActor () -> Void

struct CagriAnlik: Equatable {
    var cagrilar: [Cagri]
    /// Sunucuyla eşitlenmemiş (yalnız cihaz önbelleği): bağlantı yok ya da henüz kurulmadı.
    var onbellekten: Bool
}

enum KullaniciKaydi: Equatable {
    case yok
    case gecersizRol
    case gecerli(Profil)

    init(uid: String, veri: [String: Any]?) {
        guard let veri else { self = .yok; return }
        guard let rol = (veri["rol"] as? String).flatMap(Rol.init(rawValue:)) else { self = .gecersizRol; return }
        self = .gecerli(Profil(
            uid: uid, rol: rol, subeId: BelgeOku.metin(veri["branchId"]),
            ad: BelgeOku.metin(veri["ad"]), kullaniciAdi: BelgeOku.metin(veri["kullaniciAdi"])
        ))
    }
}

/// Ekranların veri kaynağı: canlıda Firebase, testte bellek içi demo.
/// Hatalar `GirisHatasi` (giriş) ya da `VeriHatasi` (Firestore) olarak gelir.
@MainActor
protocol ArkaUc: AnyObject {
    var oturumUid: String? { get }
    func girisYap(eposta: String, sifre: String) async throws -> String
    func cikisYap()
    /// SDK oturumu düşürürse (hesap silindi / devre dışı) çağrılır.
    func oturumDususunuDinle(_ dustu: @escaping @MainActor () -> Void)
    func kullaniciKaydi(uid: String) async throws -> KullaniciKaydi

    func cagrilariDinle(subeId: String, baslangic: Date, _ degisti: @escaping @MainActor (Result<CagriAnlik, VeriHatasi>) -> Void) -> DinlemeyiBitir
    /// `.success(nil)`: açık vardiya yok (sunucudan doğrulanmış).
    func acikVardiyayiDinle(uid: String, _ degisti: @escaping @MainActor (Result<Vardiya?, VeriHatasi>) -> Void) -> DinlemeyiBitir
    func konumKontrolunuDinle(subeId: String, _ degisti: @escaping @MainActor (Bool) -> Void) -> DinlemeyiBitir

    func cagriyiOnayla(id: String, uid: String, ad: String) async throws
    func siparisiIptalEt(id: String, neden: String, uid: String, ad: String) async throws
}
