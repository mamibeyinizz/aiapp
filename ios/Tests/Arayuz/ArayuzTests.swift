import XCTest

/// Ekran akışları ve ekran görüntüleri. Görüntüler test eklerine yazılır; CI bunları artifact olarak dışa aktarır.
@MainActor
class EkranTesti: XCTestCase {
    var app: XCUIApplication!

    override func setUp() { continueAfterFailure = false }

    func ac(_ argumanlar: [String]) {
        app = XCUIApplication()
        app.launchArguments = ["-temizOturum"] + argumanlar
        app.launch()
    }

    func goruntu(_ ad: String) {
        let e = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        e.name = "\(UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone")-\(ad)"
        e.lifetime = .keepAlways
        add(e)
    }

    func oge(_ kimlik: String) -> XCUIElement { app.descendants(matching: .any)[kimlik].firstMatch }

    @discardableResult
    func bekle(_ e: XCUIElement, _ sure: TimeInterval = 15, file: StaticString = #filePath, line: UInt = #line) -> XCUIElement {
        XCTAssertTrue(e.waitForExistence(timeout: sure), "bulunamadı: \(e)", file: file, line: line)
        return e
    }

    func girisYap(_ ad: String, _ sifre: String) {
        let k = bekle(app.textFields["username_input"])
        k.tap()
        k.typeText(ad)
        let s = app.secureTextFields["password_input"]
        s.tap()
        s.typeText(sifre)
        app.buttons["login_button"].tap()
        parolaKaydetmeyiKapat()
    }

    /// Başarılı girişten sonra iOS'un "Parolayı kaydet?" penceresi (uygulamanın değil) ekranı örtebilir.
    private func parolaKaydetmeyiKapat() {
        let sistem = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<8 {
            for p in [app!, sistem] {
                for ad in ["Not Now", "Şimdi Değil"] where p.buttons[ad].firstMatch.exists {
                    p.buttons[ad].firstMatch.tap()
                    return
                }
            }
            if oge("login_error_text").exists { return }
            Thread.sleep(forTimeInterval: 0.4)
        }
    }

    /// Başlık yalnız var olmakla kalmaz, ekranda görünür (iPad'de sekme çubuğu başlığın yerini alır).
    func baslikGorunur(_ ad: String, file: StaticString = #filePath, line: UInt = #line) {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }
        let b = bekle(app.navigationBars[ad].staticTexts[ad], file: file, line: line)
        XCTAssertTrue(b.isHittable, "başlık görünmüyor: \(ad)", file: file, line: line)
    }

    func sekme(_ ad: String) { bekle(app.tabBars.buttons[ad].exists ? app.tabBars.buttons[ad] : app.buttons[ad].firstMatch).tap() }
}

/// Bellek içi demo veriyle; ağ yok.
final class DemoEkranTests: EkranTesti {
    private let sifre = "demo1234"

    func test1_GirisEkrani() {
        ac(["-demoVeri"])
        bekle(app.buttons["login_button"])
        XCTAssertTrue(app.staticTexts["Operasyon Yönetimi"].exists)
        XCTAssertFalse(app.textFields["business_code_input"].exists, "işletme kodu bayrağı kapalı")
        goruntu("01-giris")
        girisYap("garson", "yanlis")
        XCTAssertEqual(bekle(oge("login_error_text")).label, "Kullanıcı adı veya şifre hatalı")
        goruntu("02-giris-hata")
    }

    func test2_GarsonCagriOnaylar() {
        ac(["-demoVeri"])
        girisYap("garson", sifre)
        bekle(oge("shift_card_open"))
        bekle(app.buttons["approve_button_c4"])
        XCTAssertTrue(app.staticTexts["Sipariş · 3 ürün"].exists || oge("call_card_c2").label.contains("sipariş, 3 ürün"))
        goruntu("03-garson-cagrilar")

        app.buttons["approve_button_c1"].tap()
        XCTAssertTrue(bekle(oge("live_approval_banner")).label.contains("Masa 5 Onaylandı"))
        goruntu("04-garson-onaylandi")
        XCTAssertTrue(oge("live_approval_banner").waitForNonExistence(timeout: 10))
        XCTAssertFalse(app.buttons["approve_button_c1"].exists)

        app.buttons["cancel_button_c2"].tap()
        let neden = bekle(oge("cancel_reason_input"))
        app.buttons["confirm_cancel_button"].tap()
        bekle(app.staticTexts["Lütfen iptal nedenini giriniz."])
        neden.typeText("Ürün kalmadı")
        goruntu("05-siparis-iptal")
        app.buttons["confirm_cancel_button"].tap()
        XCTAssertTrue(app.buttons["cancel_button_c2"].waitForNonExistence(timeout: 10))

        // Kapanan çağrılar 20 sn sonra düşer; kalanlar da onaylanınca liste boşalır.
        app.buttons["approve_button_c3"].tap()
        app.buttons["approve_button_c4"].tap()
        bekle(app.staticTexts["Bekleyen çağrı yok"], 40)
        goruntu("06-garson-bos")

        sekme("Profilim")
        bekle(app.buttons["logout_button"])
        baslikGorunur("Profilim")
        goruntu("07-garson-profil")
        app.buttons["logout_button"].tap()
        bekle(app.alerts.buttons["Çıkış Yap"]).tap()
        bekle(app.buttons["login_button"])
    }

    func test3_VardiyaKapaliykenCagrilarGizli() {
        ac(["-demoVeri"])
        girisYap("garson.kapali", sifre)
        bekle(oge("shift_card_closed"))
        baslikGorunur("Çağrılar")
        XCTAssertFalse(app.buttons["approve_button_c1"].exists)
        goruntu("08-garson-vardiya-kapali")
    }

    func test4_RolAnaEkranlari() {
        for (ad, baslik, no) in [("mudur", "Çağrılar", "09"), ("admin", "Şubeler", "10"), ("mutfak", "Mutfak", "11")] {
            ac(["-demoVeri"])
            girisYap(ad, sifre)
            baslikGorunur(baslik)
            bekle(app.staticTexts["Yakında"])
            goruntu("\(no)-\(ad)")
            if ad == "mudur" {
                sekme("Ekip")
                bekle(app.navigationBars["Ekip"])
                app.buttons["hesap_menusu"].firstMatch.tap()
                bekle(app.buttons["Çıkış Yap"].firstMatch).tap()
                bekle(app.alerts.buttons["Çıkış Yap"]).tap()
                bekle(app.buttons["login_button"])
            }
        }
    }

    func test5_BuyukYazi() {
        ac(["-demoVeri", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"])
        girisYap("garson", sifre)
        bekle(app.buttons["approve_button_c1"])
        goruntu("12-garson-buyuk-yazi")
    }
}

/// Uçtan uca: gerçek Firebase SDK'sı, emülatör, depodaki firestore.rules.
final class EmulatorAkisTests: EkranTesti {
    func testGarsonGirerCagriyiOnaylarSunucuyaYazilir() async throws {
        try await Emulator.hazirla()
        let uid = try await Emulator.kullanici("garson1", ["ad": "Mehmet", "kullaniciAdi": "garson1", "rol": "garson", "branchId": "sube1"])
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez"])
        try await Emulator.yaz("shifts/v1", ["garsonUid": uid, "branchId": "sube1", "durum": "acik", "baslangic": Date().addingTimeInterval(-600), "molada": false])
        try await Emulator.yaz("calls/e1", ["branchId": "sube1", "masaNo": "9", "tip": "garson", "durum": "bekliyor", "createdAt": Date().addingTimeInterval(-70)])

        ac(["-emulator"])
        girisYap("garson1", Emulator.sifre)
        bekle(app.buttons["approve_button_e1"], 30)
        // Uygulama açıkken gelen çağrı kendiliğinden listeye düşer.
        try await Emulator.yaz("calls/e2", ["branchId": "sube1", "masaNo": "4", "tip": "hesap", "durum": "bekliyor", "createdAt": Date()])
        bekle(app.buttons["approve_button_e2"])
        goruntu("13-emulator-canli-cagri")
        app.buttons["approve_button_e1"].tap()
        bekle(oge("live_approval_banner"))
        var belge = try await Emulator.oku("calls/e1")
        for _ in 0..<20 where belge["durum"]?["stringValue"] as? String != "onaylandi" {
            try await Task.sleep(nanoseconds: 500_000_000)
            belge = try await Emulator.oku("calls/e1")
        }
        XCTAssertEqual(belge["durum"]?["stringValue"] as? String, "onaylandi")
        XCTAssertEqual(belge["onaylayanUid"]?["stringValue"] as? String, uid)

        // Oturum, uygulama kapanıp açılınca korunur (gerçek anahtar zinciri).
        app.terminate()
        app.launchArguments = ["-emulator"]
        app.launch()
        bekle(app.buttons["approve_button_e2"], 30)
    }
}
