import XCTest
@testable import QRServis

/// "Hesabımı Sil" gerçek Firebase SDK'sı ve depodaki firestore.rules ile (emülatörde).
@MainActor
final class EmulatorHesapSilmeTests: EmulatorTemeli {
    private func personel(_ ad: String, rol: String = "garson") async throws -> String {
        try await Emulator.kullanici(ad, ["ad": ad, "kullaniciAdi": ad, "rol": rol, "branchId": "sube1"])
    }

    private func belgeVar(_ uid: String) async throws -> Bool {
        do { _ = try await Emulator.oku("users/\(uid)"); return true } catch let h as Emulator.IstekHatasi where h.kod == 404 { return false }
    }

    private func girebilir(_ ad: String) async throws -> Bool {
        do { _ = try await gir(ad); return true } catch GirisHatasi.kimlik { return false }
    }

    private func vardiya(_ uid: String, durum: String) async throws {
        try await Emulator.yaz("shifts/v-\(uid)", ["garsonUid": uid, "garsonAd": "Ayşe", "branchId": "sube1", "durum": durum,
                                                   "baslangic": Date().addingTimeInterval(-3600), "molada": false])
    }

    func testGarsonHesabiniSilerGecmisKaydiKalir() async throws {
        let uid = try await personel("garson1")
        try await vardiya(uid, durum: "kapali")
        _ = try await gir("garson1")
        let acik = try await arka.acikVardiyaVar(uid: uid)
        XCTAssertFalse(acik)
        try await arka.sifreyiDogrula(Emulator.sifre)
        try await arka.kullaniciBelgesiniSil(uid: uid)
        let belge = try await belgeVar(uid)
        XCTAssertFalse(belge)
        XCTAssertEqual(arka.oturumUid, uid, "belge silinince giriş oturumu düşmez")
        let kayit = try await arka.kullaniciKaydi(uid: uid)
        XCTAssertEqual(kayit, .yok)
        // "Yeniden dene": belge adımı ikinci kez hata vermez.
        try await arka.kullaniciBelgesiniSil(uid: uid)
        try await arka.girisHesabiniSil(uid: uid)
        XCTAssertNil(arka.oturumUid)
        let girer = try await girebilir("garson1")
        XCTAssertFalse(girer)
        let v = try await Emulator.oku("shifts/v-\(uid)")
        XCTAssertEqual(v["garsonAd"]?["stringValue"] as? String, "Ayşe", "geçmiş vardiya işletmede kalır")
    }

    func testYanlisSifredeHicbirSeySilinmezAcikVardiyaGorulur() async throws {
        let uid = try await personel("garson1")
        try await vardiya(uid, durum: "acik")
        _ = try await gir("garson1")
        let acik = try await arka.acikVardiyaVar(uid: uid)
        XCTAssertTrue(acik)
        do { try await arka.sifreyiDogrula("yanlis-sifre"); XCTFail("yanlış şifre kabul edildi") } catch { XCTAssertEqual(error as? GirisHatasi, .kimlik) }
        XCTAssertEqual(arka.oturumUid, uid, "yanlış şifre oturumu düşürmez")
        let belge = try await belgeVar(uid)
        XCTAssertTrue(belge)
    }

    func testBaskasininBelgesiSilinemez() async throws {
        let digeri = try await personel("garson2")
        let mudur = try await personel("mudur1", rol: "mudur")
        _ = try await personel("garson1")
        _ = try await gir("garson1")
        for uid in [digeri, mudur] {
            await reddedilir({ try await self.arka.kullaniciBelgesiniSil(uid: uid) }, uid)
            let belge = try await belgeVar(uid)
            XCTAssertTrue(belge)
        }
    }

    /// Uygulamanın bütün akışı, cihaz önbelleğinin silinmesi dahil. Sonraki testler yeni Firestore örneğiyle sürer.
    func testMudurUctanUcaSiler() async throws {
        let uid = try await personel("mudur1", rol: "mudur")
        let depo = try XCTUnwrap(UserDefaults(suiteName: "EmulatorHesapSilme-\(UUID().uuidString)"))
        let m = OturumModel(arkaUc: arka, depo: depo)
        await m.girisYap(kullaniciAdi: "mudur1", sifre: Emulator.sifre)
        XCTAssertNil(m.girisHatasi)
        let hata = await m.hesabiSil(sifre: Emulator.sifre)
        XCTAssertNil(hata)
        XCTAssertEqual(m.durum, .cikis)
        XCTAssertEqual(m.girisBilgisi, OturumModel.silindi)
        let belge = try await belgeVar(uid)
        XCTAssertFalse(belge)

        // Yeni örnek emülatör ayarlarını korur ve çalışır.
        Self.bagli = false
        try await Self.baglantiyiBekle()
        let yeni = try await personel("garson1")
        _ = try await gir("garson1")
        let kayit = try await arka.kullaniciKaydi(uid: yeni)
        XCTAssertNotEqual(kayit, .yok)
    }
}
