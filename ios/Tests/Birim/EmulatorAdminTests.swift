import XCTest
@testable import QRServis

/// Admin yazmaları gerçek SDK ve depodaki firestore.rules ile; aynı yazmalar müdürde REDDEDİLİR.
@MainActor
final class EmulatorAdminTests: EmulatorTemeli {
    private var admin = Profil(uid: "", rol: .admin, subeId: "", ad: "Deniz", kullaniciAdi: "admin1")
    private var mudur = Profil(uid: "", rol: .mudur, subeId: "sube1", ad: "Selin", kullaniciAdi: "mudur1")
    private let merkez = SubeKaydi(id: "sube1", bilgi: Sube(ad: "Merkez"), slug: "merkez")

    override func setUp() async throws {
        try await super.setUp()
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez", "slug": "merkez", "apiKey": "sahte-anahtar", "aktif": true, "locationCheckEnabled": true])
        try await Emulator.yaz("branches/tarihsiz", ["ad": "Eski", "slug": "eski"])
        let a = try await Emulator.kullanici("admin1", ["ad": "Deniz", "kullaniciAdi": "admin1", "rol": "admin"])
        let m = try await Emulator.kullanici("mudur1", ["ad": "Selin", "kullaniciAdi": "mudur1", "rol": "mudur", "branchId": "sube1"])
        for i in 1...3 { try await Emulator.yaz("users/g\(i)", ["ad": "G\(i)", "kullaniciAdi": "g\(i)", "rol": "garson", "branchId": "sube1", "aktif": true]) }
        await MainActor.run { (admin.uid, mudur.uid) = (a, m) }
        _ = try await gir("admin1")
    }

    private func garson(_ i: Int) -> Kullanici { Kullanici(id: "g\(i)", ad: "G\(i)", kullaniciAdi: "g\(i)", rol: .garson, subeId: "sube1") }

    private func sunucudan<T>(_ r: Result<Anlik<T>, VeriHatasi>) -> Bool {
        if case .success(let a) = r { return !a.onbellekten && !a.yazmaBekliyor }
        return true
    }

    private func sonuc<T>(_ ad: String, _ dinle: (@escaping @MainActor (Result<Anlik<T>, VeriHatasi>) -> Void) -> DinlemeyiBitir) async -> Result<T, VeriHatasi>? {
        await bekle(ad, dinle, sunucudan)?.map(\.deger)
    }

    func testOkumalarAdmineAcikMudureKapali() async throws {
        let subeler = await sonuc("şubeler") { self.arka.subeleriDinle($0) }
        XCTAssertEqual(try XCTUnwrap(subeler).get().map(\.id).sorted(), ["sube1", "tarihsiz"], "createdAt'i olmayan şube de gelir")
        let kisiler = await sonuc("kullanıcılar") { self.arka.kullanicilariDinle($0) }
        XCTAssertEqual(try XCTUnwrap(kisiler).get().count, 5)
        let duyurular = await sonuc("duyurular") { self.arka.butunDuyurulariDinle($0) }
        XCTAssertEqual(try XCTUnwrap(duyurular).get().count, 0)
        let guncel = try await arka.subeleriOku()
        XCTAssertEqual(guncel.count, 2)

        arka.cikisYap()
        _ = try await gir("mudur1")
        let s = await sonuc("müdür şubeler") { self.arka.subeleriDinle($0) }, k = await sonuc("müdür kullanıcılar") { self.arka.kullanicilariDinle($0) }
        XCTAssertEqual(s, .failure(.izin))
        XCTAssertEqual(k, .failure(.izin))
        await reddedilir({ _ = try await self.arka.subeleriOku() }, "müdür bütün şubeleri okuyamaz")
    }

    func testSubeYazimlariVeDenetimKaydi() async throws {
        let ekle = YonetimYazimi.subeEkle(ad: "Yeni", slug: "yeni", yapan: admin)
        try await arka.yonetimYaz(ekle)
        var b = try await Emulator.oku("branches/\(ekle.subeId)")
        let anahtar = try XCTUnwrap(b["apiKey"]?["stringValue"] as? String)
        XCTAssertEqual(anahtar.count, 32)
        XCTAssertNotNil(b["createdAt"]?["timestampValue"], "sunucu saati")
        XCTAssertEqual(b["aktif"]?["booleanValue"] as? Bool, true)

        for y in [YonetimYazimi.subeDuzenle(merkez, ad: "Merkez 2", slug: "merkez-2", yapan: admin), .subeAktif(merkez, false, yapan: admin),
                  .konumKontrolu(merkez, false, yapan: admin)] { try await arka.yonetimYaz(y) }
        b = try await Emulator.oku("branches/sube1")
        XCTAssertEqual([b["ad"], b["slug"]].map { $0?["stringValue"] as? String }, ["Merkez 2", "merkez-2"])
        XCTAssertEqual([b["aktif"], b["locationCheckEnabled"]].map { $0?["booleanValue"] as? Bool }, [false, false])
        XCTAssertEqual(b["apiKey"]?["stringValue"] as? String, "sahte-anahtar", "düzenleme mevcut anahtara dokunmaz")
        try await arka.subeKonumunuKaydet(Koordinat(enlem: 41, boylam: 29), yaricap: 200, adresiSil: true, kaydeden: admin.subesinde("sube1"))

        try await arka.yonetimYaz(.subeSil(merkez, kullanici: 4, yapan: admin))
        do { _ = try await Emulator.oku("branches/sube1"); XCTFail("şube duruyor") } catch let h as Emulator.IstekHatasi { XCTAssertEqual(h.kod, 404) }
        let g = try await Emulator.oku("users/g1")
        XCTAssertEqual(g["branchId"]?["stringValue"] as? String, "sube1", "kullanıcı kaydı kalır")

        let kayitlar = try await Emulator.liste("audit_logs")
        XCTAssertEqual(Set(kayitlar.compactMap { $0["action"]?["stringValue"] as? String }),
                       ["Şube Oluşturuldu", "Şube Bilgisi Güncellendi", "Şube Durumu Değiştirildi", "GPS Kısıtı Güncellendi", "Şube Konumu Güncellendi", "Şube Silindi"])
        XCTAssertTrue(kayitlar.allSatisfy { $0["actorUid"]?["stringValue"] as? String == admin.uid })
        XCTAssertFalse("\(kayitlar)".contains(anahtar), "üretilen anahtar denetim kaydına girmez")
    }

    func testKullaniciYazimlari() async throws {
        let duzenle = try XCTUnwrap(YonetimYazimi.kullaniciDuzenle(garson(1), ad: "Ali", rol: .mudur, yapan: admin))
        try await arka.yonetimYaz(duzenle)
        let b = try await Emulator.oku("users/g1")
        XCTAssertEqual([b["ad"], b["rol"]].map { $0?["stringValue"] as? String }, ["Ali", "mudur"])
        for y in YonetimYazimi.topluPasif([garson(2), garson(3)], subeId: "sube1", yapan: admin) { try await arka.yonetimYaz(y) }
        for i in 2...3 {
            let g = try await Emulator.oku("users/g\(i)")
            XCTAssertEqual(g["aktif"]?["booleanValue"] as? Bool, false)
        }
        let sil = try XCTUnwrap(YonetimYazimi.kullaniciSil(garson(2), yapan: admin))
        try await arka.yonetimYaz(sil)
        do { _ = try await Emulator.oku("users/g2"); XCTFail("kullanıcı duruyor") } catch let h as Emulator.IstekHatasi { XCTAssertEqual(h.kod, 404) }

        // Silinmiş kullanıcı: parça bütünüyle düşer, denetim kaydı da yazılmaz.
        let once = try await Emulator.liste("audit_logs").count
        let eski = try XCTUnwrap(YonetimYazimi.kullaniciAktif(garson(2), true, yapan: admin))
        do { try await arka.yonetimYaz(eski); XCTFail("olmayan kullanıcı yazıldı") } catch {}
        let sonra = try await Emulator.liste("audit_logs").count
        XCTAssertEqual(sonra, once)
    }

    func testDuyuruYazimlari() async throws {
        try await arka.duyuruGonder(YeniDuyuru(gonderen: admin.subesinde(YeniDuyuru.herkes), subeAd: "Tüm Şubeler", hedef: nil, baslik: "Herkese", metin: "m"))
        try await arka.duyuruGonder(YeniDuyuru(gonderen: admin.subesinde("sube1"), subeAd: "Merkez", hedef: garson(1).uye, baslik: "Kişiye", metin: "m"))
        try await Emulator.yaz("announcements/m1", ["branchId": "sube1", "senderUid": mudur.uid, "senderRole": "mudur", "targetType": "branch", "title": "Müdürden", "message": "m", "active": true, "readUids": [String]()])
        let s = await sonuc("duyurular") { self.arka.butunDuyurulariDinle($0) }
        let hepsi = try XCTUnwrap(s).get()
        XCTAssertEqual(Set(hepsi.map(\.baslik)), ["Herkese", "Kişiye", "Müdürden"])
        let mudurun = try XCTUnwrap(hepsi.first { $0.id == "m1" }), herkese = try XCTUnwrap(hepsi.first { $0.baslik == "Herkese" })
        XCTAssertEqual([herkese.subeId, herkese.hedefTipi, herkese.gonderenRol], ["all", "all_staff", "admin"])
        try await arka.yonetimYaz(.duyuruDuzenle(mudurun, baslik: "Düzeltildi", metin: "y", yapan: admin))
        try await arka.yonetimYaz(.duyuruPasif(mudurun, yapan: admin))
        let b = try await Emulator.oku("announcements/m1")
        XCTAssertEqual(b["title"]?["stringValue"] as? String, "Düzeltildi")
        XCTAssertEqual(b["active"]?["booleanValue"] as? Bool, false)
        try await arka.yonetimYaz(.duyuruSil(herkese, yapan: admin))
        let kalan = await sonuc("silme sonrası") { self.arka.butunDuyurulariDinle($0) }
        XCTAssertEqual(try XCTUnwrap(kalan).get().map(\.baslik), ["Kişiye"])
    }

    private func anahtarYazimi(_ yapan: Profil) -> YonetimYazimi {
        YonetimYazimi(yapan: yapan, subeId: "sube1", baslik: "x", ayrinti: "x", islemler: [.guncelle("branches/sube1", ["apiKey": GizliAnahtar.uret()])])
    }

    /// Aynı biçimdeki izinli yazma geçer: apiKey'i reddeden denetim kaydı değil, şube kuralıdır.
    func testMudurApiKeyYazamaz() async throws {
        arka.cikisYap()
        _ = try await gir("mudur1")
        try await arka.yonetimYaz(.konumKontrolu(merkez, false, yapan: mudur))
        await reddedilir({ try await self.arka.yonetimYaz(self.anahtarYazimi(self.mudur)) }, "apiKey")
        let b = try await Emulator.oku("branches/sube1")
        XCTAssertEqual(b["locationCheckEnabled"]?["booleanValue"] as? Bool, false)
        XCTAssertEqual(b["apiKey"]?["stringValue"] as? String, "sahte-anahtar")
    }

    func testMudurAdminYazmalariniYapamaz() async throws {
        arka.cikisYap()
        _ = try await gir("mudur1")
        // Paketleri admin kuralıyla üretip müdür oturumuyla gönderir: reddi veren uygulama değil, kuraldır.
        let yapan = Profil(uid: mudur.uid, rol: .admin, subeId: "sube1", ad: "Selin", kullaniciAdi: "mudur1")
        let herkese = Duyuru(id: "yok", subeId: "sube1", baslik: "x")
        // Müdür kendi garsonunu pasife alabilir (kural izin verir); başka şubeninkini alamaz, kimsenin rolünü değiştiremez.
        try await Emulator.yaz("users/dis", ["ad": "Dış", "rol": "garson", "branchId": "sube2", "aktif": true])
        let dis = Kullanici(id: "dis", rol: .garson, subeId: "sube1")
        for (ad, y) in [("şube ekleme", YonetimYazimi.subeEkle(ad: "X", slug: "x", yapan: yapan)), ("şube düzenleme", .subeDuzenle(merkez, ad: "X", slug: "x", yapan: yapan)),
                        ("şube pasif", .subeAktif(merkez, false, yapan: yapan)), ("anahtar", anahtarYazimi(yapan)), ("şube silme", .subeSil(merkez, kullanici: 0, yapan: yapan)),
                        ("kullanıcı pasif", try XCTUnwrap(.kullaniciAktif(dis, false, yapan: yapan))), ("rol", try XCTUnwrap(.kullaniciDuzenle(garson(1), ad: "x", rol: .mudur, yapan: yapan))),
                        ("duyuru silme", .duyuruSil(herkese, yapan: yapan))] {
            await reddedilir({ try await self.arka.yonetimYaz(y) }, ad)
        }
        await reddedilir({ try await self.arka.duyuruGonder(YeniDuyuru(gonderen: yapan.subesinde(YeniDuyuru.herkes), subeAd: "Tüm Şubeler", hedef: nil, baslik: "b", metin: "m")) }, "herkese duyuru")
        let kayitlar = try await Emulator.liste("audit_logs")
        XCTAssertEqual(kayitlar.count, 0, "reddedilen işlemin denetim kaydı da yazılmaz")
        let b = try await Emulator.oku("branches/sube1")
        XCTAssertEqual(b["apiKey"]?["stringValue"] as? String, "sahte-anahtar")
    }
}
