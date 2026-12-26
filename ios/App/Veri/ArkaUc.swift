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
protocol ArkaUc: MudurUclari, AdminUclari {
    var oturumUid: String? { get }
    func girisYap(eposta: String, sifre: String) async throws -> String
    func cikisYap()
    /// SDK oturumu düşürürse (hesap silindi / devre dışı) çağrılır.
    func oturumDususunuDinle(_ dustu: @escaping @MainActor () -> Void)
    func kullaniciKaydi(uid: String) async throws -> KullaniciKaydi

    // Hesabımı Sil: adımlar bu sırayla çağrılır (OturumModel.hesabiSil). Hiçbiri çevrimdışı kuyruğa girmez.
    /// Yanıt sunucudan gelir; çevrimdışıyken `.ag`, hesap pasifse (vardiya okuyamaz) `.izin`.
    func acikVardiyaVar(uid: String) async throws -> Bool
    /// Oturumdaki hesabın şifresini Firebase'e yeniden doğrulatır.
    func sifreyiDogrula(_ sifre: String) async throws
    /// `users/{uid}`; belge zaten yoksa da başarılıdır.
    func kullaniciBelgesiniSil(uid: String) async throws
    /// Giriş hesabı; zaten silinmişse de başarılıdır. Oturum kapanmışsa ya da eskimişse `.oturumGecersiz`.
    func girisHesabiniSil(uid: String) async throws
    /// Cihazdaki veri önbelleği.
    func yerelVeriyiSil()

    func cagrilariDinle(subeId: String, baslangic: Date, _ degisti: @escaping @MainActor (Result<CagriAnlik, VeriHatasi>) -> Void) -> DinlemeyiBitir
    /// `.success(nil)`: açık vardiya yok (sunucudan doğrulanmış).
    func acikVardiyayiDinle(uid: String, _ degisti: @escaping @MainActor (Result<Vardiya?, VeriHatasi>) -> Void) -> DinlemeyiBitir
    func molalariDinle(vardiyaId: String, _ degisti: @escaping @MainActor (Result<[Mola], VeriHatasi>) -> Void) -> DinlemeyiBitir
    func subeyiDinle(subeId: String, _ degisti: @escaping @MainActor (Sube) -> Void) -> DinlemeyiBitir
    /// Kişiye, şubeye ve herkese gönderilen etkin duyurular (en yeni üstte).
    func duyurulariDinle(uid: String, subeId: String, _ degisti: @escaping @MainActor (Result<[Duyuru], VeriHatasi>) -> Void) -> DinlemeyiBitir

    func cagriyiOnayla(id: String, uid: String, ad: String) async throws
    func siparisiIptalEt(id: String, neden: String, uid: String, ad: String) async throws

    /// Vardiya başlatmadan önce şubenin güncel kaydı; nil: şube yok.
    func subeyiOku(subeId: String) async throws -> Sube?
    /// `konumDogrulandi` nil ise alan yazılmaz (şube konum kontrolü istemiyor).
    func vardiyaBaslat(uid: String, ad: String, subeId: String, konumDogrulandi: Bool?) async throws
    func molayaCik(vardiyaId: String) async throws
    func moladanDon(vardiyaId: String) async throws
    /// Kişinin açık vardiyasını, sürüyorsa molasıyla birlikte kapatır.
    func vardiyayiBitir(uid: String) async throws
    func duyuruyuOkunduYap(id: String, uid: String) async throws
}
