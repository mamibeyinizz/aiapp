import XCTest
@testable import QRServis

/// Müdür işlemleri gerçek SDK ve depodaki firestore.rules ile: kendi şubesinde çalışır, başka şubede REDDEDİLİR.
@MainActor
final class EmulatorMudurTests: EmulatorTemeli {
    private var uid = ""

    override func setUp() async throws {
        try await super.setUp()
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez"])
        try await Emulator.yaz("branches/sube2", ["ad": "Diğer"])
        let u = try await Emulator.kullanici("mudur1", ["ad": "Selin", "kullaniciAdi": "mudur1", "rol": "mudur", "branchId": "sube1"])
        _ = try await gir("mudur1")
        await MainActor.run { uid = u }
    }

    func testCagrilarYalnizKendiSubesinde() async throws {
        for (id, sube) in [("m1", "sube1"), ("m2", "sube2")] {
            try await Emulator.yaz("calls/\(id)", ["branchId": sube, "masaNo": "1", "tip": "garson", "durum": "bekliyor", "createdAt": Date().addingTimeInterval(-30)])
        }
        let kendi = await cagriSonucu("sube1")
        XCTAssertEqual(try XCTUnwrap(kendi).get().cagrilar.map(\.id), ["m1"])
        let diger = await cagriSonucu("sube2")
        XCTAssertEqual(diger, .failure(.izin))
        await reddedilir({ try await self.arka.cagriyiOnayla(id: "m2", uid: self.uid, ad: "Selin") }, "başka şubenin çağrısı")
        try await arka.cagriyiOnayla(id: "m1", uid: uid, ad: "Selin")
        let b = try await Emulator.oku("calls/m1")
        XCTAssertEqual(b["onaylayanUid"]?["stringValue"] as? String, uid)
    }

    /// Üç sorgu biçimi de (açık uçlu, üst sınırlı, sayfa sonrası) mevcut indekslerle ve kurallarla çalışır.
    func testGecmisSayfalariVeBaskaSube() async throws {
        let t = Date(timeIntervalSince1970: Date().timeIntervalSince1970.rounded(.down) - 60)
        try await withThrowingTaskGroup(of: Void.self) { g in
            for i in 0..<53 {
                let durum = ["onaylandi", "iptal", "serviste"][i % 3]
                g.addTask {
                    try await Emulator.yaz("calls/h\(i)", ["branchId": "sube1", "masaNo": "1", "tip": "garson", "durum": durum, "createdAt": t.addingTimeInterval(Double(-i))])
                }
            }
            g.addTask { try await Emulator.yaz("calls/bekleyen", ["branchId": "sube1", "masaNo": "1", "tip": "garson", "durum": "bekliyor", "createdAt": t]) }
            try await g.waitForAll()
        }
        let bas = t.addingTimeInterval(-3600)
        let ilk = try await arka.cagriGecmisi(subeId: "sube1", bas: bas, son: nil, devam: nil)
        XCTAssertEqual(ilk.cagrilar.map(\.id), (0..<50).map { "h\($0)" })
        XCTAssertNotNil(ilk.devam)
        let ikinci = try await arka.cagriGecmisi(subeId: "sube1", bas: bas, son: nil, devam: ilk.devam)
        XCTAssertEqual(ikinci.cagrilar.map(\.id), ["h50", "h51", "h52"])
        XCTAssertNil(ikinci.devam)
        let ust = try await arka.cagriGecmisi(subeId: "sube1", bas: t.addingTimeInterval(-2), son: t, devam: nil)
        XCTAssertEqual(ust.cagrilar.map(\.id), ["h1", "h2"], "üst sınır dahil değil")
        await reddedilir({ _ = try await self.arka.cagriGecmisi(subeId: "sube2", bas: bas, son: nil, devam: nil) }, "başka şubenin geçmişi")
    }

    // MARK: Ekip

    private func vardiya(_ id: String, _ sube: String, once saat: Double, _ ek: [String: Any] = [:]) async throws {
        let bas = Date().addingTimeInterval(-saat * 3600)
        let temel: [String: Any] = ["branchId": sube, "garsonUid": "g-\(sube)", "garsonAd": "Can", "baslangic": bas, "startAt": bas, "durum": "acik",
                                    "bitis": NSNull(), "endAt": NSNull(), "molada": false, "molaBaslangic": NSNull()]
        try await Emulator.yaz("shifts/\(id)", temel.merging(ek) { $1 })
    }

    func testEkipOkumaVeSilmeYalnizKendiSubesinde() async throws {
        for (id, sube, rol) in [("g-sube1", "sube1", "garson"), ("m-diger", "sube1", "mudur"), ("g-sube2", "sube2", "garson")] {
            try await Emulator.yaz("users/\(id)", ["ad": id, "kullaniciAdi": id, "rol": rol, "branchId": sube])
        }
        try await vardiya("s1", "sube1", once: 2)
        try await vardiya("s2", "sube2", once: 2)
        try await Emulator.yaz("shifts/s1/molalar/m1", ["baslangic": Date().addingTimeInterval(-600), "bitis": Date()])

        func ekip(_ sube: String) async -> Result<[String], VeriHatasi>? {
            await bekle("ekip \(sube)", { self.arka.ekibiDinle(subeId: sube, $0) }) { (r: Result<Anlik<[EkipUyesi]>, VeriHatasi>) in
                if case .success(let a) = r { return !a.onbellekten }
                return true
            }?.map { $0.deger.map(\.id) }
        }
        let kendi = await ekip("sube1"), diger = await ekip("sube2")
        XCTAssertEqual(kendi, .success(["g-sube1"]), "müdürler listede yok")
        XCTAssertEqual(diger, .failure(.izin))
        let acik = await bekle("açık vardiyalar", { self.arka.acikVardiyalariDinle(subeId: "sube1", $0) }) { (r: Result<Anlik<[Vardiya]>, VeriHatasi>) in
            if case .success(let a) = r { return !a.onbellekten }
            return true
        }
        XCTAssertEqual(try XCTUnwrap(acik).get().deger.map(\.id), ["s1"])
        let vardiyalar = try await arka.kisininVardiyalari(uid: "g-sube1", subeId: "sube1")
        XCTAssertEqual(vardiyalar.map(\.id), ["s1"])
        let molalar = try await arka.molalariOku(["s1"])
        XCTAssertEqual(molalar["s1"]?.map(\.id), ["m1"])
        await reddedilir({ _ = try await self.arka.kisininVardiyalari(uid: "g-sube2", subeId: "sube2") }, "başka şubenin vardiyaları")
        await reddedilir({ _ = try await self.arka.molalariOku(["s2"]) }, "başka şubenin molaları")

        await reddedilir({ try await self.arka.personeliSil(uid: "g-sube2") }, "başka şubenin personelini silme")
        await reddedilir({ try await self.arka.personeliSil(uid: "m-diger") }, "müdür hesabı silme")
        try await arka.personeliSil(uid: "g-sube1")
        let sonra = await ekip("sube1")
        XCTAssertEqual(sonra, .success([]))
    }

    func testUnutulanVardiyaKapatma() async throws {
        let molaBas = Date().addingTimeInterval(-4 * 3600)
        try await vardiya("uzun", "sube1", once: 14, ["molada": true, "molaBaslangic": molaBas])
        try await Emulator.yaz("shifts/uzun/molalar/acik", ["baslangic": molaBas, "startAt": molaBas, "bitis": NSNull(), "endAt": NSNull()])
        try await Emulator.yaz("shifts/uzun/molalar/bitmis", ["baslangic": molaBas.addingTimeInterval(-7200), "bitis": molaBas.addingTimeInterval(-3600), "sure": "1 saat"])
        try await vardiya("yeni", "sube1", once: 11.9)
        try await vardiya("simdi", "sube1", once: 13)
        try await vardiya("baska", "sube2", once: 14)
        let bitis = Date().addingTimeInterval(-6 * 3600)
        func kapat(_ id: String, _ b: Date?) async throws { try await arka.vardiyayiKapat(Vardiya(id: id), bitis: b, uid: uid, ad: "Selin") }

        await reddedilir({ try await kapat("yeni", bitis) }, "12 saat dolmamış vardiya")
        await reddedilir({ try await kapat("baska", bitis) }, "başka şubenin vardiyası")
        await reddedilir({ try await kapat("uzun", Date().addingTimeInterval(3600)) }, "gelecekte bitiş")

        // Bitiş açık molanın başlangıcından önce: mola kendi başlangıcında kapanır, kural kabul eder.
        try await kapat("uzun", bitis)
        let v = try await Emulator.oku("shifts/uzun")
        XCTAssertEqual(v["durum"]?["stringValue"] as? String, "kapali")
        XCTAssertEqual(v["molada"]?["booleanValue"] as? Bool, false)
        XCTAssertEqual(v["duzeltildi"]?["booleanValue"] as? Bool, true)
        XCTAssertEqual(v["kapatanUid"]?["stringValue"] as? String, uid)
        XCTAssertNotNil(v["bitis"]?["timestampValue"])
        XCTAssertEqual(v["bitis"]?["timestampValue"] as? String, v["endAt"]?["timestampValue"] as? String)
        let m = try await Emulator.oku("shifts/uzun/molalar/acik")
        XCTAssertEqual(m["bitis"]?["timestampValue"] as? String, m["baslangic"]?["timestampValue"] as? String)
        let eski = try await Emulator.oku("shifts/uzun/molalar/bitmis")
        XCTAssertEqual(eski["sure"]?["stringValue"] as? String, "1 saat", "bitmiş molaya dokunulmaz")

        try await kapat("simdi", nil)
        let s = try await Emulator.oku("shifts/simdi")
        XCTAssertNotNil(s["bitis"]?["timestampValue"], "sunucu saatiyle kapanır")
        await reddedilir({ try await kapat("simdi", bitis) }, "kapalı vardiya yeniden değiştirilemez")
    }

    func testRaporSorgulariYalnizKendiSubesinde() async throws {
        let gun = GunRaporu.gun(Date())
        for (id, sube, an) in [("r1", "sube1", gun.bas), ("r0", "sube1", gun.bas.addingTimeInterval(-1)), ("r2", "sube2", gun.bas), ("r3", "sube1", gun.son)] {
            try await Emulator.yaz("calls/\(id)", ["branchId": sube, "masaNo": "1", "tip": "garson", "durum": "bekliyor", "createdAt": an])
            try await Emulator.yaz("shifts/\(id)", ["branchId": sube, "garsonUid": "g", "baslangic": an, "durum": "acik"])
        }
        let c = try await arka.gununCagrilari(subeId: "sube1", bas: gun.bas, son: gun.son)
        XCTAssertEqual(c.map(\.id), ["r1"])
        let v = try await arka.vardiyalariOku(subeId: "sube1", bas: GunRaporu.vardiyaSorguBasi(gun.bas), son: gun.son)
        XCTAssertEqual(v.map(\.id), ["r0", "r1"])
        await reddedilir({ _ = try await self.arka.gununCagrilari(subeId: "sube2", bas: gun.bas, son: gun.son) }, "başka şubenin raporu")
        await reddedilir({ _ = try await self.arka.vardiyalariOku(subeId: "sube2", bas: gun.bas, son: gun.son) }, "başka şubenin vardiyaları")
    }

    func testDuyuruGonderDuzenlePasiflestirYalnizKendisi() async throws {
        let ben = Profil(uid: uid, rol: .mudur, subeId: "sube1", ad: "Selin", kullaniciAdi: "mudur1")
        try await arka.duyuruGonder(YeniDuyuru(gonderen: ben, subeAd: "Merkez", hedef: nil, baslik: "Şube", metin: "m"))
        try await arka.duyuruGonder(YeniDuyuru(gonderen: ben, subeAd: "Merkez", hedef: EkipUyesi(id: "g1", ad: "Ali"), baslik: "Kişi", metin: "m"))
        var baskaSube = ben
        baskaSube.subeId = "sube2"
        await reddedilir({ try await self.arka.duyuruGonder(YeniDuyuru(gonderen: baskaSube, subeAd: "Diğer", hedef: nil, baslik: "b", metin: "m")) }, "başka şubeye duyuru")

        func gonderilen(_ n: Int) async throws -> [Duyuru] {
            let r = await bekle("gönderilenler", { self.arka.gonderilenleriDinle(uid: self.uid, $0) }) { (r: Result<Anlik<[Duyuru]>, VeriHatasi>) in
                if case .success(let a) = r { return !a.onbellekten && a.deger.count == n }
                return true
            }
            return try XCTUnwrap(r).get().deger
        }
        let iki = try await gonderilen(2)
        XCTAssertEqual(Set(iki.map(\.baslik)), ["Şube", "Kişi"])
        XCTAssertNotNil(iki[0].olusturma)
        let kisi = try XCTUnwrap(iki.first { $0.hedefTipi == "user" })
        XCTAssertEqual([kisi.hedefUid, kisi.hedefAd, kisi.gonderenRol], ["g1", "Ali", "mudur"])
        try await arka.duyuruyuDuzenle(id: kisi.id, baslik: "Yeni", metin: "n")
        let b = try await Emulator.oku("announcements/\(kisi.id)")
        XCTAssertEqual(b["title"]?["stringValue"] as? String, "Yeni")
        try await arka.duyuruyuPasiflestir(id: kisi.id)
        let kalan = try await gonderilen(1)
        XCTAssertEqual(kalan.map(\.baslik), ["Şube"])

        try await Emulator.yaz("announcements/baska", ["branchId": "sube1", "senderUid": "admin", "senderRole": "admin", "targetType": "branch", "title": "t", "message": "m", "active": true])
        await reddedilir({ try await self.arka.duyuruyuDuzenle(id: "baska", baslik: "x", metin: "y") }, "başkasının duyurusu")
        await reddedilir({ try await self.arka.duyuruyuPasiflestir(id: "baska") }, "başkasının duyurusunu pasifleştirme")
    }

    func testSubeKonumuYalnizKendiSubesinde() async throws {
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez", "address": "Eski adres", "locationCheckEnabled": false])
        let ben = Profil(uid: uid, rol: .mudur, subeId: "sube1", ad: "Selin", kullaniciAdi: "mudur1")
        try await arka.subeKonumunuKaydet(Koordinat(enlem: 41.0082, boylam: 28.9784), yaricap: 200, adresiSil: true, kaydeden: ben)
        let s = try await arka.subeKaydi(subeId: "sube1")
        XCTAssertEqual(s.konum, Koordinat(enlem: 41.0082, boylam: 28.9784))
        XCTAssertEqual([s.ad, s.adres, "\(s.yaricap)"], ["Merkez", "", "200.0"])
        XCTAssertTrue(s.konumKontrolu)
        var baskaSube = ben
        baskaSube.subeId = "sube2"
        await reddedilir({ try await self.arka.subeKonumunuKaydet(Koordinat(enlem: 1, boylam: 1), yaricap: 100, adresiSil: false, kaydeden: baskaSube) }, "başka şubenin konumu")
    }

    /// Şube kodu ve site adresi okunur; emülatör bağlantısı gerçek siteye istek ATAMAZ.
    func testGarsonEklemeOkumalariVeGercekSiteKilidi() async throws {
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez", "isletmeKodu": "kafe-a"])
        try await Emulator.yaz("config/app", ["adminSiteUrl": "https://test.qrmenuofficial.com"])
        let kod = try await arka.subeKaydi(subeId: "sube1").isletmeKodu
        XCTAssertEqual(kod, "kafe-a")
        let site = await arka.yonetimSitesi()
        XCTAssertEqual(site, "https://test.qrmenuofficial.com")
        let anahtar = await arka.oturumAnahtari()
        XCTAssertFalse(anahtar?.isEmpty ?? true)
        await reddedilir({ _ = try await self.arka.subeKaydi(subeId: "sube2") }, "başka şubenin kaydı")
        XCTAssertNil(arka.wpGonderici)
        do {
            _ = try await arka.wpGonder(YonetimSitesi.uc(nil, "create-user"), Data())
            XCTFail("istek atıldı")
        } catch { XCTAssertEqual(error as? PersonelEkleme.GonderimHatasi, .baglanamadi) }
    }
}
