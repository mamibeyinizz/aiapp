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
        // Pencere geç gelebilir; gelmesi için kısa süre tanınır, geldiyse gidene kadar kapatılır.
        for _ in 0..<12 {
            if oge("login_error_text").exists { return }
            if parolaPenceresiniKapat() {
                for _ in 0..<10 where !parolaPenceresiniKapat() { return }
                return XCTFail("parola penceresi kapanmıyor")
            }
            Thread.sleep(forTimeInterval: 0.4)
        }
    }

    /// Başarılı girişten sonra iOS'un (uygulamanın değil) "Parolayı kaydet?" penceresi gelebilir. Pencere, erişilebilirlik
    /// ağacına ekranda çizilmeden saniyeler önce girer; o sırada yapılan dokunuş boşa gider. Bu yüzden tek deneme yetmez.
    @discardableResult
    private func parolaPenceresiniKapat() -> Bool {
        for p in [app!, XCUIApplication(bundleIdentifier: "com.apple.springboard")] {
            let b = p.buttons["Not Now"].firstMatch
            guard b.exists else { continue }
            if b.isHittable { b.tap() }
            Thread.sleep(forTimeInterval: 1)
            return true
        }
        return false
    }

    /// Öğe var olana ve üstü açık kalana kadar bekler; araya giren parola penceresini kapatır.
    @discardableResult
    func erisilir(_ e: XCUIElement, _ sure: TimeInterval = 25, file: StaticString = #filePath, line: UInt = #line) -> XCUIElement {
        if dokunulabilirBekle(e, sure) { return e }
        XCTFail("erişilemiyor: \(e)", file: file, line: line)
        return e
    }

    /// Süre dolunca yine dokunur: ekran dışında kalan öğeye `tap()` kendisi kaydırır, kaydıramazsa testi kırar.
    func dokun(_ e: XCUIElement) {
        dokunulabilirBekle(e, 10)
        e.tap()
    }

    @discardableResult
    private func dokunulabilirBekle(_ e: XCUIElement, _ sure: TimeInterval) -> Bool {
        let son = Date().addingTimeInterval(sure)
        while Date() < son {
            if !parolaPenceresiniKapat(), e.exists, e.isHittable { return true }
            Thread.sleep(forTimeInterval: 0.3)
        }
        return false
    }

    /// Başlık yalnız var olmakla kalmaz, ekranda görünür (iPad'de sekme çubuğu başlığın yerini alır).
    func baslikGorunur(_ ad: String, file: StaticString = #filePath, line: UInt = #line) {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }
        erisilir(app.navigationBars[ad].staticTexts[ad], file: file, line: line)
    }

    func sekme(_ ad: String) { dokun(app.tabBars.buttons[ad].exists ? app.tabBars.buttons[ad] : app.buttons[ad].firstMatch) }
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
        erisilir(app.buttons["approve_button_c1"])
        XCTAssertTrue(app.staticTexts["Sipariş · 3 ürün"].exists || oge("call_card_c2").label.contains("sipariş, 3 ürün"))
        goruntu("03-garson-cagrilar")

        dokun(app.buttons["approve_button_c1"])
        // Şerit 4 sn sonra kaybolur: metin ayrı adımda okunursa yavaş makinede kaçar, tek sorguda aranır.
        let serit = app.descendants(matching: .any)
            .matching(NSPredicate(format: "identifier == 'live_approval_banner' AND label CONTAINS 'Masa 5 Onaylandı'")).firstMatch
        XCTAssertTrue(serit.exists || serit.waitForExistence(timeout: 5), "onay şeridi")
        goruntu("04-garson-onaylandi")
        XCTAssertTrue(oge("live_approval_banner").waitForNonExistence(timeout: 10))
        XCTAssertFalse(app.buttons["approve_button_c1"].exists)

        dokun(app.buttons["cancel_button_c2"])
        let neden = bekle(oge("cancel_reason_input"))
        dokun(app.buttons["confirm_cancel_button"])
        bekle(app.staticTexts["Lütfen iptal nedenini giriniz."])
        neden.typeText("Ürün kalmadı")
        goruntu("05-siparis-iptal")
        dokun(app.buttons["confirm_cancel_button"])
        XCTAssertTrue(app.buttons["cancel_button_c2"].waitForNonExistence(timeout: 10))

        // Kapanan çağrılar 20 sn sonra düşer; kalanlar da onaylanınca liste boşalır.
        dokun(app.buttons["approve_button_c3"])
        dokun(app.buttons["approve_button_c4"])
        bekle(app.staticTexts["Bekleyen çağrı yok"], 40)
        goruntu("06-garson-bos")

        sekme("Profilim")
        erisilir(app.buttons["logout_button"])
        baslikGorunur("Profilim")
        goruntu("07-garson-profil")
        dokun(app.buttons["logout_button"])
        dokun(app.alerts.buttons["Çıkış Yap"])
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
                dokun(app.buttons["hesap_menusu"].firstMatch)
                dokun(app.buttons["Çıkış Yap"].firstMatch)
                dokun(app.alerts.buttons["Çıkış Yap"])
                bekle(app.buttons["login_button"])
            }
        }
    }

    func test5_BuyukYazi() {
        ac(["-demoVeri", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"])
        girisYap("garson", sifre)
        erisilir(app.buttons["approve_button_c1"])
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
        erisilir(app.buttons["approve_button_e1"])
        // Uygulama açıkken gelen çağrı kendiliğinden listeye düşer.
        try await Emulator.yaz("calls/e2", ["branchId": "sube1", "masaNo": "4", "tip": "hesap", "durum": "bekliyor", "createdAt": Date()])
        erisilir(app.buttons["approve_button_e2"])
        goruntu("13-emulator-canli-cagri")
        dokun(app.buttons["approve_button_e1"])
        XCTAssertTrue(app.buttons["approve_button_e1"].waitForNonExistence(timeout: 15))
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
        erisilir(app.buttons["approve_button_e2"])
    }
}
