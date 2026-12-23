import XCTest
@testable import QRServis

/// Gerçek Firebase iOS SDK'sı + depodaki firestore.rules (emülatörde). Kural değiştirmeden Faz 1'in çalıştığının kanıtı.
@MainActor
final class EmulatorTests: XCTestCase {
    /// Firebase süreç başına bir kez yapılandırılır.
    private static let arka = FirebaseArkaUc(emulator: true)
    private var arka: FirebaseArkaUc { Self.arka }
    private var garsonUid = ""

    override func setUp() async throws {
        try await Emulator.hazirla()
        await MainActor.run { Self.arka.cikisYap() }
        let uid = try await Emulator.kullanici("garson1", ["ad": "Ayşe", "kullaniciAdi": "garson1", "rol": "garson", "branchId": "sube1", "aktif": true, "fcmToken": "android-anahtari"])
        await MainActor.run { garsonUid = uid }
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez", "locationCheckEnabled": false])
        try await cagri("c1", "sube1", ["tip": "hesap", "masaNo": "5"])
        try await cagri("c2", "sube1", ["tip": "siparis", "masaNo": "7", "items": [["urunAdi": "Çay", "adet": 2]] as [Any]])
        try await cagri("eski", "sube1", ["createdAt": Date().addingTimeInterval(-48 * 3600)])
        try await cagri("baska", "sube2", [:])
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
        let konum = await bekle("şube", { self.arka.konumKontrolunuDinle(subeId: "sube1", $0) }) { (_: Bool) in true }
        XCTAssertEqual(konum, false)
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
