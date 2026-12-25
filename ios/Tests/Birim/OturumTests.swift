import XCTest
@testable import QRServis

@MainActor
final class OturumTests: XCTestCase {
    /// Her test kendi boş deposuyla başlar.
    private let depo = UserDefaults(suiteName: "OturumTests-\(UUID().uuidString)")!

    private func acikProfil(_ m: OturumModel) -> Profil? {
        if case .acik(let p) = m.durum { return p }
        return nil
    }

    func testGirisRoluAcarVeYenidenAcilistaKorunur() async {
        let arka = DemoArkaUc()
        let m = OturumModel(arkaUc: arka, depo: depo)
        await m.girisYap(kullaniciAdi: " Garson ", sifre: DemoArkaUc.sifre)
        XCTAssertEqual(acikProfil(m)?.rol, .garson)
        XCTAssertNil(m.girisHatasi)
        XCTAssertFalse(m.girisSuruyor)
        XCTAssertEqual(acikProfil(OturumModel(arkaUc: arka, depo: depo))?.uid, "garson")
    }

    func testYanlisSifreVeBosAlan() async {
        let m = OturumModel(arkaUc: DemoArkaUc(), depo: depo)
        await m.girisYap(kullaniciAdi: "garson", sifre: "yanlis")
        XCTAssertEqual(m.girisHatasi, "Kullanıcı adı veya şifre hatalı")
        await m.girisYap(kullaniciAdi: "garson", sifre: " ")
        XCTAssertEqual(m.girisHatasi, GirisPlani.bosHata)
        XCTAssertEqual(m.durum, .cikis)
    }

    func testKaydiOlmayanVeRoluGecersizHesapIceriAlinmaz() async {
        for (kayit, mesaj) in [(KullaniciKaydi.yok, OturumModel.kayitYok), (.gecersizRol, OturumModel.rolGecersiz)] {
            let arka = DemoArkaUc()
            arka.kayitSonucu = .success(kayit)
            let m = OturumModel(arkaUc: arka, depo: depo)
            await m.girisYap(kullaniciAdi: "garson", sifre: DemoArkaUc.sifre)
            XCTAssertEqual(m.girisHatasi, mesaj)
            XCTAssertEqual(m.durum, .cikis)
            XCTAssertNil(arka.oturumUid, "Auth oturumu açık bırakılmaz")
        }
        XCTAssertEqual(KullaniciKaydi(uid: "u", veri: ["rol": "Garson"]), .gecersizRol)
        XCTAssertEqual(KullaniciKaydi(uid: "u", veri: nil), .yok)
    }

    func testSilinenHesapYenilemedeCikarAgHatasiCikarmaz() async {
        let arka = DemoArkaUc()
        let m = OturumModel(arkaUc: arka, depo: depo)
        await m.girisYap(kullaniciAdi: "garson", sifre: DemoArkaUc.sifre)
        arka.kayitSonucu = .failure(.ag)
        await m.profiliYenile()
        XCTAssertNotNil(acikProfil(m))
        arka.kayitSonucu = .success(.yok)
        await m.profiliYenile()
        XCTAssertEqual(m.durum, .cikis)
    }

    func testYerelKaydiOlmayanEskiAuthOturumuKapatilir() {
        let arka = DemoArkaUc(oturumUid: "garson")
        XCTAssertEqual(OturumModel(arkaUc: arka, depo: depo).durum, .cikis)
        XCTAssertEqual(arka.cikisSayisi, 1)
    }

    /// Arayüz testlerinin `-demoOturum` yolu: yalnız demo sunucusu verebilir; bilinmeyen ad oturum açmaz.
    func testDemoOturumuAcikBaslar() {
        let m = OturumModel(arkaUc: DemoArkaUc(hazirOturum: "garson.kapali"), depo: depo)
        XCTAssertEqual(acikProfil(m)?.rol, .garson)
        XCTAssertNil((m.arkaUc as? DemoArkaUc)?.vardiya, "kullanıcı adındaki durum girişteki gibi uygulanır")
        let bos = UserDefaults(suiteName: "OturumTests-\(UUID().uuidString)")!
        XCTAssertEqual(OturumModel(arkaUc: DemoArkaUc(hazirOturum: "patron"), depo: bos).durum, .cikis)
        XCTAssertEqual(OturumModel(arkaUc: DemoArkaUc(hazirOturum: nil), depo: bos).durum, .cikis)
    }

    func testCikisVeOturumDususu() async {
        let arka = DemoArkaUc()
        let m = OturumModel(arkaUc: arka, depo: depo)
        await m.girisYap(kullaniciAdi: "mudur", sifre: DemoArkaUc.sifre)
        XCTAssertEqual(acikProfil(m)?.rol, .mudur)
        arka.oturumuDusur()
        XCTAssertEqual(m.durum, .cikis)
        await m.girisYap(kullaniciAdi: "admin", sifre: DemoArkaUc.sifre)
        m.cikisYap()
        XCTAssertEqual(m.durum, .cikis)
        XCTAssertNil(arka.oturumUid)
    }
}

@MainActor
final class CagrilarModelTests: XCTestCase {
    private let profil = Profil(uid: "u1", rol: .garson, subeId: "s", ad: "Ayşe", kullaniciAdi: "ayse")
    private var simdi = Date(timeIntervalSince1970: 1_700_000_000)

    private func kur(_ arka: DemoArkaUc, gecikme: Double = 5) -> CagrilarModel {
        let m = CagrilarModel(arkaUc: arka, profil: profil, cevrimdisiGecikmesi: gecikme, saat: { self.simdi })
        m.baslat()
        return m
    }

    private func bekle(_ kosul: () -> Bool) async {
        for _ in 0..<200 where !kosul() { try? await Task.sleep(nanoseconds: 10_000_000) }
        XCTAssertTrue(kosul())
    }

    func testListeSiraliVeGrupludur() {
        let m = kur(DemoArkaUc(simdi: simdi))
        XCTAssertEqual(m.satirlar.map(\.id), ["group_5", "c2", "c4"])
        XCTAssertTrue(m.yuklendi)
    }

    func testOnayYazarVeOlayYayinlar() async {
        let arka = DemoArkaUc(simdi: simdi)
        let m = kur(arka)
        await m.onayla(arka.cagrilar[3])
        XCTAssertEqual(arka.cagrilar[3].durum, "onaylandi")
        XCTAssertEqual(arka.cagrilar[3].onaylayanUid, "u1")
        XCTAssertEqual(m.onayOlayi, .init(masaNo: "3", onaylayanAd: "Ayşe"))
        XCTAssertNil(m.bildirim)
        XCTAssertTrue(m.islemde.isEmpty)
        m.durdur()
    }

    func testCiftDokunmaTekYazma() async {
        let arka = DemoArkaUc(simdi: simdi)
        let m = kur(arka)
        async let a: Void = m.onayla(arka.cagrilar[0])
        async let b: Void = m.onayla(arka.cagrilar[0])
        _ = await (a, b)
        XCTAssertEqual(arka.yazmaSayisi, 1)
        m.durdur()
    }

    func testYazmaHatasiBildirilirVeTekrarDenenebilir() async {
        let arka = DemoArkaUc(simdi: simdi)
        let m = kur(arka)
        let c = arka.cagrilar[0]
        arka.yazmaHatasi = .ag
        await m.onayla(c)
        XCTAssertEqual(m.bildirim, "Çağrı onaylanamadı: Bağlantı hatası, tekrar deneyin")
        arka.yazmaHatasi = .izin
        await m.onayla(c)
        XCTAssertEqual(m.bildirim, "Çağrı onaylanamadı: Erişim izniniz yok")
        arka.yazmaHatasi = nil
        await m.onayla(c)
        XCTAssertEqual(arka.cagrilar[0].durum, "onaylandi")
        await m.onayla(c)
        XCTAssertEqual(m.bildirim, "Bu çağrı zaten işleme alınmış.")
        m.durdur()
    }

    func testIptalYalnizSiparisVeNedenle() async {
        let arka = DemoArkaUc(simdi: simdi)
        let m = kur(arka)
        await m.iptalEt(arka.cagrilar[0], neden: "x")
        await m.iptalEt(arka.cagrilar[1], neden: "  ")
        XCTAssertEqual(arka.yazmaSayisi, 0)
        await m.iptalEt(arka.cagrilar[1], neden: " Ürün bitti ")
        XCTAssertEqual(arka.cagrilar[1].iptalNedeni, "Ürün bitti")
        XCTAssertEqual(m.bildirim, "Sipariş iptal edildi")
        XCTAssertNil(m.onayOlayi, "iptal, onay şeridi göstermez")
        m.durdur()
    }

    func testKapananCagriYirmiSaniyeSonraDuser() async {
        let arka = DemoArkaUc(cagrilar: [Cagri(id: "x", masaNo: "1", tip: "garson", durum: "bekliyor", olusturma: simdi)], simdi: simdi)
        let m = kur(arka)
        arka.cagrilar[0].durum = "hazirlaniyor"
        XCTAssertEqual(m.satirlar.count, 1)
        simdi.addTimeInterval(21)
        await bekle { m.satirlar.isEmpty }
        m.durdur()
    }

    func testCevrimdisiSeridiGecikmeliCikarVeKalkar() async {
        let arka = DemoArkaUc(cagrilar: [], simdi: simdi)
        let m = kur(arka, gecikme: 0.05)
        XCTAssertNil(m.serit)
        arka.dinleyiciyeYolla(.success(CagriAnlik(cagrilar: [], onbellekten: true)))
        XCTAssertNil(m.serit, "kısa kopma şerit göstermez")
        await bekle { m.serit == .ag }
        arka.dinleyiciyeYolla(.success(CagriAnlik(cagrilar: [], onbellekten: false)))
        XCTAssertNil(m.serit)
        arka.dinleyiciyeYolla(.failure(.izin))
        XCTAssertEqual(m.serit, .izin)
        m.tekrarDene()
        XCTAssertNil(m.serit)
        m.durdur()
    }
}
