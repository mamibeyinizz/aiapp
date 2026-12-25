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

    // MARK: Ekip

    func testEkipListesiIkiDinleyiciyiBekler() async {
        let arka = DemoArkaUc()
        let m = EkipModel(arkaUc: arka, profil: mudur, cevrimdisiGecikmesi: 0.05)
        m.baslat()
        XCTAssertTrue(m.yuklendi)
        XCTAssertEqual(m.uyeler.map(\.id), ["garson", "can", "burak", "mehmet", "zeynep"])
        arka.vardiyalarDinleyen?(.failure(.diger))
        XCTAssertEqual(m.serit, .diger)
        XCTAssertEqual(m.uyeler.count, 5, "hata eldeki listeyi silmez")
        m.tekrarDene()
        XCTAssertNil(m.serit)

        let m2 = EkipModel(arkaUc: arka, profil: mudur, cevrimdisiGecikmesi: 0.05)
        arka.ekip = []
        m2.baslat()
        XCTAssertEqual(m2.uyeler, [])
        XCTAssertTrue(m2.yuklendi)
        arka.ekipDinleyen?(.success(Anlik(deger: [], onbellekten: true)))
        await sartiBekle { m2.serit == .ag }
        arka.ekipDinleyen?(.success(Anlik(deger: [])))
        XCTAssertNil(m2.serit)
    }

    func testCevrimdisiBosOnbellekEkipYokDemekDegil() {
        let arka = DemoArkaUc()
        arka.demoOnbellekten = true
        arka.ekipVardiyalari = []
        let m = EkipModel(arkaUc: arka, profil: mudur)
        m.baslat()
        XCTAssertFalse(m.yuklendi, "vardiyalar sunucudan gelmeden kimse \"Vardiyada değil\" görünmez")
        arka.vardiyalarDinleyen?(.success(Anlik(deger: [])))
        XCTAssertTrue(m.yuklendi)
        m.durdur()
    }

    func testUnutulanVardiyaKapanir() async throws {
        let arka = DemoArkaUc()
        let m = EkipModel(arkaUc: arka, profil: mudur)
        m.baslat()
        let erken = try XCTUnwrap(m.acikVardiyalar["garson"]), v = try XCTUnwrap(m.acikVardiyalar["can"])
        let h1 = await m.vardiyayiKapat(erken, bitis: Date())
        XCTAssertNotNil(h1, "12 saat dolmadan kapatılamaz")
        let h2 = await m.vardiyayiKapat(v, bitis: v.baslangic!)
        XCTAssertEqual(h2, "Bitiş, başlangıçtan sonra olmalı.")
        XCTAssertEqual(arka.yazmaSayisi, 0)
        arka.yazmaHatasi = .izin
        let h3 = await m.vardiyayiKapat(v, bitis: v.baslangic!.addingTimeInterval(8 * 3600))
        XCTAssertEqual(h3, "Erişim izniniz yok")
        arka.yazmaHatasi = nil
        let h4 = await m.vardiyayiKapat(v, bitis: v.baslangic!.addingTimeInterval(8 * 3600))
        XCTAssertNil(h4)
        XCTAssertNil(m.acikVardiyalar["can"])
        XCTAssertEqual(m.bildirim, "Vardiya kapatıldı.")
        let k = KisiModel(arkaUc: arka, uye: m.uyeler.first { $0.id == "can" }!, subeId: "demo-sube")
        await k.sec(.ozel(v.baslangic!, v.baslangic!))
        XCTAssertEqual(k.kayitlar.map(\.toplamMetni), ["8 saat"])
        XCTAssertEqual(k.kayitlar.first?.vardiya.duzeltildi, true)
        XCTAssertEqual(KisiOzeti.toplam(k.ozet.net), "8 sa")
    }

    func testKisiDetayiDonemVeHata() async {
        let t = Date(), arka = DemoArkaUc(simdi: t)
        let k = KisiModel(arkaUc: arka, uye: arka.ekip[0], subeId: "demo-sube", saat: { t })
        arka.okumaHatasi = .ag
        await k.yukle()
        XCTAssertEqual(k.hata, .ag)
        XCTAssertFalse(k.yuklendi)
        arka.okumaHatasi = nil
        await k.sec(.ozel(t.addingTimeInterval(-10 * 86_400), t))
        XCTAssertEqual(k.kayitlar.map(\.id), ["v1", "vg1", "vg2"])
        XCTAssertEqual([k.ozet.brut, k.ozet.mola, k.ozet.net].map(KisiOzeti.toplam), ["16 sa", "30 dk", "15 sa 30 dk"])
        XCTAssertEqual(k.ozet.haric, 1)
    }

    func testPersonelSilme() async {
        let arka = DemoArkaUc()
        let m = EkipModel(arkaUc: arka, profil: mudur)
        m.baslat()
        let u = m.uyeler[0]
        arka.yazmaHatasi = .ag
        await m.sil(u)
        XCTAssertEqual(m.bildirim, "Bağlantı hatası, tekrar deneyin")
        XCTAssertEqual(m.uyeler.count, 5)
        arka.yazmaHatasi = nil
        await m.sil(u)
        XCTAssertEqual(m.bildirim, "Personel silindi.")
        XCTAssertFalse(m.uyeler.contains(u))
    }

    func testGarsonEklemeSahteSunucuyla() async {
        let arka = DemoArkaUc()
        let m = EkipModel(arkaUc: arka, profil: mudur, bekle: { _ in })
        m.baslat()
        func ekle(_ ad: String = "Deniz Er", _ k: String = "Deniz", _ s: String = "gizli-123") async -> String? { await m.garsonEkle(ad: ad, kullaniciAdi: k, sifre: s) }
        var istekler: [(URL, [String: String])] = []
        arka.wpYaniti = { istekler.append(($0, $1)); return .init(kod: 503, govde: Data()) }
        let bos = await ekle(" "), kisa = await ekle("Deniz", "deniz", "12345")
        XCTAssertEqual(bos, "Lütfen tüm alanları doldurunuz.")
        XCTAssertEqual(kisa, "Şifre en az 6 karakter olmalı")
        XCTAssertTrue(istekler.isEmpty)
        let mesgul = await ekle()
        XCTAssertEqual(mesgul, PersonelEkleme.mesgul)
        XCTAssertEqual(istekler.count, 3)
        XCTAssertEqual(istekler[0].0.absoluteString, "https://yonetim.qrmenuofficial.com/wp-json/qrservis/v1/create-user")
        XCTAssertEqual(istekler[0].1, ["idToken": "demo-anahtar", "kullaniciAdi": "deniz", "sifre": "gizli-123", "rol": "garson", "ad": "Deniz Er", "branchId": "demo-sube"])

        arka.okumaHatasi = .ag
        let kodYok = await ekle()
        XCTAssertEqual(kodYok, "Bağlantı hatası, tekrar deneyin")
        XCTAssertEqual(istekler.count, 3, "şube kodu okunamadan istek gitmez")
        arka.okumaHatasi = nil
        arka.wpYaniti = nil
        let oldu = await ekle()
        XCTAssertNil(oldu)
        XCTAssertEqual(m.bildirim, "Garson başarıyla oluşturuldu.")
        XCTAssertTrue(m.uyeler.contains { $0.kullaniciAdi == "deniz" })
        let ayni = await ekle()
        XCTAssertEqual(ayni, "Bu kullanıcı adı zaten kullanılıyor")
    }

    // MARK: Gün Sonu Raporu

    func testRaporModeli() async throws {
        let t = Calendar.current.startOfDay(for: Date()).addingTimeInterval(20 * 3600)
        let arka = DemoArkaUc(simdi: t)
        let m = GunRaporuModel(arkaUc: arka, profil: mudur, saat: { t })
        await m.yukle()
        XCTAssertEqual(m.rapor?.cagriSayisi, 8)
        XCTAssertEqual(m.rapor?.personel.map(\.ad), ["Ayşe Yılmaz", "Burak Şahin", "Can Öztürk", "Mehmet Kaya"])
        XCTAssertTrue(m.bugunMu)
        await m.kaydir(1)
        XCTAssertTrue(m.bugunMu, "yarına geçilmez")
        await m.kaydir(-1)
        XCTAssertFalse(m.bugunMu)
        XCTAssertEqual(m.rapor?.cagriSayisi, 0)
        XCTAssertEqual(m.rapor?.personel.map(\.uid), ["garson"])
        arka.okumaHatasi = .ag
        await m.yukle()
        XCTAssertEqual(m.hata, .ag)
        XCTAssertNil(m.rapor)
    }

    // MARK: Duyurular

    func testDuyuruGonderDuzenlePasiflestir() async throws {
        let arka = DemoArkaUc()
        let m = GonderilenlerModel(arkaUc: arka, profil: mudur)
        m.baslat()
        XCTAssertEqual(m.duyurular.map(\.id), ["d1", "d2"], "yönetimin duyurusu gönderilenlerde yok")
        let bos = await m.gonder(hedef: nil, baslik: "Başlık", metin: "  ")
        XCTAssertNotNil(bos)
        XCTAssertEqual(arka.yazmaSayisi, 0)
        arka.yazmaHatasi = .ag
        let ag = await m.gonder(hedef: nil, baslik: "Başlık", metin: "Mesaj")
        XCTAssertEqual(ag, "Bağlantı hatası, tekrar deneyin")
        arka.yazmaHatasi = nil
        let oldu = await m.gonder(hedef: arka.ekip[1], baslik: "Başlık", metin: "Mesaj")
        XCTAssertNil(oldu)
        let yeni = try XCTUnwrap(m.duyurular.first)
        XCTAssertEqual([yeni.hedefTipi, yeni.hedefUid, yeni.hedefAd, yeni.subeId, yeni.gonderenUid], ["user", "can", "Can Öztürk", "demo-sube", "mudur"])
        XCTAssertEqual(DuyuruOkunma(yeni, ekip: arka.ekip).etiket, "0/1 okudu")
        let duzenlendi = await m.duzenle(yeni, baslik: " Yeni başlık ", metin: "Mesaj")
        XCTAssertNil(duzenlendi)
        XCTAssertEqual(m.duyurular.first?.baslik, "Yeni başlık")
        await m.pasiflestir(yeni)
        XCTAssertEqual(m.duyurular.map(\.id), ["d1", "d2"])
        XCTAssertEqual(m.bildirim, "Duyuru pasifleştirildi")
    }

    // MARK: Şube Konumu

    func testKonumIzniReddedilinceElleGirisCalisir() async {
        let arka = DemoArkaUc()
        arka.sube.adres = "Moda Cd. 1"
        arka.sube.konumKontrolu = false
        let m = SubeKonumuModel(arkaUc: arka, konum: DemoKonum(izinYaniti: .reddedildi), profil: mudur)
        arka.okumaHatasi = .ag
        await m.yukle()
        XCTAssertEqual(m.hata, .ag)
        arka.okumaHatasi = nil
        await m.yukle()
        XCTAssertEqual(m.secim, DemoKonum.subede)
        XCTAssertFalse(m.degisti)
        await m.gpsKullan()
        XCTAssertTrue(m.izinKapali)
        XCTAssertEqual(m.secim, DemoKonum.subede)
        XCTAssertNotNil(m.elleSec(enlem: "95", boylam: "29"))
        XCTAssertNil(m.elleSec(enlem: "41,0082", boylam: "28,9784"))
        m.yaricap = "10"
        await m.kaydet()
        XCTAssertEqual(m.bildirim, "En az 20 m olmalı.")
        XCTAssertEqual(arka.yazmaSayisi, 0)
        m.yaricap = "200"
        arka.yazmaHatasi = .izin
        await m.kaydet()
        XCTAssertEqual(m.bildirim, "Erişim izniniz yok")
        XCTAssertEqual(m.sube?.konum, DemoKonum.subede, "yazılmadan kayıtlı görünmez")
        arka.yazmaHatasi = nil
        await m.kaydet()
        XCTAssertEqual(m.bildirim, "Şube konumu güncellendi")
        XCTAssertEqual(arka.sube.konum, Koordinat(enlem: 41.0082, boylam: 28.9784))
        XCTAssertEqual(arka.sube.yaricap, 200)
        XCTAssertTrue(arka.sube.konumKontrolu)
        XCTAssertEqual(arka.sube.adres, "", "taşınan şubenin eski adresi kalmaz")
        XCTAssertFalse(m.degisti)
    }

    func testGpsKonumuKaydedilmedenYazilmaz() async {
        let arka = DemoArkaUc(), konum = DemoKonum(sonuc: .success(DemoKonum.uzakta))
        let m = SubeKonumuModel(arkaUc: arka, konum: konum, profil: mudur)
        await m.yukle()
        await m.gpsKullan()
        XCTAssertEqual(m.secim, DemoKonum.uzakta)
        XCTAssertTrue(m.degisti)
        XCTAssertEqual(arka.yazmaSayisi, 0)
        konum.sonuc = .failure(.alinamadi)
        await m.gpsKullan()
        XCTAssertEqual(m.bildirim, "Konum alınamadı. Haritadan seçin ya da koordinat girin.")
        XCTAssertEqual(m.secim, DemoKonum.uzakta)
        arka.sube.adres = "Moda Cd. 1"
        await m.yukle()
        m.yaricap = "300"
        await m.kaydet()
        XCTAssertEqual(arka.sube.adres, "Moda Cd. 1", "yalnız yarıçap değişince adres kalır")
    }

    private func sartiBekle(_ sart: () -> Bool) async {
        for _ in 0..<200 where !sart() { try? await Task.sleep(nanoseconds: 10_000_000) }
        XCTAssertTrue(sart())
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
