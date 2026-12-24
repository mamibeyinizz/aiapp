import XCTest
@testable import QRServis

/// Gerçek Firebase iOS SDK'sı + depodaki firestore.rules (emülatörde). Kural değiştirmeden çalıştığının kanıtı.
@MainActor
final class EmulatorTests: XCTestCase {
    /// Firebase süreç başına bir kez yapılandırılır.
    private static let arka = FirebaseArkaUc(emulator: true)
    private var arka: FirebaseArkaUc { Self.arka }
    private var garsonUid = ""

    override func setUp() async throws {
        try await Emulator.hazirla()
        await MainActor.run { Self.arka.cikisYap() }
        try await Self.baglantiyiBekle()
        let uid = try await Emulator.kullanici("garson1", ["ad": "Ayşe", "kullaniciAdi": "garson1", "rol": "garson", "branchId": "sube1", "aktif": true, "fcmToken": "android-anahtari"])
        await MainActor.run { garsonUid = uid }
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez", "locationCheckEnabled": false])
        try await cagri("c1", "sube1", ["tip": "hesap", "masaNo": "5"])
        try await cagri("c2", "sube1", ["tip": "siparis", "masaNo": "7", "items": [["urunAdi": "Çay", "adet": 2]] as [Any]])
        try await cagri("eski", "sube1", ["createdAt": Date().addingTimeInterval(-48 * 3600)])
        try await cagri("baska", "sube2", [:])
    }

    private static var bagli = false

    /// SDK ilk bağlantıyı 10 sn'de kuramazsa okuma `.ag` döner. Sunucudan gelen herhangi bir yanıt (oturumsuz okumada `.izin`)
    /// bağlantının kurulduğunu gösterir; testler ancak ondan sonra başlar.
    private static func baglantiyiBekle() async throws {
        guard !bagli else { return }
        let son = Date().addingTimeInterval(90)
        while !bagli {
            do { _ = try await arka.kullaniciKaydi(uid: "yok"); bagli = true } catch VeriHatasi.izin { bagli = true } catch {
                if Date() > son { throw error }
                try await Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
    }

    private func cagri(_ id: String, _ sube: String, _ ek: [String: Any]) async throws {
        let temel: [String: Any] = ["branchId": sube, "masaNo": "1", "tip": "garson", "durum": "bekliyor", "createdAt": Date().addingTimeInterval(-30)]
        try await Emulator.yaz("calls/\(id)", temel.merging(ek) { $1 })
    }

    private func gir(_ ad: String = "garson1") async throws -> String {
        try await arka.girisYap(eposta: "\(ad)@qrservis.local", sifre: Emulator.sifre)
    }

    /// Dinleyicinin `kosul`u sağlayan ilk sonucunu bekler.
    private func bekle<T>(_ ad: String, _ dinle: (@escaping @MainActor (T) -> Void) -> DinlemeyiBitir, _ kosul: @escaping (T) -> Bool) async -> T? {
        let b = expectation(description: ad)
        b.assertForOverFulfill = false
        var sonuc: T?
        let bitir = dinle { v in
            if sonuc == nil, kosul(v) { sonuc = v; b.fulfill() }
        }
        await fulfillment(of: [b], timeout: 15)
        bitir()
        return sonuc
    }

    private func cagriSonucu(_ sube: String) async -> Result<CagriAnlik, VeriHatasi>? {
        await bekle("çağrılar \(sube)", { self.arka.cagrilariDinle(subeId: sube, baslangic: CagriDurumu.canliPencereBaslangici(Date()), $0) }) { (s: Result<CagriAnlik, VeriHatasi>) in
            if case .success(let a) = s { return !a.onbellekten }
            return true
        }
    }

    private func reddedilir(_ islem: () async throws -> Void, _ mesaj: String) async {
        do { try await islem(); XCTFail("kabul edildi: \(mesaj)") } catch { XCTAssertEqual(error as? VeriHatasi, .izin, mesaj) }
    }

    func testGirisVeProfil() async throws {
        let uid = try await gir()
        XCTAssertEqual(uid, garsonUid)
        let kayit = try await arka.kullaniciKaydi(uid: uid)
        XCTAssertEqual(kayit, .gecerli(Profil(uid: uid, rol: .garson, subeId: "sube1", ad: "Ayşe", kullaniciAdi: "garson1")))
    }

    func testYanlisSifreVeOlmayanKullaniciAyniHata() async {
        for (ad, sifre) in [("garson1", "yanlis-sifre"), ("yokboyle", Emulator.sifre)] {
            do { _ = try await arka.girisYap(eposta: "\(ad)@qrservis.local", sifre: sifre); XCTFail(ad) } catch { XCTAssertEqual(error as? GirisHatasi, .kimlik, ad) }
        }
    }

    func testGarsonYalnizKendiSubesininSonCagrilariniGorur() async throws {
        _ = try await gir()
        let sonuc = await cagriSonucu("sube1")
        let anlik = try XCTUnwrap(sonuc).get()
        XCTAssertEqual(Set(anlik.cagrilar.map(\.id)), ["c1", "c2"])
        XCTAssertEqual(anlik.cagrilar.first { $0.id == "c2" }?.urunAdedi, 2)
        let diger = await cagriSonucu("sube2")
        XCTAssertEqual(diger, .failure(.izin))
    }

    func testOnayKurallardanGecerVeDogruAlanlariYazar() async throws {
        let uid = try await gir()
        try await arka.cagriyiOnayla(id: "c1", uid: uid, ad: "Ayşe")
        let b = try await Emulator.oku("calls/c1")
        XCTAssertEqual(b["durum"]?["stringValue"] as? String, "onaylandi")
        XCTAssertEqual(b["onaylayanUid"]?["stringValue"] as? String, uid)
        XCTAssertEqual(b["onaylayanAd"]?["stringValue"] as? String, "Ayşe")
        XCTAssertNotNil(b["onaylandiAt"]?["timestampValue"], "sunucu saati")
        XCTAssertEqual(b["masaNo"]?["stringValue"] as? String, "5", "diğer alanlar durur")
        await reddedilir({ try await self.arka.cagriyiOnayla(id: "c1", uid: uid, ad: "Ayşe") }, "ikinci onay")
        await reddedilir({ try await self.arka.cagriyiOnayla(id: "baska", uid: uid, ad: "Ayşe") }, "başka şube")
    }

    func testSiparisIptali() async throws {
        let uid = try await gir()
        try await arka.siparisiIptalEt(id: "c2", neden: "Ürün bitti", uid: uid, ad: "Ayşe")
        let b = try await Emulator.oku("calls/c2")
        XCTAssertEqual(b["durum"]?["stringValue"] as? String, "iptal")
        XCTAssertEqual(b["iptalNedeni"]?["stringValue"] as? String, "Ürün bitti")
        XCTAssertNotNil(b["iptalAt"]?["timestampValue"])
    }

    func testPasifGarsonVeMutfakCagriGoremez() async throws {
        try await Emulator.kullanici("pasif", ["rol": "garson", "branchId": "sube1", "aktif": false])
        try await Emulator.kullanici("asci", ["rol": "mutfak", "branchId": "sube1"])
        for ad in ["pasif", "asci"] {
            _ = try await gir(ad)
            let s = await cagriSonucu("sube1")
            XCTAssertEqual(s, .failure(.izin), ad)
            arka.cikisYap()
        }
    }

    func testVardiyaVeSubeDinleyicileri() async throws {
        let uid = try await gir()
        let kapali = await bekle("vardiya yok", { self.arka.acikVardiyayiDinle(uid: uid, $0) }) { (_: Result<Vardiya?, VeriHatasi>) in true }
        XCTAssertEqual(kapali, .success(nil))
        let bas = Date(timeIntervalSince1970: Date().timeIntervalSince1970.rounded(.down) - 600)
        try await Emulator.yaz("shifts/v1", ["garsonUid": uid, "garsonAd": "Ayşe", "branchId": "sube1", "durum": "acik", "baslangic": bas, "molada": false])
        let acik = await bekle("vardiya açık", { self.arka.acikVardiyayiDinle(uid: uid, $0) }) { (s: Result<Vardiya?, VeriHatasi>) in
            if case .success(.some) = s { return true }
            return false
        }
        XCTAssertEqual(acik, .success(Vardiya(id: "v1", baslangic: bas)))
        let sube = await bekle("şube", { self.arka.subeyiDinle(subeId: "sube1", $0) }) { (_: Sube) in true }
        XCTAssertEqual(sube, Sube(ad: "Merkez", konumKontrolu: false))
    }

    // MARK: Vardiya, mola, duyuru

    private func acikVardiya(_ uid: String, _ ad: String = "vardiya", _ kosul: @escaping (Vardiya) -> Bool = { _ in true }) async throws -> Vardiya {
        let s = await bekle(ad, { self.arka.acikVardiyayiDinle(uid: uid, $0) }) { (s: Result<Vardiya?, VeriHatasi>) in
            if case .success(let v?) = s { return kosul(v) }
            return false
        }
        return try XCTUnwrap(XCTUnwrap(s).get())
    }

    private func molalar(_ vardiyaId: String, _ kosul: @escaping ([Mola]) -> Bool) async throws -> [Mola] {
        let s = await bekle("molalar", { self.arka.molalariDinle(vardiyaId: vardiyaId, $0) }) { (s: Result<[Mola], VeriHatasi>) in
            if case .success(let m) = s { return kosul(m) }
            return false
        }
        return try XCTUnwrap(s).get()
    }

    /// `konumDogrulandi` ek alanı bugünkü create kuralından her personel rolünde geçer; alan istenmediğinde hiç yazılmaz.
    func testVardiyaKonumAlaniylaHerRoldeAcilirVeKapanir() async throws {
        for (rol, deger) in [("garson", true), ("mutfak", false), ("bar", nil), ("komi", false)] as [(String, Bool?)] {
            try await Emulator.kullanici("p-\(rol)", ["ad": "Can", "rol": rol, "branchId": "sube1"])
            let uid = try await gir("p-\(rol)")
            try await arka.vardiyaBaslat(uid: uid, ad: "Can", subeId: "sube1", konumDogrulandi: deger)
            let v = try await acikVardiya(uid)
            XCTAssertEqual(try XCTUnwrap(v.baslangic).timeIntervalSinceNow, 0, accuracy: 60, rol)
            XCTAssertFalse(v.molada)
            var b = try await Emulator.oku("shifts/\(v.id)")
            XCTAssertEqual(b["konumDogrulandi"]?["booleanValue"] as? Bool, deger, rol)
            XCTAssertEqual(b["konumDogrulandi"] == nil, deger == nil, rol)
            XCTAssertEqual(b["durum"]?["stringValue"] as? String, "acik")
            XCTAssertEqual(b["garsonAd"]?["stringValue"] as? String, "Can")
            for alan in ["startAt", "baslangic"] { XCTAssertNotNil(b[alan]?["timestampValue"], alan) }
            for alan in ["endAt", "bitis", "molaBaslangic"] { XCTAssertNotNil(b[alan]?["nullValue"], alan) }

            try await arka.vardiyayiBitir(uid: uid)
            b = try await Emulator.oku("shifts/\(v.id)")
            XCTAssertEqual(b["durum"]?["stringValue"] as? String, "kapali", rol)
            for alan in ["endAt", "bitis"] { XCTAssertNotNil(b[alan]?["timestampValue"], alan) }
            arka.cikisYap()
        }
        let uid = try await gir()
        await reddedilir({ try await self.arka.vardiyaBaslat(uid: "baskasi", ad: "x", subeId: "sube1", konumDogrulandi: true) }, "başkası adına vardiya")
        await reddedilir({ try await self.arka.vardiyaBaslat(uid: uid, ad: "x", subeId: "sube2", konumDogrulandi: true) }, "başka şubede vardiya")
    }

    func testMolayaCikDonVeMoladaykenBitir() async throws {
        let uid = try await gir()
        try await arka.vardiyaBaslat(uid: uid, ad: "Ayşe", subeId: "sube1", konumDogrulandi: nil)
        let v = try await acikVardiya(uid)
        try await arka.molayaCik(vardiyaId: v.id)
        let molada = try await acikVardiya(uid, "molada") { $0.molada }
        XCTAssertNotNil(molada.molaBaslangic)
        let suren = try await molalar(v.id) { $0.count == 1 }
        XCTAssertNotNil(suren[0].baslangic)
        XCTAssertNil(suren[0].bitis)

        try await arka.moladanDon(vardiyaId: v.id)
        let biten = try await molalar(v.id) { $0.first?.bitis != nil }
        XCTAssertEqual(biten.count, 1)
        let m = try await Emulator.oku("shifts/\(v.id)/molalar/\(biten[0].id)")
        for alan in ["sure", "süre"] { XCTAssertTrue((m[alan]?["stringValue"] as? String)?.hasSuffix("saniye") ?? false, alan) }
        for alan in ["endAt", "bitis"] { XCTAssertNotNil(m[alan]?["timestampValue"], alan) }
        let donen = try await acikVardiya(uid, "moladan döndü") { !$0.molada }
        XCTAssertNil(donen.molaBaslangic)

        // Moladayken bitirmek açık molayı da kapatır.
        try await arka.molayaCik(vardiyaId: v.id)
        _ = try await molalar(v.id) { $0.count == 2 }
        try await arka.vardiyayiBitir(uid: uid)
        let s = try await Emulator.oku("shifts/\(v.id)")
        XCTAssertEqual(s["durum"]?["stringValue"] as? String, "kapali")
        XCTAssertEqual(s["molada"]?["booleanValue"] as? Bool, false)
        let hepsi = try await molalar(v.id) { $0.count == 2 }
        XCTAssertFalse(hepsi.contains { $0.bitis == nil })
        await reddedilir({ try await self.arka.molayaCik(vardiyaId: v.id) }, "kapanmış vardiyada mola")
    }

    /// Ekranın yaptığı sıra: dinleyiciler açıkken vardiya başlatılır; mola okuması izin hatasına düşmez.
    func testVardiyaModeliBaslatMolaBitir() async throws {
        let uid = try await gir()
        let m = VardiyaModel(arkaUc: arka, konum: DemoKonum(), profil: Profil(uid: uid, rol: .garson, subeId: "sube1", ad: "Ayşe", kullaniciAdi: "garson1"))
        defer { m.durdur() }
        func oluncaya(_ ad: String, _ kosul: () -> Bool) async throws {
            for _ in 0..<100 where !kosul() { try await Task.sleep(nanoseconds: 100_000_000) }
            XCTAssertTrue(kosul(), "\(ad): \(m.durum) \(m.molalar) \(String(describing: m.serit)) \(m.bildirim ?? "")")
        }
        m.baslat()
        try await oluncaya("kapalı") { m.durum == .kapali }
        await m.vardiyayiBaslat()
        try await oluncaya("açık") { m.acikVardiya?.yazildi == true }
        await m.molaDegistir()
        try await oluncaya("mola sürüyor") { m.molalar.count == 1 && m.acikVardiya?.molada == true }
        XCTAssertNil(m.serit)
        await m.molaDegistir()
        try await oluncaya("mola bitti") { m.molalar.first?.bitis != nil && m.acikVardiya?.molada == false }
        await m.vardiyayiBitir()
        try await oluncaya("bitti") { m.durum == .kapali }
        XCTAssertNil(m.serit)
    }

    func testDuyuruOkunurVeOkunduYazilir() async throws {
        let bas = Date(timeIntervalSince1970: Date().timeIntervalSince1970.rounded(.down) - 600)
        func duyuru(_ id: String, _ ek: [String: Any]) async throws {
            let temel: [String: Any] = ["branchId": "sube1", "senderRole": "mudur", "senderName": "Selin", "senderUid": "m1", "targetType": "branch", "title": id, "message": "m",
                                        "active": true, "createdAt": bas, "readUids": [Any]()]
            try await Emulator.yaz("announcements/\(id)", temel.merging(ek) { $1 })
        }
        try await duyuru("sube", ["createdAt": bas.addingTimeInterval(1)])
        try await duyuru("herkes", ["branchId": "all", "targetType": "all_staff", "senderRole": "admin", "createdAt": bas.addingTimeInterval(2)])
        try await duyuru("bana", ["targetType": "user", "targetUserUid": garsonUid, "createdAt": bas.addingTimeInterval(3)])
        try await duyuru("baskasina", ["targetType": "user", "targetUserUid": "x"])
        try await duyuru("pasif", ["active": false])
        try await duyuru("baskasube", ["branchId": "sube2"])

        let uid = try await gir()
        func liste(_ kosul: @escaping ([Duyuru]) -> Bool) async throws -> [Duyuru] {
            let s = await bekle("duyurular", { self.arka.duyurulariDinle(uid: uid, subeId: "sube1", $0) }) { (s: Result<[Duyuru], VeriHatasi>) in
                if case .success(let d) = s { return kosul(d) }
                return true
            }
            return try XCTUnwrap(s).get()
        }
        let ilk = try await liste { $0.count == 3 }
        XCTAssertEqual(ilk.map(\.id), ["bana", "herkes", "sube"])
        XCTAssertFalse(ilk.contains { $0.okundu(uid) })
        for id in ["sube", "herkes", "bana"] { try await arka.duyuruyuOkunduYap(id: id, uid: uid) }
        let son = try await liste { d in d.count == 3 && d.allSatisfy { $0.okundu(uid) } }
        XCTAssertEqual(son.count, 3)
        let okuma = try await Emulator.oku("announcements/sube/reads/\(uid)")
        XCTAssertEqual(okuma["uid"]?["stringValue"] as? String, uid)
        XCTAssertNotNil(okuma["readAt"]?["timestampValue"])
        await reddedilir({ try await self.arka.duyuruyuOkunduYap(id: "baskasube", uid: uid) }, "başka şubenin duyurusu")
    }

    func testOturumModeliRoluGecersizHesabiAlmazVeBelgeyeYazmaz() async throws {
        let depo = UserDefaults(suiteName: "Emulator-\(UUID().uuidString)")!
        try await Emulator.kullanici("eskirol", ["rol": "Garson", "branchId": "sube1"])
        try await Emulator.kullanici("belgesiz", nil)
        let m = OturumModel(arkaUc: arka, depo: depo)
        for (ad, mesaj) in [("eskirol", OturumModel.rolGecersiz), ("belgesiz", OturumModel.kayitYok)] {
            await m.girisYap(kullaniciAdi: ad, sifre: Emulator.sifre)
            XCTAssertEqual(m.girisHatasi, mesaj)
            XCTAssertNil(arka.oturumUid)
        }
        await m.girisYap(kullaniciAdi: "Garson1", sifre: Emulator.sifre)
        guard case .acik(let p) = m.durum else { return XCTFail("giriş açılmadı: \(m.girisHatasi ?? "")") }
        XCTAssertEqual(p.uid, garsonUid)
        m.cikisYap()
        XCTAssertEqual(m.durum, .cikis)
        let b = try await Emulator.oku("users/\(garsonUid)")
        XCTAssertEqual(b["fcmToken"]?["stringValue"] as? String, "android-anahtari", "Android bildirim anahtarına dokunulmaz")
    }
}
