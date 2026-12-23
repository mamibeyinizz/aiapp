#if DEBUG
import Foundation

/// Bellek içi sahte sunucu: arayüz testleri ve ekran görüntüleri için. Yayın derlemesine girmez, ağa çıkmaz.
/// Kullanıcı adı rolü seçer (garson, mudur, admin, mutfak, bar, komi; "garson.kapali" vardiyasız). Şifre: demo1234
@MainActor
final class DemoArkaUc: ArkaUc {
    static let sifre = "demo1234"
    private(set) var oturumUid: String?
    var cagrilar: [Cagri] { didSet { yayinla() } }
    var vardiya: Vardiya?
    /// Testte bir sonraki yazmayı düşürür.
    var yazmaHatasi: VeriHatasi?
    /// Testte profil okumasının sonucu (nil: kullanıcı adına göre).
    var kayitSonucu: Result<KullaniciKaydi, VeriHatasi>?
    private(set) var yazmaSayisi = 0
    private(set) var cikisSayisi = 0
    private var dinleyen: (@MainActor (Result<CagriAnlik, VeriHatasi>) -> Void)?
    private var dustu: (@MainActor () -> Void)?

    init(oturumUid: String? = nil, cagrilar: [Cagri]? = nil, simdi: Date = Date()) {
        self.oturumUid = oturumUid
        self.cagrilar = cagrilar ?? Self.ornekCagrilar(simdi)
        vardiya = Vardiya(id: "v1", baslangic: simdi.addingTimeInterval(-(3 * 3600 + 12 * 60)))
    }

    static func ornekCagrilar(_ t: Date) -> [Cagri] {
        func once(_ sn: Double) -> Date { t.addingTimeInterval(-sn) }
        return [
            Cagri(id: "c1", masaNo: "5", tip: "hesap", durum: "bekliyor", olusturma: once(250)),
            Cagri(id: "c2", masaNo: "12", tip: "siparis", durum: "bekliyor", olusturma: once(95), urunler: [
                .init(urunAdi: "Türk Kahvesi", adet: 2, notOrijinal: "no sugar please", notTr: "Şekersiz lütfen"),
                .init(urunAdi: "Çilekli Cheesecake", adet: 1),
            ]),
            Cagri(id: "c3", masaNo: "5", tip: "garson", durum: "bekliyor", olusturma: once(20)),
            Cagri(id: "c4", masaNo: "3", tip: "garson", durum: "bekliyor", olusturma: once(8)),
        ]
    }

    func girisYap(eposta: String, sifre: String) async throws -> String {
        try? await Task.sleep(nanoseconds: 150_000_000)
        let ad = eposta.components(separatedBy: "@")[0]
        guard sifre == Self.sifre, Rol(rawValue: ad.components(separatedBy: ".")[0]) != nil else { throw GirisHatasi.kimlik }
        if ad.hasSuffix(".kapali") { vardiya = nil }
        oturumUid = ad
        return ad
    }

    func cikisYap() {
        oturumUid = nil
        cikisSayisi += 1
    }

    func oturumDususunuDinle(_ dustu: @escaping @MainActor () -> Void) { self.dustu = dustu }

    func oturumuDusur() {
        oturumUid = nil
        dustu?()
    }

    func kullaniciKaydi(uid: String) async throws -> KullaniciKaydi {
        if let s = kayitSonucu { return try s.get() }
        guard let rol = Rol(rawValue: uid.components(separatedBy: ".")[0]) else { return .yok }
        return .gecerli(Profil(uid: uid, rol: rol, subeId: "demo-sube", ad: "Ayşe Yılmaz", kullaniciAdi: uid))
    }

    func cagrilariDinle(subeId: String, baslangic: Date, _ degisti: @escaping @MainActor (Result<CagriAnlik, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        dinleyen = degisti
        yayinla()
        return { [weak self] in self?.dinleyen = nil }
    }

    func dinleyiciyeYolla(_ s: Result<CagriAnlik, VeriHatasi>) { dinleyen?(s) }

    func acikVardiyayiDinle(uid: String, _ degisti: @escaping @MainActor (Result<Vardiya?, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        degisti(.success(vardiya))
        return {}
    }

    func konumKontrolunuDinle(subeId: String, _ degisti: @escaping @MainActor (Bool) -> Void) -> DinlemeyiBitir {
        degisti(true)
        return {}
    }

    func cagriyiOnayla(id: String, uid: String, ad: String) async throws {
        try await yaz(id) {
            $0.durum = CagriDurumu.onaylandi
            $0.onaylayanUid = uid
            $0.onaylayanAd = ad
            $0.onaylanma = Date()
        }
    }

    func siparisiIptalEt(id: String, neden: String, uid: String, ad: String) async throws {
        try await yaz(id) {
            $0.durum = CagriDurumu.iptal
            $0.iptalNedeni = neden
            $0.iptalEdenAd = ad
            $0.iptalZamani = Date()
        }
    }

    private func yaz(_ id: String, _ degistir: (inout Cagri) -> Void) async throws {
        yazmaSayisi += 1
        await Task.yield()
        if let h = yazmaHatasi { throw h }
        guard let i = cagrilar.firstIndex(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
        guard cagrilar[i].durum == CagriDurumu.bekliyor else { throw VeriHatasi.izin }
        degistir(&cagrilar[i])
    }

    private func yayinla() { dinleyen?(.success(CagriAnlik(cagrilar: cagrilar, onbellekten: false))) }
}
#endif
