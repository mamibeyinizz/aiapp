import XCTest
@testable import QRServis

/// Android `ManagerFeaturesTest` ile aynı örnekler.
final class EkipTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)
    private let sa: TimeInterval = 3600

    private func uye(_ id: String, _ ad: String, kullanici: String = "") -> EkipUyesi { EkipUyesi(id: id, ad: ad, kullaniciAdi: kullanici) }
    private func acik(_ uid: String, bas: Date? = nil, mola: Date? = nil) -> Vardiya {
        Vardiya(id: "v-\(uid)", baslangic: bas ?? t0, molada: mola != nil, molaBaslangic: mola, garsonUid: uid)
    }

    func testSira() {
        let uyeler = [uye("u1", "Zeynep"), uye("u2", "ali"), uye("u3", "Çağrı"), uye("u4", "Ömer"), uye("u5", "Burak"), uye("u6", "", kullanici: "can")]
        let v = Ekip.acikVardiyalar([acik("u1"), acik("u4", mola: t0), acik("u5")])
        XCTAssertEqual(Ekip.sirala(uyeler, v).map(\.id), ["u5", "u1", "u4", "u2", "u6", "u3"])
        XCTAssertEqual(Ekip.sirala([uye("b", "aynı"), uye("a", "Aynı")], [:]).map(\.id), ["a", "b"])
        XCTAssertEqual(Ekip.acikVardiyalar([acik("u1", bas: t0), Vardiya(id: "yeni", baslangic: t0.addingTimeInterval(5), garsonUid: "u1")])["u1"]?.id, "yeni")
    }

    func testRozetVeErisimEtiketi() {
        let simdi = t0.addingTimeInterval(3 * sa + 12 * 60)
        XCTAssertEqual(Ekip.rozet(nil, simdi: simdi), "Vardiyada değil")
        XCTAssertEqual(Ekip.rozet(acik("u"), simdi: simdi), "Vardiyada · 3 sa 12 dk")
        XCTAssertEqual(Ekip.rozet(acik("u", mola: simdi.addingTimeInterval(-300)), simdi: simdi), "Molada · 5 dk")
        XCTAssertEqual(Ekip.rozet(acik("u"), simdi: t0.addingTimeInterval(31 * sa)), "Vardiyada", "30 saatten uzun süre yazılmaz")
        XCTAssertEqual(Ekip.rozet(acik("u"), simdi: t0.addingTimeInterval(-60)), "Vardiyada")
        XCTAssertEqual(Ekip.rozet(acik("u", mola: t0), simdi: t0.addingTimeInterval(25 * sa)), "Molada")
        var m = uye("u", "Mehmet")
        XCTAssertEqual(Ekip.erisimEtiketi(m, acik("u"), simdi: simdi), "Mehmet, Garson, vardiyada, 3 sa 12 dk")
        let onIki = t0.addingTimeInterval(12 * sa)
        XCTAssertEqual(Ekip.erisimEtiketi(m, acik("u"), simdi: onIki.addingTimeInterval(-60)), "Mehmet, Garson, vardiyada, 11 sa 59 dk")
        XCTAssertEqual(Ekip.erisimEtiketi(m, acik("u"), simdi: onIki), "Mehmet, Garson, vardiyada, 12 sa, vardiya 12 saati geçti")
        XCTAssertEqual(Ekip.erisimEtiketi(m, acik("u", mola: onIki.addingTimeInterval(-300)), simdi: onIki), "Mehmet, Garson, molada, 5 dk, vardiya 12 saati geçti")
        m.aktif = false
        XCTAssertEqual(Ekip.erisimEtiketi(m, nil, simdi: simdi), "Mehmet, Garson, vardiyada değil, hesap pasif")
        XCTAssertEqual(uye("u", "M", kullanici: "mehmet").hesapEtiketi, "@mehmet")
        XCTAssertEqual(EkipUyesi(id: "u", kullaniciAdi: "mehmet", isletmeKodu: "kafe-a").hesapEtiketi, "mehmet @kafe-a")
    }

    /// Etiket yalnız alan tam olarak false ise çıkar.
    func testKonumDogrulanmadiYalnizFalse() {
        func v(_ d: Any?) -> Vardiya {
            var veri: [String: Any] = ["durum": "acik", "baslangic": t0, "garsonUid": "u", "garsonAd": "Ali"]
            if let d { veri["konumDogrulandi"] = d }
            return Vardiya(id: "v", veri: veri)
        }
        XCTAssertTrue(v(false).konumDogrulanmadi)
        for d in [nil, true, NSNull(), "false", 0] as [Any?] { XCTAssertFalse(v(d).konumDogrulanmadi, "\(String(describing: d))") }

        let bir = t0.addingTimeInterval(sa)
        XCTAssertEqual(Ekip.erisimEtiketi(uye("u", "Ali"), v(false), simdi: bir), "Ali, Garson, vardiyada, 1 sa, konum doğrulanmadı")
        XCTAssertEqual(Ekip.erisimEtiketi(uye("u", "Ali"), v(nil), simdi: bir), "Ali, Garson, vardiyada, 1 sa")
        func raporda(_ d: [Any?]) -> Bool? {
            GunRaporu(cagrilar: [], vardiyalar: d.map { KisiKaydi(vardiya: v($0)) }, bas: t0, son: t0.addingTimeInterval(24 * sa), simdi: bir).personel.first?.konumDogrulanmadi
        }
        XCTAssertEqual(raporda([true, false]), true, "günün vardiyalarından biri yeter")
        XCTAssertEqual(raporda([true, nil]), false)
    }

    func testBelgedenUye() {
        XCTAssertNil(EkipUyesi(id: "m", veri: ["rol": "mudur"]))
        XCTAssertEqual(EkipUyesi(id: "k", veri: ["rol": "komi", "ad": "Ece", "aktif": false])?.aktif, false)
        XCTAssertEqual(EkipUyesi(id: "k", veri: ["rol": "bar"])?.aktif, true)
        let v = Vardiya(id: "v", veri: ["durum": "kapali", "bitis": t0, "garsonUid": "g", "garsonAd": "Ali", "duzeltildi": true])
        XCTAssertEqual(v, Vardiya(id: "v", bitis: t0, acik: false, garsonUid: "g", garsonAd: "Ali", duzeltildi: true))
    }

    func testUnutulmusVardiya() {
        typealias U = UnutulmusVardiya
        let v = acik("g")
        XCTAssertFalse(U.kapatilabilir(v, simdi: t0.addingTimeInterval(12 * sa - 1)))
        XCTAssertTrue(U.kapatilabilir(v, simdi: t0.addingTimeInterval(12 * sa)))
        XCTAssertFalse(U.kapatilabilir(nil, simdi: t0))
        var kapali = v
        kapali.bitis = t0.addingTimeInterval(1)
        XCTAssertFalse(U.kapatilabilir(kapali, simdi: t0.addingTimeInterval(20 * sa)))

        let simdi = t0.addingTimeInterval(20 * sa)
        XCTAssertEqual(U.onerilenBitis(v, simdi: simdi), t0.addingTimeInterval(8 * sa))
        XCTAssertEqual(U.onerilenBitis(v, simdi: t0.addingTimeInterval(5 * sa)), t0.addingTimeInterval(5 * sa))
        let gecMola = acik("g", mola: t0.addingTimeInterval(9 * sa)), erkenMola = acik("g", mola: t0.addingTimeInterval(4 * sa))
        XCTAssertEqual(U.onerilenBitis(gecMola, simdi: simdi), t0.addingTimeInterval(9 * sa), "molanın başlangıcından önce önerilmez")
        XCTAssertEqual(U.onerilenBitis(erkenMola, simdi: simdi), t0.addingTimeInterval(8 * sa))

        XCTAssertNil(U.hata(v, bitis: t0.addingTimeInterval(1), simdi: simdi))
        XCTAssertNil(U.hata(v, bitis: simdi, simdi: simdi))
        XCTAssertEqual(U.hata(v, bitis: t0, simdi: simdi), "Bitiş, başlangıçtan sonra olmalı.")
        XCTAssertEqual(U.hata(v, bitis: simdi.addingTimeInterval(1), simdi: simdi), "Bitiş şimdiden sonra olamaz.")
        XCTAssertEqual(U.hata(erkenMola, bitis: t0.addingTimeInterval(4 * sa - 1), simdi: simdi), "Bitiş, açık molanın başlangıcından önce olamaz.")
        XCTAssertNil(U.hata(erkenMola, bitis: t0.addingTimeInterval(4 * sa), simdi: simdi))

        XCTAssertTrue(U.sunucuSaati(simdi, simdi: simdi))
        XCTAssertTrue(U.sunucuSaati(simdi.addingTimeInterval(-119.999), simdi: simdi))
        XCTAssertFalse(U.sunucuSaati(simdi.addingTimeInterval(-120), simdi: simdi))
    }

    private func kayit(_ id: String, _ dk: Double?, acik: Bool = false, molalar: [(Double, Double?)] = []) -> KisiKaydi {
        KisiKaydi(vardiya: Vardiya(id: id, baslangic: t0, bitis: dk.map { t0.addingTimeInterval($0 * 60) }, acik: acik),
                  molalar: molalar.enumerated().map { Mola(id: "\(id)-\($0.offset)", baslangic: t0.addingTimeInterval($0.element.0 * 60),
                                                         bitis: $0.element.1.map { t0.addingTimeInterval($0 * 60) }) })
    }

    func testBrutMolaNet() {
        let o = KisiOzeti([
            kayit("a", 480, molalar: [(60, 90), (200, nil)]),  // açık kalmış mola düşülmez
            kayit("b", 60),
            kayit("suren", nil, acik: true, molalar: [(10, 40)]),  // Android bu 30 dakikayı da düşüyordu
            kayit("uzun", 31 * 60),
            kayit("ters", -5),
        ])
        XCTAssertEqual([o.brut, o.mola, o.net].map(KisiOzeti.toplam), ["9 sa", "30 dk", "8 sa 30 dk"])
        XCTAssertEqual(o.haric, 3)
        XCTAssertEqual([0, 59, 60].map(KisiOzeti.toplam), ["0 dk", "1 dk'dan kısa", "1 dk"])
    }

    func testKayitMetinleri() {
        XCTAssertEqual(kayit("a", 72).toplamMetni, "1 saat 12 dakika")
        XCTAssertEqual(kayit("a", nil, acik: true).toplamMetni, "Devam ediyor")
        XCTAssertEqual(kayit("a", nil).toplamMetni, "Çıkış kaydı yok")
        XCTAssertEqual(kayit("a", -1).toplamMetni, "Hatalı kayıt: zaman sırası bozuk")
        XCTAssertEqual(kayit("a", 31 * 60).toplamMetni, "Hatalı kayıt: 30 saatten uzun")
        XCTAssertEqual(KisiKaydi(vardiya: Vardiya(id: "a", bitis: t0, acik: false)).toplamMetni, "Giriş kaydı yok")
        XCTAssertTrue(KisiKaydi.molaMetni(Mola(id: "m", baslangic: t0)).hasSuffix("→ Devam ediyor"))
        XCTAssertTrue(KisiKaydi.molaMetni(Mola(id: "m", baslangic: t0, bitis: t0.addingTimeInterval(25 * sa))).hasSuffix("(Hatalı kayıt: 24 saatten uzun)"))
    }
}

/// Android `AdminSiteTest`, `AdminSiteRetryTest`, `WpKullaniciSozlesmesiTest` ile aynı örnekler. Hiçbir test ağa çıkmaz.
final class PersonelEklemeTests: XCTestCase {
    private typealias P = PersonelEkleme

    func testAdresYalnizKendiAlanimiz() {
        for (ham, beklenen) in [
            (" https://yonetim.qrmenuofficial.com/ ", "https://yonetim.qrmenuofficial.com"), ("https://qrmenuofficial.com", "https://qrmenuofficial.com"),
            ("https://a.b.qrmenuofficial.com/", "https://a.b.qrmenuofficial.com"), ("http://yonetim.qrmenuofficial.com", nil), ("", nil), (nil, nil), ("https://", nil),
            ("https://evilqrmenuofficial.com", nil), ("https://qrmenuofficial.com.evil.com", nil), ("https://yonetim.qrmenuofficial.com@evil.com", nil),
            ("https://.qrmenuofficial.com", nil), ("https://yonetim.qrmenuofficial.com:8443", nil), ("   ", nil), ("https://qrmenuofficial.com?x=1", nil),
        ] as [(String?, String?)] {
            XCTAssertEqual(YonetimSitesi.temizle(ham), beklenen, ham ?? "nil")
        }
        XCTAssertEqual(YonetimSitesi.uc("http://x", "create-user").absoluteString, "https://yonetim.qrmenuofficial.com/wp-json/qrservis/v1/create-user")
        XCTAssertEqual(YonetimSitesi.uc("https://x.qrmenuofficial.com/", "create-user").absoluteString, "https://x.qrmenuofficial.com/wp-json/qrservis/v1/create-user")
    }

    private func sonuc(_ istek: [String: String], _ kod: Int, _ govde: String) -> String? {
        do { try P.degerlendir(istek: istek, .init(kod: kod, govde: Data(govde.utf8))); return nil } catch { return (error as? P.Hata)?.mesaj }
    }

    func testKodsuzSube() throws {
        let i = try P.istek(ad: " Ali V ", kullaniciAdi: " Ali ", sifre: "sifre1", subeId: "b1", isletmeKodu: nil)
        XCTAssertEqual(i, ["kullaniciAdi": "ali", "sifre": "sifre1", "rol": "garson", "ad": "Ali V", "branchId": "b1"])
        XCTAssertNil(sonuc(i, 200, #"{"success":true}"#))
        XCTAssertEqual(sonuc(i, 409, #"{"success":false,"msg":"Bu kullanıcı adı zaten kullanılıyor"}"#), "Bu kullanıcı adı zaten kullanılıyor")
        XCTAssertEqual(sonuc(i, 500, #"{"success":false,"message":"Fatal error in wp-content"}"#), P.genel, "teknik metin gösterilmez")
        XCTAssertEqual(sonuc(i, 404, #"{"code":"rest_no_route","message":"x"}"#), P.ulasilamiyor)
        XCTAssertEqual(sonuc(i, 404, "<html>Not Found</html>"), P.ulasilamiyor)
        XCTAssertEqual(sonuc(i, 404, #"{"code":"user_not_found"}"#), P.genel)
        XCTAssertEqual(sonuc(i, 302, ""), P.ulasilamiyor)
        XCTAssertEqual(sonuc(i, 200, "<html>"), P.genel)
    }

    func testKodluSube() throws {
        let i = try P.istek(ad: "M", kullaniciAdi: "Mehmet", sifre: "sifre1", subeId: "b1", isletmeKodu: "kafe-a")
        XCTAssertEqual(i, ["kodluKullaniciAdi": "mehmet", "isletmeKodu": "kafe-a", "eposta": "mehmet+kafe-a@qrservis.local",
                           "sifre": "sifre1", "rol": "garson", "ad": "M", "branchId": "b1"])
        XCTAssertNil(sonuc(i, 200, #"{"success":true,"isletmeKodu":"kafe-a","email":"mehmet+kafe-a@qrservis.local"}"#))
        for g in [#"{"success":true}"#, #"{"success":true,"isletmeKodu":"kafe-a","email":"mehmet@qrservis.local"}"#,
                  #"{"success":true,"isletmeKodu":"kafe-b","email":"mehmet+kafe-a@qrservis.local"}"#] {
            XCTAssertEqual(sonuc(i, 200, g), P.onaysiz, g)
        }
        XCTAssertEqual(sonuc(i, 400, #"{"success":false,"msg":"Kullanıcı adı gerekli"}"#), P.guncelle)
        XCTAssertEqual(sonuc(i, 409, #"{"success":false,"isletmeKodu":"kafe-a","msg":"Bu kullanıcı adı zaten kullanılıyor"}"#), "Bu kullanıcı adı zaten kullanılıyor")
        XCTAssertThrowsError(try P.istek(ad: "M", kullaniciAdi: "a b", sifre: "sifre1", subeId: "b1", isletmeKodu: nil))
    }

    func testYenidenDeneme() async {
        func calistir(_ y: [Result<(Int, String), P.GonderimHatasi>]) async -> (sonuc: String, istek: Int, bekleme: [Double]) {
            var n = 0, bekleme: [Double] = []
            do {
                let r = try await P.gonder({
                    n += 1
                    let (kod, govde) = try y[min(n, y.count) - 1].get()
                    return .init(kod: kod, govde: Data(govde.utf8))
                }, bekle: { bekleme.append($0) })
                return ("\(r.kod)", n, bekleme)
            } catch { return ((error as? P.Hata)?.mesaj ?? "?", n, bekleme) }
        }
        func bekle(_ y: [Result<(Int, String), P.GonderimHatasi>], _ s: String, _ n: Int, _ b: [Double]) async {
            let r = await calistir(y)
            XCTAssertEqual(r.sonuc, s); XCTAssertEqual(r.istek, n, s); XCTAssertEqual(r.bekleme, b, s)
        }
        await bekle([.success((503, "<html>")), .success((502, "")), .success((200, "{}"))], "200", 3, [1, 2])
        await bekle([.success((503, "Bad Gateway"))], P.mesgul, 3, [1, 2])
        await bekle([.success((503, #" {"success":false}"#))], "503", 1, [])
        await bekle([.success((504, "<html>"))], "504", 1, [])
        await bekle([.failure(.baglanamadi), .success((200, "{}"))], "200", 2, [1])
        await bekle([.failure(.yanitsiz)], P.yanitsiz, 1, [])
        await bekle([.failure(.internetYok)], P.baglantiYok, 1, [])
    }
}

/// Android `ManagerFeaturesTest` duyuru okunma örnekleri ve gönderilen belgenin alanları.
final class MudurDuyuruTests: XCTestCase {
    private let gonderim = Date(timeIntervalSince1970: 3_600_000)

    private func uye(_ id: String, _ ad: String, aktif: Bool = true, once: Double? = 1) -> EkipUyesi {
        EkipUyesi(id: id, ad: ad, aktif: aktif, olusturma: once.map { gonderim.addingTimeInterval(-$0 * 3600) })
    }

    func testOkunmaOraniVeListeler() {
        let ekip = [uye("g1", "Ali"), uye("g2", "Can"), uye("g3", "Ece", aktif: false), uye("g4", "Ufuk", once: -1), uye("g5", "Deniz", once: -1), uye("g6", "Banu", aktif: false, once: nil)]
        let o = DuyuruOkunma(Duyuru(id: "a", gonderenUid: "m1", hedefTipi: "branch", olusturma: gonderim, okuyanlar: ["g1", "g5", "g6"]), ekip: ekip)
        XCTAssertEqual(o.etiket, "3/4 okudu")
        XCTAssertEqual(o.okudu.map(\.ad), ["Ali", "Banu", "Deniz"])
        XCTAssertEqual(o.okumadi.map(\.ad), ["Can"])
    }

    func testKisiyeOzelOkunma() {
        var d = Duyuru(id: "a", gonderenUid: "m1", hedefTipi: "user", hedefUid: "g2", hedefAd: "Can")
        XCTAssertEqual(DuyuruOkunma(d, ekip: [uye("g1", "Ali"), uye("g2", "Can")]).etiket, "0/1 okudu")
        d.okuyanlar = ["g2"]
        XCTAssertEqual(DuyuruOkunma(d, ekip: []), DuyuruOkunma(d, ekip: [uye("g2", "Can")]), "silinen kişinin adı duyurudan gelir")
        XCTAssertEqual(DuyuruOkunma(d, ekip: []).etiket, "1/1 okudu")
    }

    func testBelgeAlanlariVeSinirlar() {
        let mudur = Profil(uid: "m1", rol: .mudur, subeId: "s1", ad: "", kullaniciAdi: "selin")
        let d = YeniDuyuru(gonderen: mudur, subeAd: "Merkez", hedef: nil, baslik: " Başlık ", metin: " Mesaj\n")
        XCTAssertEqual(d.alanlar as NSDictionary, [
            "branchId": "s1", "branchName": "Merkez", "senderUid": "m1", "senderName": "Şube Müdürü", "senderRole": "mudur", "targetType": "branch",
            "targetBranchId": "s1", "targetBranchName": "Merkez", "targetUserUid": "", "targetUserId": "", "targetUserName": "",
            "title": "Başlık", "message": "Mesaj", "active": true, "readUids": [String](),
        ] as NSDictionary)
        XCTAssertEqual(d.denetimMetni, "Başlık: Başlık | Hedef: branch (Merkez)")
        let k = YeniDuyuru(gonderen: mudur, subeAd: "Merkez", hedef: uye("g1", "Ali"), baslik: "B", metin: "M")
        XCTAssertEqual([k.alanlar["targetType"], k.alanlar["targetUserUid"], k.alanlar["targetUserId"], k.alanlar["targetUserName"]] as? [String], ["user", "g1", "g1", "Ali"])
        XCTAssertEqual(k.denetimMetni, "Başlık: B | Hedef: user (Ali)")
        XCTAssertNil(YeniDuyuru.hata(baslik: String(repeating: "a", count: 80), metin: String(repeating: "a", count: 1000)))
        XCTAssertNotNil(YeniDuyuru.hata(baslik: String(repeating: "a", count: 81), metin: "m"))
        XCTAssertNotNil(YeniDuyuru.hata(baslik: "b", metin: String(repeating: "a", count: 1001)))
        XCTAssertEqual(YeniDuyuru.hata(baslik: " ", metin: "m"), "Duyuru başlığı ve mesajı boş bırakılamaz.")
    }
}

final class KonumGirisiTests: XCTestCase {
    func testKoordinat() {
        XCTAssertEqual(try? KonumGirisi.koordinat(enlem: " 41,0082 ", boylam: "28.9784").get(), Koordinat(enlem: 41.0082, boylam: 28.9784))
        XCTAssertEqual(KonumGirisi.enlem("-90"), -90)
        XCTAssertEqual(KonumGirisi.boylam("180"), 180)
        for kotu in ["", "90.1", "abc", "nan", "inf", "1e1", "0x10", "41.0.1"] { XCTAssertNil(KonumGirisi.enlem(kotu), kotu) }
        XCTAssertEqual(KonumGirisi.koordinat(enlem: "91", boylam: "0"), .failure(.init(mesaj: "Geçerli bir enlem değeri girin (-90 ile +90 arası)")))
        XCTAssertEqual(KonumGirisi.koordinat(enlem: "41", boylam: "181"), .failure(.init(mesaj: "Geçerli bir boylam değeri girin (-180 ile +180 arası)")))
        XCTAssertEqual(KonumGirisi.metin(Koordinat(enlem: 41.0082, boylam: -28.9784)), "41.00820, -28.97840")
    }

    func testYaricap() {
        XCTAssertNil(KonumGirisi.yaricapHatasi("20"))
        XCTAssertNil(KonumGirisi.yaricapHatasi("5000"))
        XCTAssertEqual(["", "1,5", "19", "5001"].map(KonumGirisi.yaricapHatasi),
                       ["Yarıçap girin (metre).", "Yarıçap girin (metre).", "En az 20 m olmalı.", "En fazla 5000 m olabilir."])
    }
}
