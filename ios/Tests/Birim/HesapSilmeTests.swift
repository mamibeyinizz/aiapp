import XCTest
@testable import QRServis

/// "Hesabımı Sil" sırası ve yarıda kalma durumları (sahte sunucu). Gerçek SDK ve kurallar: EmulatorHesapSilmeTests.
@MainActor
final class HesapSilmeTests: XCTestCase {
    private let depo = UserDefaults(suiteName: "HesapSilmeTests-\(UUID().uuidString)")!

    private func ac(_ ad: String, _ arka: DemoArkaUc) async -> OturumModel {
        let m = OturumModel(arkaUc: arka, depo: depo)
        await m.girisYap(kullaniciAdi: ad, sifre: DemoArkaUc.sifre)
        guard case .acik = m.durum else { XCTFail("giriş olmadı: \(ad)"); return m }
        return m
    }

    private func acikMi(_ m: OturumModel) -> Bool {
        if case .acik = m.durum { return true }
        return false
    }

    func testSiraDogruVeYerelVeriTemizlenir() async {
        for ad in ["garson.kapali", "mutfak.kapali", "bar.kapali", "komi.kapali", "mudur"] {
            let arka = DemoArkaUc()
            let m = await ac(ad, arka)
            depo.set(Date(), forKey: CagrilarModel.gizlemeAnahtari)
            let hata = await m.hesabiSil(sifre: DemoArkaUc.sifre)
            XCTAssertNil(hata, ad)
            XCTAssertEqual(arka.silmeAdimlari, (ad == "mudur" ? [] : [.vardiya]) + [.sifre, .belge, .hesap, .yerel], ad)
            XCTAssertEqual(m.durum, .cikis, ad)
            XCTAssertEqual(m.girisBilgisi, OturumModel.silindi, ad)
            XCTAssertNil(m.girisHatasi, ad)
            XCTAssertFalse(m.silmeSuruyor, ad)
            for anahtar in ["oturum.profil", "hesap.silinen", CagrilarModel.gizlemeAnahtari] { XCTAssertNil(depo.object(forKey: anahtar), "\(ad) \(anahtar)") }
            await m.girisYap(kullaniciAdi: ad, sifre: DemoArkaUc.sifre)
            XCTAssertEqual(m.girisHatasi, "Kullanıcı adı veya şifre hatalı", ad)
            XCTAssertNil(m.girisBilgisi, "yeni denemede eski bilgi kalkar")
        }
    }

    func testAcikVardiyadaBaslamaz() async {
        let arka = DemoArkaUc()
        let m = await ac("garson", arka)
        let hata = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertEqual(hata, "Önce vardiyanızı bitirin.")
        XCTAssertEqual(arka.silmeAdimlari, [.vardiya])
        XCTAssertTrue(acikMi(m))
    }

    func testYanlisVeBosSifredeHicbirSeySilinmez() async {
        let arka = DemoArkaUc()
        let m = await ac("garson.kapali", arka)
        let yanlis = await m.hesabiSil(sifre: "yanlis")
        XCTAssertEqual(yanlis, "Şifre hatalı. Hiçbir şey silinmedi.")
        let bos = await m.hesabiSil(sifre: "")
        XCTAssertEqual(bos, "Şifrenizi girin.")
        XCTAssertEqual(arka.silmeAdimlari, [.vardiya, .sifre])
        XCTAssertTrue(arka.silinenBelgeler.isEmpty && arka.silinenHesaplar.isEmpty)
        XCTAssertTrue(acikMi(m))
        XCTAssertNil(depo.string(forKey: "hesap.silinen"))
    }

    func testCevrimdisiBaslamaz() async {
        for (ad, adim, hata) in [("garson.kapali", DemoArkaUc.SilmeAdimi.vardiya, VeriHatasi.ag as Error), ("mudur", .sifre, GirisHatasi.ag)] {
            let arka = DemoArkaUc()
            arka.silmeHatasi = { $0 == adim ? hata : nil }
            let m = await ac(ad, arka)
            let sonuc = await m.hesabiSil(sifre: DemoArkaUc.sifre)
            XCTAssertEqual(sonuc, "İnternet bağlantısı yok ya da zayıf. Hiçbir şey silinmedi.", ad)
            XCTAssertEqual(arka.silmeAdimlari, [adim], ad)
            XCTAssertTrue(acikMi(m), ad)
        }
    }

    func testAdminSilemezPasifHesapSilebilir() async {
        let arka = DemoArkaUc()
        let admin = await ac("admin", arka)
        let a = await admin.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertNil(a)
        XCTAssertTrue(arka.silmeAdimlari.isEmpty && acikMi(admin))
        admin.cikisYap()

        // Pasif hesap vardiyasını okuyamaz (kural `.izin` döner).
        arka.silmeHatasi = { $0 == .vardiya ? VeriHatasi.izin : nil }
        let m = await ac("garson.kapali", arka)
        let g = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertNil(g)
        XCTAssertEqual(m.durum, .cikis)
        XCTAssertEqual(arka.silinenHesaplar, ["garson.kapali"])
    }

    func testAuthSilinemezseYarimKalirVeYenidenDenenir() async {
        let arka = DemoArkaUc()
        var bozuk = true
        arka.silmeHatasi = { $0 == .hesap && bozuk ? GirisHatasi.ag : nil }
        let m = await ac("garson.kapali", arka)
        let hata = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertNil(hata, "hata alt sayfada değil yarım silme ekranında gösterilir")
        XCTAssertEqual(m.durum, .silmeYarim(uid: "garson.kapali"))
        XCTAssertEqual(m.silmeHatasi, "İnternet bağlantısı yok ya da zayıf.")
        XCTAssertFalse(m.silmeSuruyor)
        XCTAssertNil(depo.object(forKey: "oturum.profil"), "ad ve rol cihazda kalmaz")
        await m.silmeyiTamamla()
        XCTAssertEqual(m.durum, .silmeYarim(uid: "garson.kapali"))
        bozuk = false
        await m.silmeyiTamamla()
        XCTAssertEqual(m.durum, .cikis)
        XCTAssertEqual(m.girisBilgisi, OturumModel.silindi)
        XCTAssertNil(depo.object(forKey: "hesap.silinen"))
    }

    func testYarimSilmeUygulamaAcilinca_VeYenidenGirincaSurer() async {
        let arka = DemoArkaUc()
        arka.silmeHatasi = { $0 == .hesap ? GirisHatasi.diger : nil }
        let ilk = await ac("garson.kapali", arka)
        _ = await ilk.hesabiSil(sifre: DemoArkaUc.sifre)

        let acilis = OturumModel(arkaUc: arka, depo: depo)
        XCTAssertEqual(acilis.durum, .silmeYarim(uid: "garson.kapali"))
        XCTAssertEqual(arka.cikisSayisi, 0, "yarım silmenin oturumu kapatılmaz")

        acilis.cikisYap()  // "Daha sonra"
        XCTAssertEqual(acilis.durum, .cikis)
        await acilis.girisYap(kullaniciAdi: "garson.kapali", sifre: DemoArkaUc.sifre)
        XCTAssertEqual(acilis.durum, .silmeYarim(uid: "garson.kapali"), "\"kullanıcı kaydı bulunamadı\" ile dışarıda bırakılmaz")
        arka.silmeHatasi = nil
        await acilis.silmeyiTamamla()
        XCTAssertEqual(acilis.durum, .cikis)
        XCTAssertEqual(arka.silinenHesaplar, ["garson.kapali"])
    }

    func testEskimisOturumYenidenGirisIster() async {
        let arka = DemoArkaUc()
        arka.silmeHatasi = { $0 == .hesap ? GirisHatasi.oturumGecersiz : nil }
        let m = await ac("garson.kapali", arka)
        _ = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertEqual(m.durum, .cikis)
        XCTAssertEqual(m.girisHatasi, OturumModel.silmeIcinGiris)
        arka.silmeHatasi = nil
        await m.girisYap(kullaniciAdi: "garson.kapali", sifre: DemoArkaUc.sifre)
        await m.silmeyiTamamla()
        XCTAssertEqual(m.girisBilgisi, OturumModel.silindi)
    }

    /// İşlem sunucuda oldu ama yanıtı gelmedi: hesap yerindeymiş gibi davranılmaz.
    func testBelgeSilmeYanitiKaybolursa() async {
        let arka = DemoArkaUc()
        let m = await ac("garson.kapali", arka)
        arka.silmeHatasi = { $0 == .belge ? VeriHatasi.ag : nil }
        let kopuk = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertEqual(kopuk, OturumModel.baglantiKoptu, "belge duruyor")
        XCTAssertTrue(acikMi(m))

        arka.kayitSonucu = .success(.yok)
        let silinmis = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertNil(silinmis)
        XCTAssertEqual(m.durum, .cikis)
        XCTAssertEqual(arka.silinenHesaplar, ["garson.kapali"])
    }

    /// Yanıt kaybolduktan sonra uygulama kapanırsa: açılıştaki yenileme çıkışa değil yarım silmeye götürür.
    func testBelgeGitmisseAcilistakiYenilemeYarimSilmeyeGoturur() async {
        let arka = DemoArkaUc()
        let m = await ac("garson.kapali", arka)
        arka.silmeHatasi = { $0 == .belge ? VeriHatasi.ag : nil }
        _ = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        arka.kayitSonucu = .success(.yok)
        await m.profiliYenile()
        XCTAssertEqual(m.durum, .silmeYarim(uid: "garson.kapali"))
    }

    /// Silme hiç olmadıysa sonraki giriş işareti kaldırır; hesabı ileride yönetici silerse eski davranış sürer.
    func testVazgecilenSilmeIzBirakmaz() async {
        let arka = DemoArkaUc()
        let m = await ac("garson.kapali", arka)
        arka.silmeHatasi = { $0 == .belge ? VeriHatasi.izin : nil }
        let hata = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertEqual(hata, "Sunucu silmeye izin vermedi. Hiçbir şey silinmedi.")
        m.cikisYap()
        await m.girisYap(kullaniciAdi: "garson.kapali", sifre: DemoArkaUc.sifre)
        XCTAssertNil(depo.object(forKey: "hesap.silinen"))
        arka.kayitSonucu = .success(.yok)
        await m.profiliYenile()
        XCTAssertEqual(m.durum, .cikis)
    }

    /// Belge silinince açık dinleyiciler izin hatası alır; hiçbiri akışı kesmez ya da oturumu çıkışa düşürmez.
    func testDinleyicilerinIzinHatasiAkisiKesmez() async {
        let arka = DemoArkaUc()
        let m = await ac("garson.kapali", arka)
        guard case .acik(let p) = m.durum else { return XCTFail("oturum") }
        let vardiya = VardiyaModel(arkaUc: arka, konum: DemoKonum(), profil: p)
        let duyurular = DuyurularModel(arkaUc: arka, profil: p)
        vardiya.baslat()
        duyurular.baslat()
        arka.silmeHatasi = { $0 == .hesap ? GirisHatasi.ag : nil }
        _ = await m.hesabiSil(sifre: DemoArkaUc.sifre)
        XCTAssertEqual(vardiya.serit, .izin)
        XCTAssertEqual(duyurular.serit, .izin)
        XCTAssertEqual(m.durum, .silmeYarim(uid: p.uid))
        XCTAssertNotNil(arka.oturumUid)
        vardiya.durdur()
        duyurular.durdur()
    }
}
