import Foundation

/// Tek sayfa çağrı geçmişi. `devam` nil ise daha eski kayıt yok; içeriği yalnız veri kaynağı bilir.
struct GecmisSayfasi {
    static let boyut = 50
    var cagrilar: [Cagri]
    var devam: Any?
}

/// Dinleyici sonucu. `onbellekten`: sunucuyla henüz eşitlenmedi.
struct Anlik<T> {
    var deger: T
    var onbellekten = false
    /// Kendi yazmamız sunucudan henüz dönmedi: değer reddedilip geri alınabilir.
    var yazmaBekliyor = false
}

/// Müdür ekranlarının veri kaynağı. Tek seferlik okumalar sunucudan yapılır: çevrimdışıyken eksik önbellek yerine `.ag` hatası gelir.
@MainActor
protocol MudurUclari: AnyObject {
    /// Onaylanan ve iptal edilen çağrılar, en yeni üstte. [bas, son)
    func cagriGecmisi(subeId: String, bas: Date, son: Date?, devam: Any?) async throws -> GecmisSayfasi

    // Ekip
    func ekibiDinle(subeId: String, _ degisti: @escaping @MainActor (Result<Anlik<[EkipUyesi]>, VeriHatasi>) -> Void) -> DinlemeyiBitir
    func acikVardiyalariDinle(subeId: String, _ degisti: @escaping @MainActor (Result<Anlik<[Vardiya]>, VeriHatasi>) -> Void) -> DinlemeyiBitir
    func kisininVardiyalari(uid: String, subeId: String) async throws -> [Vardiya]
    /// Vardiya kimliği → molaları (başlangıç sırasıyla).
    func molalariOku(_ vardiyaIdleri: [String]) async throws -> [String: [Mola]]
    // Gün Sonu Raporu; ikisi de [bas, son)
    /// En çok `GunRaporu.cagriSiniri` çağrı.
    func gununCagrilari(subeId: String, bas: Date, son: Date) async throws -> [Cagri]
    /// Başlangıcı aralıkta olan vardiyalar, eskiden yeniye.
    func vardiyalariOku(subeId: String, bas: Date, son: Date) async throws -> [Vardiya]

    /// Unutulan vardiyayı ve açık molalarını tek toplu yazmada kapatır. `bitis` nil: sunucu saati.
    func vardiyayiKapat(_ v: Vardiya, bitis: Date?, uid: String, ad: String) async throws
    /// Yalnız `users` belgesini siler; giriş hesabı (Auth) kalır, uygulama belgesiz hesabı içeri almaz.
    func personeliSil(uid: String) async throws

    // Duyurular
    /// Kişinin gönderdiği etkin duyurular, en yeni üstte.
    func gonderilenleriDinle(uid: String, _ degisti: @escaping @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void) -> DinlemeyiBitir
    func duyuruGonder(_ d: YeniDuyuru) async throws
    /// Yalnız başlık ve metin değişir; okuyanlar kalır.
    func duyuruyuDuzenle(id: String, baslik: String, metin: String) async throws
    /// Kimseye görünmez; kayıt silinmez.
    func duyuruyuPasiflestir(id: String) async throws

    // Şube Konumu
    /// Konum kontrolünü de açar. `adresiSil`: nokta değişti, kayıtlı adres artık yanlış.
    func subeKonumunuKaydet(_ k: Koordinat, yaricap: Int, adresiSil: Bool, kaydeden: Profil) async throws

    // Garson ekleme (WordPress)
    func oturumAnahtari() async -> String?
    /// Şubenin güncel kaydı (sunucudan); şube yoksa `.bulunamadi`.
    func subeKaydi(subeId: String) async throws -> Sube
    /// `config/app.adminSiteUrl`; okunamazsa nil (varsayılan adres kullanılır).
    func yonetimSitesi() async -> String?
    /// Hatalar `PersonelEkleme.GonderimHatasi`.
    func wpGonder(_ adres: URL, _ govde: Data) async throws -> PersonelEkleme.Yanit
}
