import CoreLocation
import XCTest

/// Ekran akışları ve ekran görüntüleri. Görüntüler test eklerine yazılır; CI bunları artifact olarak dışa aktarır.
@MainActor
class EkranTesti: XCTestCase {
    var app: XCUIApplication!
    private var baslikHatalari: [String] = []
    private var dokumYazildi = false

    override func setUp() { continueAfterFailure = false }

    /// Açık kalan uygulama emülatöre bağlı kalır ve sonraki testin veri temizliğini bozar.
    override func tearDown() async throws { await MainActor.run { app?.terminate() } }

    func ac(_ argumanlar: [String]) {
        app = XCUIApplication()
        app.launchArguments = ["-temizOturum"] + argumanlar
        app.launch()
    }

    /// Demo sunucusunda oturumu açık başlar: konusu giriş olmayan testler formu doldurmaz.
    func acikOturum(_ ad: String, _ ek: [String] = []) { ac(["-demoVeri", "-demoOturum", ad] + ek) }

    /// `durgun`: sekme geçişi ya da pencere boyu değişimi sürerken çekilmesin; art arda iki kare aynı olana kadar (en çok 3 sn) beklenir.
    func goruntu(_ ad: String, durgun: Bool = false) {
        var kare = XCUIScreen.main.screenshot()
        let son = Date().addingTimeInterval(3)
        while durgun, Date() < son {
            Thread.sleep(forTimeInterval: 0.2)
            let yeni = XCUIScreen.main.screenshot(), ayni = yeni.pngRepresentation == kare.pngRepresentation
            kare = yeni
            if ayni { break }
        }
        let e = XCTAttachment(screenshot: kare)
        e.name = "\(UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone")-\(ad)"
        e.lifetime = .keepAlways
        add(e)
    }

    func oge(_ kimlik: String) -> XCUIElement { app.descendants(matching: .any)[kimlik].firstMatch }

    /// Öğe zaten varsa `waitForExistence`in yaklaşık 1 sn'lik ilk turu beklenmez; yoksa süre aynıdır.
    @discardableResult
    func bekle(_ e: XCUIElement, _ sure: TimeInterval = 15, file: StaticString = #filePath, line: UInt = #line) -> XCUIElement {
        XCTAssertTrue(e.exists || e.waitForExistence(timeout: sure), "bulunamadı: \(e)", file: file, line: line)
        return e
    }

    func girisYap(_ ad: String, _ sifre: String) {
        let k = bekle(app.textFields["username_input"])
        dokun(k) { self.app.keyboards.firstMatch.exists }
        let odakOkunur = odakta(k)
        k.typeText(ad)
        let s = app.secureTextFields["password_input"]
        dokun(s) { !odakOkunur || self.odakta(s) }
        s.typeText(sifre)
        let giris = app.buttons["login_button"]
        // Tek sorgu: giriş 0,15 sn sürebilir; `exists` ile `isEnabled` arasında düğme kaybolursa özellik okuması testi kırar.
        dokun(giris) { !self.etiketli("login_button", "Giriş Yap").exists || self.oge("login_error_text").exists }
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

    /// Klavye odağı yalnız öğenin dökümünde görünür; döküm biçimi değişirse sonuç hep false olur, `typeText` odağı yine kendisi denetler.
    private func odakta(_ e: XCUIElement) -> Bool { e.debugDescription.contains("Keyboard Focused") }

    /// Başarılı girişten sonra iOS'un (uygulamanın değil) "Parolayı kaydet?" penceresi gelebilir. Pencere, erişilebilirlik
    /// ağacına ekranda çizilmeden saniyeler önce girer; o sırada yapılan dokunuş boşa gider. Bu yüzden tek deneme yetmez.
    @discardableResult
    private func parolaPenceresiniKapat() -> Bool {
        for p in [app!, XCUIApplication(bundleIdentifier: "com.apple.springboard")] {
            let b = p.buttons["Not Now"].firstMatch
            guard b.exists else { continue }
            // Kapanırken yeniden bakılmasın: `exists` ile `isHittable` arasında kaybolan düğme testi kırar.
            if b.isHittable { b.tap(); _ = b.waitForNonExistence(timeout: 3) } else { Thread.sleep(forTimeInterval: 1) }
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

    /// Yavaş makinede dokunuş boşa gidebilir: `oldu` gerçekleşene kadar bekler, olmazsa en fazla 3 kez yeniden dokunur.
    /// Sonucu denetlemek çağıranın işidir; burada olmayan şey sonraki kontrolde testi yine kırar.
    @discardableResult
    func dokun(_ e: XCUIElement, _ oldu: () -> Bool) -> Bool {
        dokun(e)
        for tekrar in 0...3 {
            let son = Date().addingTimeInterval(4)
            repeat {
                if oldu() { return true }
                Thread.sleep(forTimeInterval: 0.3)
            } while Date() < son
            guard tekrar < 3 else { break }
            parolaPenceresiniKapat()
            if !oldu(), e.exists, e.isHittable { e.tap() }
        }
        return false
    }

    func etiketli(_ kimlik: String, _ metin: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "identifier == %@ AND label CONTAINS %@", kimlik, metin)).firstMatch
    }

    /// `kimlik`li öğenin etiketi `metin`i içerene kadar bekler (tek sorgu: geçici öğe iki adım arasında kaybolmasın).
    func etiketBekle(_ kimlik: String, _ metin: String, _ sure: TimeInterval = 10, line: UInt = #line) {
        let e = etiketli(kimlik, metin)
        XCTAssertTrue(e.exists || e.waitForExistence(timeout: sure), "\(kimlik): \(metin)", line: line)
    }

    /// Başlık yalnız var olmakla kalmaz, ekranda görünür (iPad'de sekme çubuğu başlığın yerini alır).
    func baslikGorunur(_ ad: String, file: StaticString = #filePath, line: UInt = #line) {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }
        erisilir(app.navigationBars[ad].staticTexts[ad], file: file, line: line)
    }

    /// Müdür ve admin köklerinin başlığı (`solBaslik`): kimliği ve adıyla aranır, çerçevesi pencerenin içinde ve solda olmalıdır.
    /// Gezinme çubuğunda adla aranmaz: iOS o adı ortadaki 1×1 yer tutucuya da veriyor. Kimlik tek başına da yetmez: öbür sekmelerin
    /// başlığı ağaçta kalabilir. Hata akışı durdurmaz, sonraki görüntüler yine çekilir; testin sonunda `baslikSonucu()` çağrılmalıdır.
    /// `dokum`: çubuğun erişilebilirlik ağacı başarıda da günlüğe yazılır; hatada kendiliğinden, testte bir kez yazılır.
    func baslikSolda(_ ad: String, _ sure: TimeInterval = 8, dokum: Bool = false) {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }
        let e = app.descendants(matching: .any).matching(NSPredicate(format: "identifier == 'sol_baslik' AND label == %@", ad)).firstMatch
        let son = Date().addingTimeInterval(sure)
        var hata: String
        repeat {
            hata = "bulunamadı"
            if !parolaPenceresiniKapat(), e.exists {
                let c = e.frame, pencere = app.windows.firstMatch.frame
                if c.width <= 1 || c.height <= 1 || !pencere.contains(c) {
                    hata = "ekranda değil: \(c), pencere \(pencere)"
                } else if c.minX >= 60 {
                    hata = "solda değil: \(c)"
                } else {
                    if dokum { cubukDokumu(ad) }
                    return
                }
            }
            Thread.sleep(forTimeInterval: 0.3)
        } while Date() < son
        baslikHatalari.append("\(ad) başlığı \(hata)")
        print("BAŞLIK HATASI: \(ad) başlığı \(hata)")  // test daha önce başka yerde kırılırsa da günlükte kalsın
        cubukDokumu(ad)
    }

    private func cubukDokumu(_ ad: String) {
        guard !dokumYazildi else { return }
        dokumYazildi = true
        print("ÇUBUK DÖKÜMÜ (\(ad)):\n\(app.navigationBars.firstMatch.debugDescription)\nÇUBUK DÖKÜMÜ SONU")
    }

    /// Toplanan başlık hatalarını tek seferde bildirir.
    func baslikSonucu(file: StaticString = #filePath, line: UInt = #line) {
        if !baslikHatalari.isEmpty { XCTFail(baslikHatalari.joined(separator: "\n"), file: file, line: line) }
    }

    /// Boş alana odaklanıp yazar; dolu alanda `doldur` kullanılır. Metnin sonundaki satır sonu tek satırlık alanda klavyeyi kapatır.
    func yaz(_ kimlik: String, _ metin: String) {
        let e = bekle(oge(kimlik))
        gorunene(e)
        dokun(e) { self.app.keyboards.firstMatch.exists && self.odakta(e) }
        e.typeText(metin)
    }

    /// Tek satırlık dolu alanı temizleyip `metin`i baştan yazar, değerini denetler, klavyeyi kapatır.
    /// Dolu alana dokununca iOS metnin tamamını seçebiliyor ya da imleci araya koyabiliyor; ikisinde de sonuç aynıdır:
    /// imleç sona alınır, silme tuşu seçimi ya da harfleri tek tek siler (fazlası boş alanda etkisizdir).
    func doldur(_ kimlik: String, _ metin: String, file: StaticString = #filePath, line: UInt = #line) {
        let e = bekle(oge(kimlik), file: file, line: line)
        func deger() -> String { e.value as? String ?? "" }
        gorunene(e)
        dokun(e) { self.app.keyboards.firstMatch.exists && self.odakta(e) }
        for _ in 0..<3 where deger() != metin {
            e.coordinate(withNormalizedOffset: .init(dx: 0.97, dy: 0.5)).tap()
            e.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: deger().count + 2))
            e.typeText(metin)
            for _ in 0..<10 where deger() != metin { Thread.sleep(forTimeInterval: 0.2) }
        }
        XCTAssertEqual(deger(), metin, "\(kimlik) alanının değeri", file: file, line: line)
        e.typeText("\n")
    }

    /// Öğe ekrana gelene kadar sayfayı kaydırır. Alttan sürüklenir: ekranın ortasındaki harita kaydırmayı yutar.
    /// Klavye açıksa onun üstünden başlanır: tuşun üstünden sürüklemek sayfayı kaydırmaz, alana harf yazabilir.
    func gorunene(_ e: XCUIElement) {
        for _ in 0..<4 where !(e.exists && e.isHittable) {
            let klavye = app.keyboards.firstMatch, boy = app.frame.height
            let alt = klavye.exists && klavye.frame.minY > boy * 0.3 ? min(0.85, klavye.frame.minY / boy - 0.04) : 0.85
            app.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: alt))
                .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: max(0.1, alt - 0.4))))
        }
    }

    /// Sekmenin seçildiği, içeriğinin (`hedef`) ekrana gelmesiyle doğrulanır.
    func sekme(_ ad: String, _ hedef: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        let dugme = app.tabBars.buttons[ad].exists ? app.tabBars.buttons[ad] : app.buttons[ad].firstMatch
        XCTAssertTrue(dokun(dugme) { hedef.exists }, "\(ad) sekmesi açılmadı (seçili: \(dugme.isSelected))", file: file, line: line)
    }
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

        dokun(app.buttons["approve_button_c1"]) { !self.app.buttons["approve_button_c1"].exists }
        // Şerit 4 sn sonra kaybolur: metin ayrı adımda okunursa yavaş makinede kaçar, tek sorguda aranır.
        let serit = app.descendants(matching: .any)
            .matching(NSPredicate(format: "identifier == 'live_approval_banner' AND label CONTAINS 'Masa 5 Onaylandı'")).firstMatch
        XCTAssertTrue(serit.exists || serit.waitForExistence(timeout: 5), "onay şeridi")
        goruntu("04-garson-onaylandi")
        XCTAssertTrue(oge("live_approval_banner").waitForNonExistence(timeout: 10))
        XCTAssertFalse(app.buttons["approve_button_c1"].exists)

        dokun(app.buttons["cancel_button_c2"]) { self.oge("cancel_reason_input").exists }
        let neden = bekle(oge("cancel_reason_input"))
        dokun(app.buttons["confirm_cancel_button"]) { self.app.staticTexts["Lütfen iptal nedenini giriniz."].exists }
        bekle(app.staticTexts["Lütfen iptal nedenini giriniz."])
        neden.typeText("Ürün kalmadı")
        goruntu("05-siparis-iptal")
        dokun(app.buttons["confirm_cancel_button"]) { !self.oge("cancel_reason_input").exists }
        XCTAssertTrue(app.buttons["cancel_button_c2"].waitForNonExistence(timeout: 10))

        // Kapanan çağrılar 20 sn sonra düşer; kalanlar da onaylanınca liste boşalır.
        for c in ["approve_button_c3", "approve_button_c4"] { dokun(app.buttons[c]) { !self.app.buttons[c].exists } }
        bekle(app.staticTexts["Bekleyen çağrı yok"], 40)
        goruntu("06-garson-bos")

        sekme("Profilim", app.buttons["logout_button"])
        erisilir(app.buttons["logout_button"])
        baslikGorunur("Profilim")
        goruntu("07-garson-profil")
        dokun(app.buttons["logout_button"]) { self.app.alerts.firstMatch.exists }
        let uyari = app.alerts.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Vardiyanız açık; çıkış vardiyayı bitirmez'")).firstMatch
        bekle(uyari)
        goruntu("14-cikis-uyarisi")
        dokun(app.alerts.buttons["Çıkış Yap"]) { self.app.buttons["login_button"].exists }
        bekle(app.buttons["login_button"])
    }

    func test3_VardiyaKapaliykenCagrilarGizliSonraBaslar() {
        acikOturum("garson.kapali")
        bekle(oge("shift_card_closed"))
        baslikGorunur("Çağrılar")
        XCTAssertFalse(app.buttons["approve_button_c1"].exists)
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Android'")).firstMatch.exists)
        goruntu("08-garson-vardiya-kapali")
        dokun(app.buttons["start_shift_button"]) { self.app.alerts["Konum izni"].exists }
        bekle(app.alerts["Konum izni"])
        goruntu("15-konum-aciklamasi")
        dokun(app.alerts.buttons["Devam"]) { !self.app.alerts["Konum izni"].exists }
        bekle(oge("shift_card_open"))
        bekle(app.buttons["approve_button_c1"])
    }

    func test6_VardiyaMolaBitir() {
        acikOturum("garson.kapali")
        bekle(oge("shift_card_closed"))
        sekme("Vardiyam", oge("vardiya_kapali"))
        bekle(oge("vardiya_kapali"))
        goruntu("16-vardiyam-kapali")
        dokun(app.buttons["start_shift_button_tab"]) { self.app.alerts["Konum izni"].exists }
        dokun(app.alerts.buttons["Devam"]) { !self.app.alerts["Konum izni"].exists }
        etiketBekle("shift_hero_card", "Vardiya Açık — Çalışıyor")
        bekle(app.staticTexts["Bu vardiyada henüz molaya çıkılmadı."])
        dokun(app.buttons["start_break_button_tab"]) { self.app.buttons["end_break_button_tab"].exists }
        etiketBekle("shift_hero_card", "Molada")
        etiketBekle("mola_satiri_0", "Devam ediyor")
        dokun(app.buttons["end_break_button_tab"]) { self.app.alerts["Moladan Dön"].exists }
        bekle(app.alerts["Moladan Dön"])
        goruntu("17-kisa-mola-onayi")
        dokun(app.alerts.buttons["Bitir"]) { !self.app.alerts["Moladan Dön"].exists }
        etiketBekle("mola_satiri_0", "1 dk'dan kısa")
        dokun(app.buttons["end_shift_button_tab"]) { self.app.alerts["Vardiyayı Bitir"].exists }
        bekle(app.alerts["Vardiyayı Bitir"])
        goruntu("18-vardiya-bitir-onayi")
        dokun(app.alerts.buttons["Vardiyayı Bitir"]) { !self.app.alerts["Vardiyayı Bitir"].exists }
        bekle(oge("vardiya_kapali"))
        baslikGorunur("Vardiyam")
    }

    func test7_VardiyamUyarilari() {
        for (ad, metin, no) in [("garson", "Vardiya Açık — Çalışıyor", "19-vardiyam-acik"), ("garson.uzun", VardiyaMetni.uzun, "20-vardiyam-uzun"),
                                ("garson.mola", "uzun mola", "21-vardiyam-uzun-mola")] {
            acikOturum(ad)
            erisilir(oge("shift_card_open"))
            sekme("Vardiyam", oge("shift_hero_card"))
            etiketBekle("shift_hero_card", metin)
            erisilir(app.buttons["end_shift_button_tab"])
            goruntu(no)
        }
    }

    private enum VardiyaMetni { static let uzun = "Vardiya 12 saatten uzun süredir açık" }

    func test8_KonumReddiVeSubeDisi() {
        acikOturum("garson.kapali", ["-demoKonum", "kapali"])
        dokun(app.buttons["start_shift_button"]) { self.app.alerts["Konum izni"].exists }
        bekle(app.alerts["Konum izni"])
        goruntu("22-konum-izni-kapali")
        dokun(app.alerts.buttons["Konumsuz Başlat"]) { !self.app.alerts["Konum izni"].exists }
        bekle(oge("shift_card_open"))

        acikOturum("garson.kapali", ["-demoKonum", "uzak"])
        dokun(app.buttons["start_shift_button"]) { self.app.alerts["Konum izni"].exists }
        dokun(app.alerts.buttons["Devam"]) { !self.app.alerts["Konum izni"].exists }
        etiketBekle("bildirim", "İşyerinde olmadığınız için")
        Thread.sleep(forTimeInterval: 1)  // belirme canlandırması bitsin
        goruntu("23-sube-disinda")
        XCTAssertTrue(oge("shift_card_closed").exists)
    }

    func test9_GecmisDuyuruAyarHakkinda() {
        acikOturum("garson")
        erisilir(oge("announcements_button"))
        XCTAssertEqual(oge("announcements_button").label, "Duyurular, 2 okunmamış")

        sekme("Geçmiş", oge("history_card_g1"))
        etiketBekle("history_card_g1", "Ödeme: Kart")
        XCTAssertFalse(oge("history_card_g4").exists, "başkasının işlemi")
        baslikGorunur("İşlem Geçmişim")
        goruntu("24-gecmis")
        dokun(app.buttons["history_filter_tab_1"]) { self.app.buttons["history_filter_tab_1"].isSelected }
        XCTAssertTrue(app.buttons["history_filter_tab_1"].isSelected)

        sekme("Çağrılar", oge("announcements_button"))
        dokun(oge("announcements_button")) { self.oge("announcement_card_d1").exists }
        erisilir(oge("announcement_card_d1"))
        baslikGorunur("Duyurular")
        goruntu("25-duyurular")
        dokun(oge("announcement_card_d1")) { self.etiketli("duyuru_suzgec_1", "Okunmamış (1)").exists }
        etiketBekle("duyuru_suzgec_1", "Okunmamış (1)")
        dokun(app.buttons["duyuru_suzgec_1"]) { !self.oge("announcement_card_d1").exists }
        XCTAssertTrue(oge("announcement_card_d1").waitForNonExistence(timeout: 5))
        dokun(oge("announcement_card_d2")) { self.app.staticTexts["Okunmamış duyuru yok"].exists }
        bekle(app.staticTexts["Okunmamış duyuru yok"])
        goruntu("26-duyurular-okundu")
        dokun(app.navigationBars.buttons.firstMatch) { self.oge("announcements_button").exists }
        etiketBekle("announcements_button", "Duyurular")
        XCTAssertEqual(oge("announcements_button").label, "Duyurular")

        sekme("Profilim", app.buttons["profile_settings"])
        dokun(app.buttons["profile_settings"]) { self.app.buttons["sound_select_garson"].exists }
        erisilir(app.buttons["sound_select_garson"])
        baslikGorunur("Bildirim ve Ses Ayarları")
        goruntu("27-ayarlar")
        dokun(app.buttons["sound_select_garson"]) { self.app.buttons["sound_garson_sys_alarm"].exists }
        erisilir(app.buttons["sound_garson_sys_alarm"])
        goruntu("28-ayarlar-ses-secimi")
        dokun(app.buttons["sound_garson_sys_alarm"]) { self.etiketli("sound_select_garson", "Alarm").exists }
        etiketBekle("sound_select_garson", "Alarm")
        dokun(app.buttons["test_sound_hesap_button"])
        dokun(app.buttons["test_sample_call_button"])
        XCTAssertEqual(app.switches["silent_mode_switch"].firstMatch.value as? String, "1")
        goruntu("29-ayarlar-alt")
        dokun(app.navigationBars.buttons.firstMatch) { self.app.buttons["profile_about"].exists }

        dokun(app.buttons["profile_about"]) { self.oge("surum").exists }
        etiketBekle("surum", "Versiyon: ")
        goruntu("30-hakkinda")
        dokun(app.buttons["lisanslar"]) { self.app.buttons["lisans_gRPC"].exists }
        bekle(app.buttons["lisans_gRPC"])
        goruntu("31-lisanslar")
        let nanopb = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Petteri Aimonen'")).firstMatch
        dokun(app.buttons["lisans_Nanopb"]) { nanopb.exists }
        bekle(nanopb)
    }

    func test4_RolAnaEkranlari() {
        for (ad, baslik, no) in [("mudur", "Çağrılar", "09"), ("admin", "Şubeler", "10"), ("mutfak", "Mutfak", "11")] {
            ac(["-demoVeri"])
            girisYap(ad, sifre)
            if ad == "mutfak" { baslikGorunur(baslik) } else { baslikSolda(baslik) }
            bekle(["mudur": oge("clear_approved_button"), "admin": oge("branch_card_demo-sube")][ad] ?? app.staticTexts["Yakında"])
            goruntu("\(no)-\(ad)")
            if ad == "mutfak" {
                sekme("Vardiyam", oge("shift_hero_card"))
                erisilir(oge("shift_hero_card"))
                goruntu("32-mutfak-vardiyam")
                sekme("Profilim", app.buttons["profile_announcements"])
                erisilir(app.buttons["profile_announcements"])
            }
            if ad == "mudur" {
                sekme("Ekip", app.navigationBars["Ekip"])
                bekle(app.navigationBars["Ekip"])
                dokun(app.buttons["hesap_menusu"].firstMatch) { self.app.buttons["Çıkış Yap"].firstMatch.exists }
                dokun(app.buttons["Çıkış Yap"].firstMatch) { self.app.alerts.firstMatch.exists }
                dokun(app.alerts.buttons["Çıkış Yap"]) { self.app.buttons["login_button"].exists }
                bekle(app.buttons["login_button"])
            }
        }
        baslikSonucu()
    }

    /// Müdürün bütün ekranları tek akışta; iPad'de de koşar. Harita görselinin yüklenmesine bakmaz.
    func test10_MudurAkisi() {
        acikOturum("mudur", ["-demoKonum", "red"])
        erisilir(oge("clear_approved_button"))
        bekle(app.buttons["approve_button_c1"])
        bekle(oge("management_announcement_banner"))
        baslikSolda("Çağrılar", dokum: true)
        XCTAssertFalse(app.buttons["start_shift_button"].exists, "müdürde vardiya şartı yok")
        goruntu("35-mudur-cagrilar")

        // "Bu Ay": gece yarısından hemen sonra "Bugün" boş olabilir.
        sekme("Geçmiş", app.buttons["gecmis_donem_2"])
        dokun(app.buttons["gecmis_donem_2"]) { self.oge("history_call_card_g1").exists }
        bekle(oge("history_call_card_g1"))
        baslikSolda("Çağrı Geçmişi")
        XCTAssertFalse(oge("history_call_card_c1").exists, "bekleyen çağrı geçmişte olmaz")
        goruntu("36-mudur-gecmis")

        sekme("Ekip", oge("team_member_burak"))
        etiketBekle("team_member_burak", "konum doğrulanmadı")
        baslikSolda("Ekip")
        XCTAssertFalse(oge("team_member_garson").label.contains("konum"))
        goruntu("37-mudur-ekip", durgun: true)
        dokun(app.buttons["add_waiter_fab"]) { self.oge("waiter_name_input").exists }
        dokun(app.buttons["create_waiter_button"]) { self.oge("form_hatasi").exists }
        bekle(oge("form_hatasi"))
        goruntu("38-mudur-garson-ekle", durgun: true)
        dokun(app.buttons["Vazgeç"]) { !self.oge("waiter_name_input").exists }
        dokun(app.buttons["close_shift_can"]) { self.app.buttons["close_shift_confirm"].exists }
        erisilir(app.buttons["close_shift_confirm"])
        goruntu("39-mudur-vardiya-kapat", durgun: true)
        dokun(app.buttons["close_shift_confirm"]) { !self.app.buttons["close_shift_confirm"].exists }
        etiketBekle("team_member_can", "vardiyada değil")
        XCTAssertFalse(app.buttons["close_shift_can"].exists)
        dokun(oge("team_member_garson")) { self.app.buttons["kisi_donem_2"].exists }
        dokun(app.buttons["kisi_donem_2"]) { self.oge("ozet_net").exists }
        bekle(oge("ozet_net"))
        XCTAssertTrue(app.staticTexts["Özet · Bu Ay"].exists)
        goruntu("40-mudur-kisi")
        geri(oge("team_member_garson"))

        menu("Gün Sonu Raporu", app.navigationBars["Gün Sonu Raporu"])
        bekle(app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'report_type_' OR label CONTAINS 'Bu gün için kayıt yok'")).firstMatch)
        goruntu("41-mudur-rapor")
        geri(oge("team_member_garson"))

        menu("Şube Konumu", oge("location_status"))
        goruntu("42-mudur-konum")
        gorunene(app.buttons["use_my_location"])
        dokun(app.buttons["use_my_location"]) { self.oge("location_denied").exists }
        bekle(oge("location_denied"))
        gorunene(oge("manual_coordinates"))
        dokun(oge("manual_coordinates")) { self.oge("lat_input").exists }
        yaz("lat_input", "41,0082\n")
        yaz("lng_input", "28,9784\n")
        gorunene(app.buttons["apply_coordinates"])
        dokun(app.buttons["apply_coordinates"]) { self.etiketli("secilen_konum", "41.00820, 28.97840").exists }
        etiketBekle("secilen_konum", "41.00820, 28.97840")
        gorunene(app.buttons["save_location"])
        goruntu("43-mudur-konum-elle")
        dokun(app.buttons["save_location"]) { self.etiketli("location_status", "41.00820, 28.97840").exists }
        etiketBekle("location_status", "41.00820, 28.97840")
        geri(oge("team_member_garson"))

        dokun(oge("announcements_button")) { self.oge("announcement_card_d3").exists }
        XCTAssertFalse(oge("announcement_card_d1").exists, "kendi duyurusu Yönetim sekmesinde olmaz")
        goruntu("44-mudur-duyurular")
        gonderilenler(2)
        etiketBekle("announcement_reads_d1", "okudu")
        goruntu("45-mudur-gonderilenler")
        dokun(app.buttons["announcement_reads_d1"]) { self.app.buttons["reads_close"].exists }
        goruntu("46-mudur-kim-okudu", durgun: true)
        gorunene(app.buttons["reads_close"])
        dokun(app.buttons["reads_close"]) { !self.app.buttons["reads_close"].exists }
        dokun(app.buttons["deactivate_announcement_d1"]) { self.app.alerts.firstMatch.exists }
        dokun(app.alerts.buttons["Pasifleştir"]) { !self.app.alerts.firstMatch.exists }
        gonderilenler(1)
        dokun(app.buttons["new_announcement_button"]) { self.oge("announcement_title_input").exists }
        // Başlık sonda: satır sonu klavyeyi kapatır, gönder düğmesi görünür kalır.
        yaz("announcement_message_input", "Saat 18:00")
        yaz("announcement_title_input", "Ekip bilgilendirme\n")
        goruntu("47-mudur-yeni-duyuru", durgun: true)
        gorunene(app.buttons["announcement_submit"])
        dokun(app.buttons["announcement_submit"]) { self.app.alerts.firstMatch.exists }
        dokun(app.alerts.buttons["Onayla ve Gönder"]) { !self.oge("announcement_title_input").exists }
        gonderilenler(2)
        bekle(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Ekip bilgilendirme'")).firstMatch)
        baslikSonucu()
    }

    private func geri(_ hedef: XCUIElement) {
        let sistem = app.buttons["BackButton"].firstMatch
        dokun(sistem.exists ? sistem : app.navigationBars.buttons.firstMatch) { hedef.exists }
        bekle(hedef)
    }

    private func menu(_ satir: String, _ hedef: XCUIElement) {
        dokun(app.buttons["hesap_menusu"].firstMatch) { self.app.buttons[satir].firstMatch.exists }
        dokun(app.buttons[satir].firstMatch) { hedef.exists }
        bekle(hedef)
    }

    /// Gönderilenler sekmesine geçer ve sayısını doğrular.
    private func gonderilenler(_ n: Int) {
        let e = app.buttons["Gönderilenler (\(n))"]
        bekle(e)
        dokun(e) { e.isSelected }
        XCTAssertTrue(e.isSelected)
    }

    func test5_BuyukYazi() {
        let buyuk = ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"]
        acikOturum("garson", buyuk)
        erisilir(app.buttons["approve_button_c1"])
        goruntu("12-garson-buyuk-yazi")
        sekme("Vardiyam", oge("shift_hero_card"))
        erisilir(oge("shift_hero_card"))
        goruntu("33-vardiyam-buyuk-yazi")

        acikOturum("mudur", buyuk)
        sekme("Ekip", app.buttons["add_waiter_fab"])
        erisilir(app.buttons["add_waiter_fab"])
        goruntu("48-mudur-ekip-buyuk-yazi", durgun: true)

        acikOturum("admin", buyuk)
        erisilir(oge("branch_card_moda"))
        baslikSolda("Şubeler")
        dokun(oge("branch_card_demo-sube")) { self.oge("user_mudur").exists }
        erisilir(oge("user_menu_mudur"))
        goruntu("62-admin-kullanicilar-buyuk-yazi", durgun: true)
        baslikSonucu()
    }

    // Admin ekranları dört bağımsız test: biri kırılınca öbürleri görüntülerini yine verir. iPad'de yalnız test11 koşar (ci/test.sh).

    /// Ana ekran ve şube ekleme; iPad'de yalnız ana ekran görüntülenir.
    func test11_AdminAkisi() {
        acikOturum("admin")
        etiketBekle("branch_card_demo-sube", "@kadikoy · 6 kullanıcı")
        etiketBekle("branch_card_moda", "Konum girilmemiş")
        etiketBekle("branch_card_pendik", "Pasif")
        baslikSolda("Şubeler", dokum: true)
        goruntu("49-admin-subeler", durgun: true)
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }

        dokun(app.buttons["add_branch_fab"]) { self.oge("branch_name_input").exists }
        yaz("branch_name_input", "Levent\n")
        yaz("branch_slug_input", "kadikoy\n")
        dokun(app.buttons["branch_submit"]) { self.oge("form_hatasi").exists }
        etiketBekle("form_hatasi", "Bu slug (kadikoy)")
        goruntu("50-admin-sube-cakisma", durgun: true)
        doldur("branch_slug_input", "kadikoy2")
        dokun(app.buttons["branch_submit"]) { !self.oge("branch_name_input").exists }
        // Adla değil slug'la aranır: ad alanında klavyenin otomatik düzeltmesi açık, "Levent"i değiştirebilir.
        let levent = app.descendants(matching: .any)
            .matching(NSPredicate(format: "identifier BEGINSWITH 'branch_card_' AND label CONTAINS '@kadikoy2 ' AND label CONTAINS 'Konum girilmemiş'")).firstMatch
        bekle(levent)
        baslikSonucu()
    }

    /// Admin'i Kadıköy şubesinin sayfasında başlatır (Kullanıcılar bölümü açık).
    private func adminSubede() {
        acikOturum("admin")
        dokun(oge("branch_card_demo-sube")) { self.oge("user_garson").exists }
        bekle(oge("user_garson"))
    }

    /// Kullanıcılar: arama, toplu pasif, süzgeç, tek tek aktif, düzenleme ve ekleme pencereleri.
    /// Şubede 6 kullanıcı var, Mehmet baştan pasif: 5'i seçilir, sonra 6'sı pasif olur, biri aktif edilince 5 kalır.
    func test12_AdminKullanicilar() {
        adminSubede()
        goruntu("51-admin-kullanicilar", durgun: true)
        yaz("user_search", "ayse\n")
        XCTAssertTrue(oge("user_can").waitForNonExistence(timeout: 5))
        XCTAssertTrue(oge("user_garson").exists)
        dokun(app.buttons["Aramayı temizle"]) { self.oge("user_can").exists }
        dokun(app.buttons["select_users"]) { self.app.buttons["bulk_deactivate"].exists }
        dokun(app.buttons["select_visible"]) { self.etiketli("bulk_deactivate", "(5)").exists }
        etiketBekle("bulk_deactivate", "(5)")
        goruntu("52-admin-toplu-secim", durgun: true)
        dokun(app.buttons["bulk_deactivate"]) { self.app.alerts.firstMatch.exists }
        bekle(app.alerts.staticTexts.matching(NSPredicate(format: "label BEGINSWITH '5 kullanıcı pasife alınacak'")).firstMatch)
        dokun(app.alerts.buttons["Pasife Al"]) { !self.app.alerts.firstMatch.exists }
        bekle(kullaniciCipi("Pasif (6)"))
        dokun(oge("user_menu_garson")) { self.app.buttons["Aktif Yap"].firstMatch.exists }
        dokun(app.buttons["Aktif Yap"].firstMatch) { self.kullaniciCipi("Pasif (5)").exists }
        bekle(kullaniciCipi("Pasif (5)"))
        dokun(oge("user_menu_mudur")) { self.app.buttons["Düzenle"].firstMatch.exists }
        dokun(app.buttons["Düzenle"].firstMatch) { self.oge("edit_name_input").exists }
        bekle(oge("edit_name_input"))
        goruntu("53-admin-kullanici-duzenle", durgun: true)
        dokun(app.buttons["Vazgeç"]) { !self.oge("edit_name_input").exists }
        dokun(app.buttons["add_user_fab"]) { self.oge("user_name_input").exists }
        dokun(app.buttons["create_user_button"]) { self.oge("form_hatasi").exists }
        bekle(oge("form_hatasi"))
        goruntu("54-admin-kullanici-ekle", durgun: true)
        dokun(app.buttons["Vazgeç"]) { !self.oge("user_name_input").exists }
        XCTAssertFalse(oge("user_name_input").exists)
    }

    /// Personel (müdürün bileşenleri, salt okunur) ve duyurular.
    func test13_AdminPersonelVeDuyurular() {
        adminSubede()
        dokun(app.buttons["Personel"]) { self.oge("team_member_can").exists }
        XCTAssertFalse(app.buttons["close_shift_can"].exists)
        XCTAssertFalse(app.buttons["delete_member_can"].exists)
        goruntu("55-admin-personel", durgun: true)
        dokun(oge("team_member_garson")) { self.app.buttons["kisi_donem_2"].exists }
        dokun(app.buttons["kisi_donem_2"]) { self.oge("ozet_net").exists }
        bekle(oge("ozet_net"))
        geri(oge("team_member_garson"))

        dokun(app.buttons["Duyurular"]) { self.oge("announcement_reads_d1").exists }
        // Müdürün duyurusu: kitlesi şubenin müdür dışındaki 5 kişisi, pasif olan Mehmet sayılmaz.
        etiketBekle("announcement_reads_d1", "/4 okudu")
        goruntu("56-admin-duyurular", durgun: true)
        dokun(app.buttons["new_announcement_button"]) { self.oge("announcement_title_input").exists }
        dokun(app.buttons["Kişi"]) { self.oge("target_garson").exists }
        dokun(oge("target_garson")) { self.oge("target_garson").isSelected }
        XCTAssertTrue(oge("target_garson").isSelected)
        goruntu("57-admin-yeni-duyuru", durgun: true)
        gorunene(app.buttons["Vazgeç"])  // listede 5 aktif kişi var; düğme pencerenin altında kalabilir
        dokun(app.buttons["Vazgeç"]) { !self.oge("announcement_title_input").exists }
        XCTAssertFalse(oge("announcement_title_input").exists)
    }

    /// Şube ayarları, silme, konumsuz şube ve silinen şubenin duyurusu.
    func test14_AdminSubeAyarlari() {
        adminSubede()
        dokun(app.buttons["Şube"]) { self.oge("branch_slug").exists }
        bekle(oge("branch_slug"))
        goruntu("58-admin-sube-ayarlari", durgun: true)
        XCTAssertFalse(oge("api_key").exists, "API anahtarı bölümü iOS'ta yok")
        XCTAssertFalse(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'SAHTE'")).firstMatch.exists, "anahtar erişilebilirlik ağacında")
        XCTAssertFalse(app.debugDescription.contains("SAHTE"), "anahtar öğelerin değerinde")
        gorunene(app.buttons["delete_branch"])
        dokun(app.buttons["delete_branch"]) { self.app.buttons["delete_branch_continue"].exists }
        bekle(app.staticTexts["Şubede 6 kullanıcı var"])
        goruntu("59-admin-sube-sil-uyari", durgun: true)
        dokun(app.buttons["delete_branch_continue"]) { self.oge("delete_branch_name").exists }
        yaz("delete_branch_name", "Kad\n")
        dokun(app.buttons["delete_branch_confirm"]) { self.oge("form_hatasi").exists }
        bekle(oge("form_hatasi"))
        goruntu("60-admin-sube-sil-onay", durgun: true)
        doldur("delete_branch_name", "Kadıköy")
        dokun(app.buttons["delete_branch_confirm"]) { !self.oge("delete_branch_name").exists }
        bekle(oge("branch_card_moda"))
        XCTAssertTrue(oge("branch_card_demo-sube").waitForNonExistence(timeout: 10))

        // Konumsuz şube ayarda da uyarır; konum ekranı müdürünküdür.
        dokun(oge("branch_card_moda")) { self.oge("user_elif").exists }
        dokun(app.buttons["Şube"]) { self.oge("branch_slug").exists }
        bekle(oge("location_missing"))
        goruntu("61-admin-konum-eksik", durgun: true)
        gorunene(app.buttons["open_location"])
        dokun(app.buttons["open_location"]) { self.oge("location_status").exists }
        bekle(oge("location_status"))
        geri(oge("branch_slug"))
        geri(oge("branch_card_moda"))
        // Geçiş sürerken şube sayfasının "Duyurular" bölümü de ağaçta; menü açılmış sanılmasın.
        XCTAssertTrue(oge("branch_slug").waitForNonExistence(timeout: 10))
        menu("Duyurular", oge("announcement_reads_d1"))
        bekle(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Silinmiş şube'")).firstMatch)
    }

    /// Hesabımı Sil: açık vardiya engeli, yanlış şifre, başarılı silme. Tek oturumda; iPad'de koşmaz.
    func test15_HesabimiSil() {
        acikOturum("garson")
        bekle(oge("shift_card_open"))
        let satir = app.buttons["delete_account_button"]
        sekme("Profilim", satir)
        gorunene(satir)
        dokun(satir) { self.oge("silme_engeli").exists }
        etiketBekle("silme_engeli", "Önce vardiyanızı bitirin.")
        XCTAssertFalse(oge("delete_account_password").exists, "vardiya açıkken silme formu")
        goruntu("63-hesap-sil-vardiya-acik", durgun: true)

        sekme("Vardiyam", app.buttons["end_shift_button_tab"])
        dokun(app.buttons["end_shift_button_tab"]) { self.app.alerts["Vardiyayı Bitir"].exists }
        dokun(app.alerts.buttons["Vardiyayı Bitir"]) { !self.app.alerts["Vardiyayı Bitir"].exists }
        bekle(oge("vardiya_kapali"))

        // Sayfa sekmede açık kalır; vardiya bitince engelin yerine form gelir. `durgun`: yazmadan önce geçiş biter.
        sekme("Profilim", oge("delete_account_password"))
        XCTAssertFalse(oge("silme_engeli").exists)
        goruntu("64-hesap-sil-onay", durgun: true)
        yaz("delete_account_password", "yanlis\n")
        let sil = app.buttons["delete_account_confirm"]
        gorunene(sil)
        dokun(sil) { self.oge("delete_account_error").exists }
        etiketBekle("delete_account_error", "Şifre hatalı. Hiçbir şey silinmedi.")
        goruntu("65-hesap-sil-yanlis-sifre", durgun: true)

        // Uygulama yanlış şifreyi temizler: alan boştur, `yaz` yeterli (gizli alanın değeri noktalardır, `doldur` okuyamaz).
        yaz("delete_account_password", sifre + "\n")
        gorunene(sil)
        dokun(sil) { self.app.buttons["login_button"].exists }
        bekle(app.buttons["login_button"])
        etiketBekle("login_info_text", "Hesabınız silindi.")
        goruntu("66-hesap-silindi", durgun: true)
    }

    /// Süzgeç çiplerinin kimliği sırayla verilir ve sıra boş rollere göre kayar; sayısıyla aranır.
    private func kullaniciCipi(_ metin: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'user_filter_' AND label CONTAINS %@", metin)).firstMatch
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
        dokun(app.buttons["approve_button_e1"]) { !self.app.buttons["approve_button_e1"].exists }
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
            dokun(app.buttons["start_shift_button"]) { self.app.alerts["Konum izni"].exists }
            dokun(app.alerts.buttons["Devam"]) { !self.app.alerts["Konum izni"].exists }
            let sistem = XCUIApplication(bundleIdentifier: "com.apple.springboard")
                .buttons.matching(NSPredicate(format: "label BEGINSWITH %@", dugme)).firstMatch
            bekle(sistem)
            for _ in 0..<20 where !sistem.isHittable { try await Task.sleep(nanoseconds: 300_000_000) }
            goruntu("34-ios-konum-penceresi")
            dokun(sistem) { !sistem.exists }
            guard let beklenen else {
                let e = app.descendants(matching: .any).matching(NSPredicate(format: "identifier == 'bildirim' AND label CONTAINS 'İşyerinde olmadığınız'")).firstMatch
                XCTAssertTrue(e.exists || e.waitForExistence(timeout: 30), "şube dışında engellenmedi")
                let acik = try await Emulator.acikVardiya(uid)
                XCTAssertNil(acik)
                continue
            }
            let kart = oge("shift_card_open")
            XCTAssertTrue(kart.exists || kart.waitForExistence(timeout: 30), ad)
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
