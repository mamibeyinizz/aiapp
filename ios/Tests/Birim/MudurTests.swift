import XCTest
@testable import QRServis

/// Müdür ekranlarının modelleri; bellek içi demo veriyle.
@MainActor
final class MudurModelTests: XCTestCase {
    private let mudur = Profil(uid: "mudur", rol: .mudur, subeId: "demo-sube", ad: "Selin Demir", kullaniciAdi: "mudur")
    private let depo = UserDefaults(suiteName: "MudurTests-\(UUID().uuidString)")!

    // MARK: Çağrılar

    func testOnaylananlariGizleYalnizMudurdeVeKalici() async {
        let t = Date()
        var onayli = Cagri(id: "o", masaNo: "1", tip: "garson", durum: "onaylandi", olusturma: t.addingTimeInterval(-60))
        onayli.onaylanma = t.addingTimeInterval(-2)
        let bekleyen = Cagri(id: "b", masaNo: "2", tip: "hesap", durum: "bekliyor", olusturma: t.addingTimeInterval(-50))
        let arka = DemoArkaUc(oturumUid: "mudur", cagrilar: [onayli, bekleyen])
        func model(_ p: Profil) -> CagrilarModel {
            let m = CagrilarModel(arkaUc: arka, profil: p, depo: depo, saat: { t })
            m.baslat()
            return m
        }
        let m = model(mudur)
        XCTAssertEqual(m.satirlar.map(\.id), ["b", "o"], "vardiya olmadan liste dolu")
        m.onaylananlariGizle()
        XCTAssertEqual(m.satirlar.map(\.id), ["b"])
        XCTAssertEqual(m.bildirim, "Onaylanan çağrılar gizlendi.")
        XCTAssertEqual(arka.yazmaSayisi, 0, "sunucuya yazılmaz")
        m.durdur()
        XCTAssertEqual(model(mudur).satirlar.map(\.id), ["b"], "yeniden açılışta gizli kalır")
        var garson = mudur
        garson.rol = .garson
        XCTAssertEqual(model(garson).satirlar.map(\.id), ["b", "o"], "aynı telefondaki garsonu etkilemez")
    }

    func testYonetimSeridiYalnizOkunmamisYonetimDuyurusunuSayar() async throws {
        let arka = DemoArkaUc(oturumUid: "mudur")
        let m = DuyurularModel(arkaUc: arka, profil: mudur)
        m.baslat()
        XCTAssertEqual(m.yonetimden.map(\.id), ["d3"], "müdürlerin duyurusu yönetimden sayılmaz")
        XCTAssertEqual(m.okunmamisYonetim, 1)
        await m.okunduYap(try XCTUnwrap(m.yonetimden.first))
        XCTAssertEqual(m.okunmamisYonetim, 0)
    }

    // MARK: Çağrı Geçmişi

    private func gecmisCagrilari(_ n: Int, _ t: Date) -> [Cagri] {
        (0..<n).map { i in
            var c = Cagri(id: "h\(i)", masaNo: "\(i)", tip: "garson", durum: "onaylandi", olusturma: t.addingTimeInterval(Double(-i)))
            c.onaylayanAd = "Ayşe"
            return c
        }
    }

    func testGecmisSayfaSayfaYuklenir() async {
        let t = Calendar.current.startOfDay(for: Date()).addingTimeInterval(43_200)
        let arka = DemoArkaUc(cagrilar: gecmisCagrilari(120, t) + [Cagri(id: "b", masaNo: "1", tip: "garson", durum: "bekliyor", olusturma: t)])
        let m = CagriGecmisiModel(arkaUc: arka, profil: mudur, saat: { t })
        await m.gorundu()
        XCTAssertEqual(m.cagrilar.count, 50)
        await m.satirGorundu(m.cagrilar[10])
        XCTAssertEqual(arka.gecmisIstekleri, 1, "listenin ortasında sayfa istenmez")
        await m.satirGorundu(m.cagrilar[46])
        XCTAssertEqual(m.cagrilar.count, 100)
        await m.satirGorundu(m.cagrilar[99])
        XCTAssertEqual(m.cagrilar.map(\.id), (0..<120).map { "h\($0)" }, "bekleyen çağrı yok, sıra yeniden eskiye")
        await m.satirGorundu(m.cagrilar[119])
        XCTAssertEqual(arka.gecmisIstekleri, 3, "son sayfadan sonra istek yok")
    }

    /// Android'de yükleme sürerken seçilen süzgeç atlanıyordu; burada son seçilen kazanır.
    func testHizliSuzgecDegisimindeEskiYanitAtilir() async {
        let t = Calendar.current.startOfDay(for: Date()).addingTimeInterval(43_200)
        var eski = gecmisCagrilari(1, t.addingTimeInterval(-40 * 86_400))[0]
        eski.id = "eski"
        let arka = DemoArkaUc(cagrilar: gecmisCagrilari(1, t) + [eski])
        let m = CagriGecmisiModel(arkaUc: arka, profil: mudur, saat: { t })
        var birak: CheckedContinuation<Void, Never>?
        let bekliyor = expectation(description: "ilk istek")
        arka.okumaBekletici = {
            arka.okumaBekletici = nil
            await withCheckedContinuation { birak = $0; bekliyor.fulfill() }
        }
        let ilk = Task { await m.gorundu() }
        await fulfillment(of: [bekliyor], timeout: 5)
        await m.sec(.ozel(eski.olusturma!, eski.olusturma!))
        XCTAssertEqual(m.cagrilar.map(\.id), ["eski"])
        birak?.resume()
        await ilk.value
        XCTAssertEqual(m.cagrilar.map(\.id), ["eski"])
        XCTAssertFalse(m.yukleniyor)
    }

    func testGecmisHatasiVeTekrar() async {
        let t = Calendar.current.startOfDay(for: Date()).addingTimeInterval(43_200)
        let arka = DemoArkaUc(cagrilar: gecmisCagrilari(60, t))
        let m = CagriGecmisiModel(arkaUc: arka, profil: mudur, saat: { t })
        arka.okumaHatasi = .ag
        await m.gorundu()
        XCTAssertEqual(m.hata, .ag)
        XCTAssertFalse(m.yuklendi, "hata boş liste gibi gösterilmez")
        arka.okumaHatasi = nil
        await m.tekrarDene()
        XCTAssertEqual(m.cagrilar.count, 50)
        arka.okumaHatasi = .ag
        await m.satirGorundu(m.cagrilar[49])
        XCTAssertEqual(m.cagrilar.count, 50, "sonraki sayfa düşünce eldeki liste kalır")
        XCTAssertEqual(m.hata, .ag)
        arka.okumaHatasi = nil
        await m.tekrarDene()
        XCTAssertEqual(m.cagrilar.count, 60)
        XCTAssertNil(m.hata)
    }
}

final class DonemTests: XCTestCase {
    private let takvim: Calendar = {
        var t = Calendar(identifier: .gregorian)
        t.timeZone = TimeZone(identifier: "Europe/Istanbul")!
        return t
    }()

    private func an(_ s: String) -> Date { ISO8601DateFormatter().date(from: s + "+03:00")! }

    func testSinirlar() {
        let pazar = an("2026-12-20T15:00:00")
        XCTAssertEqual(Donem.bugun.aralik(simdi: pazar, takvim: takvim).bas, an("2026-12-20T00:00:00"))
        XCTAssertEqual(Donem.hafta.aralik(simdi: pazar, takvim: takvim).bas, an("2026-12-14T00:00:00"), "hafta pazartesi başlar")
        XCTAssertEqual(Donem.hafta.aralik(simdi: an("2026-12-14T00:00:00"), takvim: takvim).bas, an("2026-12-14T00:00:00"))
        XCTAssertEqual(Donem.ay.aralik(simdi: pazar, takvim: takvim).bas, an("2026-12-01T00:00:00"))
        XCTAssertNil(Donem.ay.aralik(simdi: pazar, takvim: takvim).son)
        let ozel = Donem.ozel(an("2026-12-05T18:00:00"), an("2026-12-03T09:00:00"))
        XCTAssertTrue(ozel.icerir(an("2026-12-03T00:00:00"), simdi: pazar, takvim: takvim), "ters seçilen aralık düzelir")
        XCTAssertTrue(ozel.icerir(an("2026-12-05T23:59:59"), simdi: pazar, takvim: takvim))
        XCTAssertFalse(ozel.icerir(an("2026-12-06T00:00:00"), simdi: pazar, takvim: takvim))
        XCTAssertFalse(ozel.icerir(an("2026-12-02T23:59:59"), simdi: pazar, takvim: takvim))
    }

    func testEtiketler() {
        XCTAssertEqual(Donem.bugun.etiketler(takvim: takvim), ["Bugün", "Bu Hafta", "Bu Ay", "Tarih Seç"])
        XCTAssertEqual(Donem.ozel(an("2026-12-03T09:00:00"), an("2026-12-05T18:00:00")).etiketler(takvim: takvim).last, "3 Ara – 5 Ara")
    }

    func testGecmisSatiri() {
        let t = an("2026-12-20T15:00:00")
        var c = Cagri(id: "1", masaNo: "5", tip: "siparis", durum: "onaylandi", olusturma: t.addingTimeInterval(-900), urunler: [.init(urunAdi: "Çay", adet: 2)])
        c.onaylanma = t.addingTimeInterval(-720)
        XCTAssertEqual(IslemGecmisi.gecmisBasligi(c), "Sipariş (1 ürün)")
        XCTAssertEqual(IslemGecmisi.islemMetni(c, simdi: t, takvim: takvim), "Personel onayladı — 12 dk önce")
        c.durum = "serviste"
        XCTAssertEqual(IslemGecmisi.islemMetni(c, simdi: t, takvim: takvim), "Serviste — 12 dk önce")
        c.durum = "iptal"
        c.iptalEdenAd = "Ayşe"
        XCTAssertEqual(IslemGecmisi.islemMetni(c, simdi: t, takvim: takvim), "Ayşe iptal etti — 15 dk önce", "iptal zamanı yoksa oluşturma")
    }
}
