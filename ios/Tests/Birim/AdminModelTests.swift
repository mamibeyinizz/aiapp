import XCTest
@testable import QRServis

/// Admin ekranlarının modeli; bellek içi demo veriyle.
@MainActor
final class AdminModelTests: XCTestCase {
    private let admin = Profil(uid: "admin", rol: .admin, subeId: "", ad: "Deniz Arslan", kullaniciAdi: "admin")

    private func kur() -> (DemoArkaUc, AdminModel) {
        let arka = DemoArkaUc()
        let m = AdminModel(arkaUc: arka, profil: admin, cevrimdisiGecikmesi: 0.05)
        m.baslat()
        return (arka, m)
    }

    func testListelerVeCevrimdisi() async {
        let (arka, m) = kur()
        XCTAssertTrue(m.yuklendi)
        XCTAssertEqual(m.subeler.map(\.id), ["moda", "demo-sube", "pendik"], "en yeni üstte")
        XCTAssertEqual(m.kullanicilar("demo-sube").count, 6, "admin sayılmaz")
        XCTAssertEqual(m.duyurular("moda").map(\.id), ["d3"], "yalnız herkese gönderilen")
        XCTAssertEqual(m.duyurular(nil).count, 3)
        arka.subeDinleyen?(.success(Anlik(deger: [], yazmaBekliyor: true)))
        XCTAssertEqual(m.subeler.count, 3, "sunucunun kabul etmediği yazma gösterilmez")
        arka.subeDinleyen?(.failure(.izin))
        XCTAssertEqual(m.serit, .izin)
        m.tekrarDene()
        XCTAssertNil(m.serit)
        m.durdur()

        arka.demoOnbellekten = true
        arka.digerKullanicilar = []
        arka.ekip = []
        let m2 = AdminModel(arkaUc: arka, profil: admin)
        m2.baslat()
        XCTAssertFalse(m2.yuklendi, "kullanıcılar gelmeden şube kartı 0 kullanıcı demez")
        m2.durdur()
    }

    func testSubeEkleVeDuzenleCakisma() async throws {
        let (arka, m) = kur()
        let ayniSlug = await m.subeEkle(ad: "Başka", slug: "Kadikoy")
        XCTAssertEqual(ayniSlug, "Bu slug (kadikoy) ile bir şube zaten mevcut. Lütfen farklı bir slug belirleyin.")
        let moda = try XCTUnwrap(m.sube("moda"))
        let ayniAd = await m.subeDuzenle(moda, ad: "KADIKÖY", slug: "moda")
        XCTAssertEqual(ayniAd, "Bu isimde (KADIKÖY) bir şube zaten mevcut. Lütfen farklı bir isim belirleyin.")
        arka.okumaHatasi = .ag
        let okunamadi = await m.subeEkle(ad: "Yeni", slug: "yeni")
        XCTAssertEqual(okunamadi, "Bağlantı hatası, tekrar deneyin", "denetlenemeyen şube eklenmez")
        XCTAssertEqual(arka.yazmaSayisi, 0)
        arka.okumaHatasi = nil
        let oldu = await m.subeEkle(ad: "Yeni", slug: "yeni")
        XCTAssertNil(oldu)
        let yeni = try XCTUnwrap(m.subeler.first)
        XCTAssertEqual([yeni.ad, yeni.slug], ["Yeni", "yeni"])
        XCTAssertTrue(yeni.konumEksik, "yeni şube uyarıyla gelir")
        guard case .ekle(_, let alanlar)? = arka.yonetimYazimlari.first?.islemler.first else { return XCTFail("şube yazılmadı") }
        XCTAssertEqual((alanlar["apiKey"] as? GizliAnahtar)?.deger.count, 32, "Android için yazılmaya devam eder")
        let duzenlendi = await m.subeDuzenle(moda, ad: "Moda 2", slug: "moda")
        XCTAssertNil(duzenlendi)
        XCTAssertEqual(m.sube("moda")?.ad, "Moda 2")
        XCTAssertEqual(arka.yonetimYazimlari.map(\.baslik), ["Şube Oluşturuldu", "Şube Bilgisi Güncellendi"])
    }

    func testSubeAyarlariVeSilme() async throws {
        let (arka, m) = kur()
        let s = try XCTUnwrap(m.sube("demo-sube"))
        await m.konumKontrolu(s, false)
        XCTAssertEqual(m.sube("demo-sube")?.bilgi.konumKontrolu, false)
        arka.yazmaHatasi = .izin
        await m.subeAktif(s, false)
        XCTAssertEqual(m.bildirim, "Erişim izniniz yok")
        XCTAssertEqual(m.sube("demo-sube")?.aktif, true)
        arka.yazmaHatasi = nil
        await m.subeAktif(s, false)
        XCTAssertEqual(m.sube("demo-sube")?.aktif, false)
        let yanlis = await m.subeSil(s, yazilanAd: "Kadık")
        XCTAssertNotNil(yanlis)
        XCTAssertNotNil(m.sube("demo-sube"))
        let silindi = await m.subeSil(s, yazilanAd: "kadıköy ")
        XCTAssertNil(silindi)
        XCTAssertNil(m.sube("demo-sube"))
        XCTAssertEqual(m.kullanicilar("demo-sube").count, 6, "kullanıcı kayıtları kalır")
        XCTAssertEqual(arka.yonetimYazimlari.last?.ayrinti, "Şube: Kadıköy (kadikoy). Kalan kullanıcı kaydı: 6.")
    }

    func testKullaniciIslemleri() async throws {
        let (arka, m) = kur()
        let g = try XCTUnwrap(m.kullanicilar.first { $0.id == "garson" })
        await m.kullaniciAktif(g, false)
        XCTAssertEqual(m.bildirim, "Kullanıcı pasife alındı")
        let bos = await m.kullaniciDuzenle(g, ad: " ", rol: .garson)
        XCTAssertEqual(bos, "Ad Soyad alanı boş bırakılamaz.")
        let mudurOldu = await m.kullaniciDuzenle(g, ad: "Ayşe Y.", rol: .mudur)
        XCTAssertNil(mudurOldu)
        XCTAssertEqual(m.kullanicilar.first { $0.id == "garson" }.map { [$0.ad, $0.rolEtiketi] }, ["Ayşe Y.", "Müdür"])
        await m.kullaniciSil(g)
        XCTAssertNil(m.kullanicilar.first { $0.id == "garson" })

        // Kendisi ve pencere açıkken admin yapılan kişi: istek gitmez.
        let once = arka.yazmaSayisi
        await m.kullaniciSil(Kullanici(id: "admin", rol: .garson))
        XCTAssertEqual(m.bildirim, AdminModel.yetkiYok)
        let can = try XCTUnwrap(m.kullanicilar.first { $0.id == "can" })
        arka.digerKullanicilar.append(Kullanici(id: "can", rol: .admin))
        arka.ekip.removeAll { $0.id == "can" }
        await m.kullaniciAktif(can, false)
        XCTAssertEqual(m.bildirim, AdminModel.yetkiYok)
        XCTAssertEqual(arka.yazmaSayisi, once)
    }

    func testTopluPasifKismiBasari() async {
        let (arka, m) = kur()
        arka.digerKullanicilar += (0..<800).map { Kullanici(id: "t\($0)", kullaniciAdi: "t\($0)", rol: .garson, subeId: "moda") }
        var sira = 0
        arka.yonetimYazmaHatasi = { _ in sira += 1; return sira == 2 ? .izin : nil }
        await m.topluPasif(Set(m.kullanicilar.map(\.id)), subeId: "moda")
        XCTAssertEqual(sira, 3, "düşen parça diğerlerini durdurmaz")
        XCTAssertEqual(m.bildirim, "402 kullanıcı pasife alındı, 399 kullanıcı alınamadı (Erişim izniniz yok) ve hâlâ aktif.")
        XCTAssertEqual(m.kullanicilar("moda").filter(\.aktif).count, 399, "söylenen sayı gerçek sayı")
        XCTAssertTrue(m.kullanicilar("demo-sube").contains(where: \.aktif), "başka şubeye dokunulmaz")
        XCTAssertFalse(m.topluSuruyor)
    }

    /// Müdürdeki WordPress yoluyla aynı; şube seçili şubedir, işletme kodu şube belgesinden taze okunur.
    func testKullaniciEklemeSeciliSubeye() async {
        let (arka, m) = kur()
        let ekip = EkipModel(arkaUc: arka, profil: admin.subesinde("moda"), bekle: { _ in })
        var istekler: [[String: String]] = []
        arka.wpYaniti = { istekler.append($1); return .init(kod: 200, govde: Data(#"{"success":true}"#.utf8)) }
        let h1 = await ekip.garsonEkle(ad: "Ece", kullaniciAdi: "ece", sifre: "gizli-1", rol: .mudur)
        XCTAssertNil(h1)
        XCTAssertEqual(istekler.last?["rol"], "mudur")
        XCTAssertEqual(istekler.last?["branchId"], "moda")
        XCTAssertEqual(ekip.bildirim, "Kullanıcı başarıyla oluşturuldu.")
        for rol in [Rol.mutfak, .bar, .komi, .admin] {
            let h = await ekip.garsonEkle(ad: "Ece", kullaniciAdi: "ece", sifre: "gizli-1", rol: rol)
            XCTAssertNotNil(h, rol.rawValue)
        }
        let mudur = EkipModel(arkaUc: arka, profil: Profil(uid: "mudur", rol: .mudur, subeId: "demo-sube", ad: "", kullaniciAdi: "mudur"), bekle: { _ in })
        let h2 = await mudur.garsonEkle(ad: "Ece", kullaniciAdi: "ece", sifre: "gizli-1", rol: .mudur)
        XCTAssertNotNil(h2, "müdür müdür ekleyemez")
        XCTAssertEqual(istekler.count, 1)

        arka.wpYaniti = { _, _ in istekler.append([:]); throw PersonelEkleme.GonderimHatasi.yanitsiz }
        let belirsiz = await ekip.garsonEkle(ad: "Ece", kullaniciAdi: "ece2", sifre: "gizli-1")
        XCTAssertEqual(belirsiz, PersonelEkleme.yanitsiz)
        XCTAssertEqual(istekler.count, 2, "belirsiz istek yinelenmez")

        arka.wpYaniti = nil
        let h3 = await ekip.garsonEkle(ad: "Ece", kullaniciAdi: "ece3", sifre: "gizli-1", rol: .mudur)
        XCTAssertNil(h3)
        XCTAssertEqual(m.kullanicilar("moda").first { $0.kullaniciAdi == "ece3" }?.rol, .mudur)
    }

    func testDuyurular() async throws {
        let (arka, m) = kur()
        let bos = await m.duyuruGonder(.herkes, baslik: " ", metin: "m")
        XCTAssertNotNil(bos)
        let yok = await m.duyuruGonder(.sube("yok"), baslik: "b", metin: "m")
        XCTAssertEqual(yok, "Lütfen bir şube seçin")
        let adminOlmaz = await m.duyuruGonder(.kisi("admin"), baslik: "b", metin: "m")
        XCTAssertEqual(adminOlmaz, "Lütfen bir personel seçin")
        XCTAssertEqual(arka.yazmaSayisi, 0)
        for (h, sube, tip) in [(DuyuruHedefi.herkes, "all", "all_staff"), (.sube("moda"), "moda", "branch"), (.kisi("elif"), "moda", "user")] {
            let hata = await m.duyuruGonder(h, baslik: tip, metin: "m")
            XCTAssertNil(hata)
            let d = try XCTUnwrap(m.duyurular.first)
            XCTAssertEqual([d.baslik, d.subeId, d.hedefTipi, d.gonderenRol], [tip, sube, tip, "admin"])
        }
        let d = try XCTUnwrap(m.duyurular.first { $0.id == "d1" })
        let duzen = await m.duyuruDuzenle(d, baslik: " Yeni ", metin: "metin")
        XCTAssertNil(duzen)
        XCTAssertEqual(m.duyurular.first { $0.id == "d1" }?.baslik, "Yeni")
        await m.duyuruPasif(d)
        await m.duyuruSil(try XCTUnwrap(m.duyurular.first { $0.id == "d2" }))
        XCTAssertFalse(m.duyurular.contains { ["d1", "d2"].contains($0.id) })
        XCTAssertEqual(arka.yonetimYazimlari.map(\.baslik), ["Duyuru Düzenlendi", "Duyuru Pasifleştirildi", "Duyuru Silindi"])
    }

    /// Şube konumu ekranı admin'de seçili şubeye yazar.
    func testKonumSeciliSubeye() async {
        let (arka, m) = kur()
        let k = SubeKonumuModel(arkaUc: arka, konum: DemoKonum(), profil: admin.subesinde("moda"))
        await k.yukle()
        XCTAssertEqual(k.sube?.ad, "Moda")
        k.sec(DemoKonum.uzakta)
        await k.kaydet()
        XCTAssertEqual(m.sube("moda")?.bilgi.konum, DemoKonum.uzakta)
        XCTAssertEqual(m.sube("moda")?.konumEksik, false)
        XCTAssertEqual(m.sube("demo-sube")?.bilgi.konum, DemoKonum.subede)
    }
}
