import CoreLocation
import XCTest

/// Ekran akışları ve ekran görüntüleri. Görüntüler test eklerine yazılır; CI bunları artifact olarak dışa aktarır.
@MainActor
class EkranTesti: XCTestCase {
    var app: XCUIApplication!

    override func setUp() { continueAfterFailure = false }

    /// Açık kalan uygulama emülatöre bağlı kalır ve sonraki testin veri temizliğini bozar.
    override func tearDown() async throws { await MainActor.run { app?.terminate() } }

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
        XCTAssertEqual(bekle(oge("kapali_uygulama_notu")).label, "Uygulama kapalıyken çağrı bildirimi gelmez.")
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
        let uyari = app.alerts.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Vardiyanız açık; çıkış vardiyayı bitirmez'")).firstMatch
        bekle(uyari)
        goruntu("14-cikis-uyarisi")
        dokun(app.alerts.buttons["Çıkış Yap"])
        bekle(app.buttons["login_button"])
    }

    /// `kimlik`li öğenin etiketi `metin`i içerene kadar bekler (tek sorgu: geçici öğe iki adım arasında kaybolmasın).
    private func etiketBekle(_ kimlik: String, _ metin: String, _ sure: TimeInterval = 10, line: UInt = #line) {
        let e = app.descendants(matching: .any).matching(NSPredicate(format: "identifier == %@ AND label CONTAINS %@", kimlik, metin)).firstMatch
        XCTAssertTrue(e.exists || e.waitForExistence(timeout: sure), "\(kimlik): \(metin)", line: line)
    }

    func test3_VardiyaKapaliykenCagrilarGizliSonraBaslar() {
        ac(["-demoVeri"])
        girisYap("garson.kapali", sifre)
        bekle(oge("shift_card_closed"))
        baslikGorunur("Çağrılar")
        XCTAssertFalse(app.buttons["approve_button_c1"].exists)
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Android'")).firstMatch.exists)
        goruntu("08-garson-vardiya-kapali")
        dokun(app.buttons["start_shift_button"])
        bekle(app.alerts["Konum izni"])
        goruntu("15-konum-aciklamasi")
        dokun(app.alerts.buttons["Devam"])
        bekle(oge("shift_card_open"))
        bekle(app.buttons["approve_button_c1"])
    }

    func test6_VardiyaMolaBitir() {
        ac(["-demoVeri"])
        girisYap("garson.kapali", sifre)
        bekle(oge("shift_card_closed"))
        sekme("Vardiyam")
        bekle(oge("vardiya_kapali"))
        goruntu("16-vardiyam-kapali")
        dokun(app.buttons["start_shift_button_tab"])
        dokun(app.alerts.buttons["Devam"])
        etiketBekle("shift_hero_card", "Vardiya Açık — Çalışıyor")
        bekle(app.staticTexts["Bu vardiyada henüz molaya çıkılmadı."])
        dokun(app.buttons["start_break_button_tab"])
        etiketBekle("shift_hero_card", "Molada")
        etiketBekle("mola_satiri_0", "Devam ediyor")
        dokun(app.buttons["end_break_button_tab"])
        bekle(app.alerts["Moladan Dön"])
        goruntu("17-kisa-mola-onayi")
        dokun(app.alerts.buttons["Bitir"])
        etiketBekle("mola_satiri_0", "1 dk'dan kısa")
        dokun(app.buttons["end_shift_button_tab"])
        bekle(app.alerts["Vardiyayı Bitir"])
        goruntu("18-vardiya-bitir-onayi")
        dokun(app.alerts.buttons["Vardiyayı Bitir"])
        bekle(oge("vardiya_kapali"))
        baslikGorunur("Vardiyam")
    }

    func test7_VardiyamUyarilari() {
        for (ad, metin, no) in [("garson", "Vardiya Açık — Çalışıyor", "19-vardiyam-acik"), ("garson.uzun", VardiyaMetni.uzun, "20-vardiyam-uzun"),
                                ("garson.mola", "uzun mola", "21-vardiyam-uzun-mola")] {
            ac(["-demoVeri"])
            girisYap(ad, sifre)
            erisilir(oge("shift_card_open"))
            sekme("Vardiyam")
            etiketBekle("shift_hero_card", metin)
            erisilir(app.buttons["end_shift_button_tab"])
            goruntu(no)
        }
    }

    private enum VardiyaMetni { static let uzun = "Vardiya 12 saatten uzun süredir açık" }

    func test8_KonumReddiVeSubeDisi() {
        ac(["-demoVeri", "-demoKonum", "kapali"])
        girisYap("garson.kapali", sifre)
        dokun(app.buttons["start_shift_button"])
        bekle(app.alerts["Konum izni"])
        goruntu("22-konum-izni-kapali")
        dokun(app.alerts.buttons["Konumsuz Başlat"])
        bekle(oge("shift_card_open"))

        ac(["-demoVeri", "-demoKonum", "uzak"])
        girisYap("garson.kapali", sifre)
        dokun(app.buttons["start_shift_button"])
        dokun(app.alerts.buttons["Devam"])
        etiketBekle("bildirim", "İşyerinde olmadığınız için")
        Thread.sleep(forTimeInterval: 1)  // belirme canlandırması bitsin
        goruntu("23-sube-disinda")
        XCTAssertTrue(oge("shift_card_closed").exists)
    }

    func test9_GecmisDuyuruAyarHakkinda() {
        ac(["-demoVeri"])
        girisYap("garson", sifre)
        erisilir(oge("announcements_button"))
        XCTAssertEqual(oge("announcements_button").label, "Duyurular, 2 okunmamış")

        sekme("Geçmiş")
        etiketBekle("history_card_g1", "Ödeme: Kart")
        XCTAssertFalse(oge("history_card_g4").exists, "başkasının işlemi")
        baslikGorunur("İşlem Geçmişim")
        goruntu("24-gecmis")
        dokun(app.buttons["history_filter_tab_1"])
        XCTAssertTrue(app.buttons["history_filter_tab_1"].isSelected)

        sekme("Çağrılar")
        dokun(oge("announcements_button"))
        erisilir(oge("announcement_card_d1"))
        baslikGorunur("Duyurular")
        goruntu("25-duyurular")
        dokun(oge("announcement_card_d1"))
        etiketBekle("duyuru_suzgec_1", "Okunmamış (1)")
        dokun(app.buttons["duyuru_suzgec_1"])
        XCTAssertTrue(oge("announcement_card_d1").waitForNonExistence(timeout: 5))
        dokun(oge("announcement_card_d2"))
        bekle(app.staticTexts["Okunmamış duyuru yok"])
        goruntu("26-duyurular-okundu")
        dokun(app.navigationBars.buttons.firstMatch)
        etiketBekle("announcements_button", "Duyurular")
        XCTAssertEqual(oge("announcements_button").label, "Duyurular")

        sekme("Profilim")
        dokun(app.buttons["profile_settings"])
        erisilir(app.buttons["sound_select_garson"])
        baslikGorunur("Bildirim ve Ses Ayarları")
        goruntu("27-ayarlar")
        dokun(app.buttons["sound_select_garson"])
        erisilir(app.buttons["sound_garson_sys_alarm"])
        goruntu("28-ayarlar-ses-secimi")
        dokun(app.buttons["sound_garson_sys_alarm"])
        etiketBekle("sound_select_garson", "Alarm")
        dokun(app.buttons["test_sound_hesap_button"])
        dokun(app.buttons["test_sample_call_button"])
        XCTAssertEqual(app.switches["silent_mode_switch"].firstMatch.value as? String, "1")
        goruntu("29-ayarlar-alt")
        dokun(app.navigationBars.buttons.firstMatch)

        dokun(app.buttons["profile_about"])
        etiketBekle("surum", "Versiyon: ")
        goruntu("30-hakkinda")
        dokun(app.buttons["lisanslar"])
        bekle(app.buttons["lisans_gRPC"])
        goruntu("31-lisanslar")
        dokun(app.buttons["lisans_Nanopb"])
        bekle(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Petteri Aimonen'")).firstMatch)
    }

    func test4_RolAnaEkranlari() {
        for (ad, baslik, no) in [("mudur", "Çağrılar", "09"), ("admin", "Şubeler", "10"), ("mutfak", "Mutfak", "11")] {
            ac(["-demoVeri"])
            girisYap(ad, sifre)
            baslikGorunur(baslik)
            bekle(app.staticTexts["Yakında"])
            goruntu("\(no)-\(ad)")
            if ad == "mutfak" {
                sekme("Vardiyam")
                erisilir(oge("shift_hero_card"))
                goruntu("32-mutfak-vardiyam")
                sekme("Profilim")
                erisilir(app.buttons["profile_announcements"])
            }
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
        sekme("Vardiyam")
        erisilir(oge("shift_hero_card"))
        goruntu("33-vardiyam-buyuk-yazi")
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

    /// Gerçek iOS konum penceresi: ret vardiyayı engellemez, kayda `konumDogrulandi: false` yazılır; izin varsa konum karşılaştırılır.
    func testKonumPenceresiVeVardiyaKaydi() async throws {
        guard #available(iOS 16.4, *) else { throw XCTSkip("konum benzetimi yok") }
        try await Emulator.hazirla()
        for (ad, dugme, enlem, beklenen) in [("reddeden", "Don", 41.0, false), ("subede", "Allow While", 41.0, true), ("uzakta", "Allow While", 41.05, nil)] as [(String, String, Double, Bool?)] {
            let uid = try await Emulator.kullanici(ad, ["ad": ad, "kullaniciAdi": ad, "rol": "garson", "branchId": ad])
            try await Emulator.yaz("branches/\(ad)", ["ad": ad, "locationCheckEnabled": true, "lat": enlem, "lng": 29.0, "radius": 150])
            XCUIDevice.shared.location = XCUILocation(location: CLLocation(coordinate: .init(latitude: 41, longitude: 29), altitude: 0,
                                                                          horizontalAccuracy: 5, verticalAccuracy: 5, timestamp: Date()))
            app = XCUIApplication()
            app.resetAuthorizationStatus(for: .location)
            try await Task.sleep(nanoseconds: 1_000_000_000)
            ac(["-emulator"])
            girisYap(ad, Emulator.sifre)
            dokun(app.buttons["start_shift_button"])
            dokun(app.alerts.buttons["Devam"])
            let sistem = XCUIApplication(bundleIdentifier: "com.apple.springboard")
                .buttons.matching(NSPredicate(format: "label BEGINSWITH %@", dugme)).firstMatch
            bekle(sistem)
            for _ in 0..<20 where !sistem.isHittable { try await Task.sleep(nanoseconds: 300_000_000) }
            goruntu("34-ios-konum-penceresi")
            sistem.tap()
            if !sistem.waitForNonExistence(timeout: 5) { sistem.tap() }
            guard let beklenen else {
                let e = app.descendants(matching: .any).matching(NSPredicate(format: "identifier == 'bildirim' AND label CONTAINS 'İşyerinde olmadığınız'")).firstMatch
                XCTAssertTrue(e.waitForExistence(timeout: 30), "şube dışında engellenmedi")
                let acik = try await Emulator.acikVardiya(uid)
                XCTAssertNil(acik)
                continue
            }
            XCTAssertTrue(oge("shift_card_open").waitForExistence(timeout: 30), ad)
            var kayit = try await Emulator.acikVardiya(uid)
            for _ in 0..<20 where kayit == nil {
                try await Task.sleep(nanoseconds: 500_000_000)
                kayit = try await Emulator.acikVardiya(uid)
            }
            XCTAssertEqual(kayit?["konumDogrulandi"]?["booleanValue"] as? Bool, beklenen, ad)
            XCTAssertFalse(oge("listener_error_banner").exists, "vardiya açılınca izin hatası şeridi")
        }
    }
}
