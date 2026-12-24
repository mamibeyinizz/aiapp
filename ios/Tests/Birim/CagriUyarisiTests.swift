import XCTest
@testable import QRServis

/// Android `CallAlertPolicyTest` ile aynı senaryolar.
final class CagriUyarisiTests: XCTestCase {
    private func t(_ sn: Double) -> Date { Date(timeIntervalSince1970: sn) }
    private func c(_ id: String, _ sn: Double, _ uyarilabilir: Bool = true) -> CagriUyarisi.Bekleyen {
        .init(id: id, tip: "garson", ilkGorulme: t(sn), uyarilabilir: uyarilabilir)
    }

    func testSabitlerAndroidIleAyni() throws {
        let k = try DepoDosyasi.metin("app/src/main/java/com/example/utils/CallAlertPolicy.kt")
            + DepoDosyasi.metin("app/src/main/java/com/example/utils/SoundPolicy.kt")
        for (ad, deger) in [("MAX_PLAY_MS", CagriUyarisi.enUzunCalma), ("MIN_GAP_MS", CagriUyarisi.enAzAra), ("REMIND_AFTER_MS", CagriUyarisi.hatirlatma)] {
            let ms = try XCTUnwrap(try k.eslesmeler("const val \(ad)(?:: Long)? = ([0-9_]+)L?").first?.first, ad).replacingOccurrences(of: "_", with: "")
            XCTAssertEqual(Double(ms), deger * 1000, ad)
        }
    }

    func testAyarAnahtarlariVeSecenekleriAndroidIleAyni() throws {
        let k = try DepoDosyasi.metin("app/src/main/java/com/example/utils/SoundSettingsManager.kt")
        XCTAssertEqual(try k.eslesmeler(#"SoundOption\("(\w+)", "([^"]+)""#), Ses.allCases.map { [$0.rawValue, $0.ad] })
        for ad in CagriTipi.allCases.map({ "sound_\($0.rawValue)" }) + ["volume", "vibration", "play_in_silent_mode"] {
            XCTAssertTrue(k.contains("\"\(ad)\""), ad)
        }
    }

    func testTekCagriHemenCalarSonraTekHatirlatma() {
        let k0 = CagriUyarisi.karar(simdi: t(1), bekleyen: [c("a", 1)], durum: .init())
        XCTAssertEqual(k0.calan, ["a"])
        XCTAssertEqual(k0.sonraki, t(31))
        XCTAssertEqual(CagriUyarisi.karar(simdi: t(30.9), bekleyen: [c("a", 1)], durum: k0.durum).calan, [])
        let k1 = CagriUyarisi.karar(simdi: t(31), bekleyen: [c("a", 1)], durum: k0.durum)
        XCTAssertEqual(k1.calan, ["a"])
        XCTAssertNil(k1.sonraki)
        for sn in [36.0, 61, 600] {
            let k = CagriUyarisi.karar(simdi: t(sn), bekleyen: [c("a", 1)], durum: k1.durum)
            XCTAssertEqual(k.calan, [])
            XCTAssertNil(k.sonraki)
        }
    }

    func testOnayHatirlatmayiIptalEder() {
        let k0 = CagriUyarisi.karar(simdi: t(0), bekleyen: [c("a", 0)], durum: .init())
        let k1 = CagriUyarisi.karar(simdi: t(31), bekleyen: [], durum: k0.durum)
        XCTAssertEqual(k1.calan, [])
        XCTAssertNil(k1.sonraki)
        XCTAssertTrue(k1.durum.acilis.isEmpty)
    }

    func testBesSaniyedeUcCagriTekSes() {
        let a = CagriUyarisi.karar(simdi: t(0), bekleyen: [c("a", 0)], durum: .init())
        let b = CagriUyarisi.karar(simdi: t(1), bekleyen: [c("a", 0), c("b", 1)], durum: a.durum)
        let d = CagriUyarisi.karar(simdi: t(2), bekleyen: [c("a", 0), c("b", 1), c("c", 2)], durum: b.durum)
        let sonra = CagriUyarisi.karar(simdi: t(6), bekleyen: [c("a", 0), c("b", 1), c("c", 2)], durum: d.durum)
        XCTAssertEqual([a, b, d, sonra].map(\.calan), [["a"], [], [], []])
        XCTAssertEqual(CagriUyarisi.karar(simdi: t(5), bekleyen: [c("a", 0), c("b", 5)], durum: a.durum).calan, ["b"])
        XCTAssertEqual(CagriUyarisi.karar(simdi: t(0), bekleyen: [c("a", 0), c("b", 0), c("c", 0)], durum: .init()).calan, ["a", "b", "c"])
    }

    func testHatirlatmalarBirlesir() {
        let hepsi = [c("a", 0), c("b", 2), c("c", 4)]
        var d = CagriUyarisi.Durum()
        var calanlar: [[String]] = []
        for sn in [0.0, 2, 4] {
            let k = CagriUyarisi.karar(simdi: t(sn), bekleyen: hepsi.filter { $0.ilkGorulme <= t(sn) }, durum: d)
            d = k.durum
            calanlar.append(k.calan)
        }
        XCTAssertEqual(calanlar, [["a"], [], []])
        for (sn, calan, sonraki) in [(30.0, ["a"], 32.0), (32, [], 34), (34, [], 35), (35, ["b", "c"], nil), (120, [], nil)] as [(Double, [String], Double?)] {
            let k = CagriUyarisi.karar(simdi: t(sn), bekleyen: hepsi, durum: d)
            d = k.durum
            XCTAssertEqual(k.calan, calan, "\(sn)")
            XCTAssertEqual(k.sonraki, sonraki.map(t), "\(sn)")
        }
    }

    func testUyarilamazCagriSessiz() {
        let k = CagriUyarisi.karar(simdi: t(0), bekleyen: [c("eski", 0, false)], durum: .init())
        XCTAssertEqual(k.calan, [])
        XCTAssertNil(k.sonraki)
        XCTAssertEqual(CagriUyarisi.karar(simdi: t(60), bekleyen: [c("eski", 0, false)], durum: k.durum).calan, [])
    }
}

/// Elle ilerleyen saat ve zamanlayıcı.
@MainActor
final class SahteSaat {
    var simdi = Date(timeIntervalSince1970: 0)
    private var isler: [(no: Int, an: Date, is_: @MainActor () -> Void)] = []
    private var sayac = 0

    func zamanla(_ sure: TimeInterval, _ is_: @escaping @MainActor () -> Void) -> @MainActor () -> Void {
        sayac += 1
        let no = sayac
        isler.append((no, simdi.addingTimeInterval(sure), is_))
        return { self.isler.removeAll { $0.no == no } }
    }

    func ilerle(_ sn: Double) {
        let hedef = Date(timeIntervalSince1970: sn)
        while let i = isler.filter({ $0.an <= hedef }).min(by: { $0.an < $1.an }) {
            isler.removeAll { $0.no == i.no }
            simdi = i.an
            i.is_()
        }
        simdi = hedef
    }
}

@MainActor
final class SahteSes: SesCalar {
    var calinan: [Ses] = []
    var anlar: [Double] = []
    var titresim = 0
    var sonDuzey: Int?
    var sonSessizde: Bool?
    var duran: [SesTuru?] = []
    var saat: SahteSaat?

    func cal(_ ses: Ses, duzey: Int, sessizdeCal: Bool, tur: SesTuru) {
        calinan.append(ses)
        (sonDuzey, sonSessizde) = (duzey, sessizdeCal)
        if let saat { anlar.append(saat.simdi.timeIntervalSince1970) }
    }

    func dur(yalniz: SesTuru?) { duran.append(yalniz) }
    func titret() { titresim += 1 }
}

@MainActor
final class CagriSesiTests: XCTestCase {
    private var depo: UserDefaults!
    private let saat = SahteSaat()
    private let ses = SahteSes()

    override func setUp() async throws {
        await MainActor.run {
            depo = UserDefaults(suiteName: "Ses-\(UUID().uuidString)")
            ses.saat = saat
        }
    }

    private func uyarici(_ ayarlar: SesAyarlari? = nil) -> CagriUyarici {
        let u = Uyarilar(calar: ses, ayarlar: ayarlar ?? SesAyarlari(depo: depo))
        return CagriUyarici(saat: { self.saat.simdi }, zamanla: saat.zamanla, cal: { u.uyar(tip: $0) }, bekleyenKalmadi: { u.cagriSesiniDurdur() })
    }

    private func g(_ id: String, _ tip: String = "garson") -> CagriUyarici.Girdi { .init(id: id, tip: tip, uyarilabilir: true) }

    func testHatirlatmaBirKezVeUcCagriBirlesir() {
        let u = uyarici()
        u.guncelle([g("a")])
        saat.ilerle(1); u.guncelle([g("a"), g("b")])
        saat.ilerle(2); u.guncelle([g("a"), g("b"), g("c")])
        XCTAssertEqual(ses.anlar, [0])
        saat.ilerle(200)
        XCTAssertEqual(ses.anlar, [0, 30, 35])
        XCTAssertEqual(ses.titresim, 3)
    }

    func testOnaylanincaSusarVeHatirlatmaz() {
        let u = uyarici()
        u.guncelle([g("a", "hesap")])
        XCTAssertEqual(ses.calinan, [.can])
        saat.ilerle(10)
        u.guncelle([])
        XCTAssertEqual(ses.duran.last, .cagri, "yalnız çağrı sesi durur")
        saat.ilerle(300)
        XCTAssertEqual(ses.anlar, [0])
    }

    func testArkaPlandaSusarDonustePendingBirKezCalar() {
        let u = uyarici()
        u.guncelle([g("a")])
        u.duraklat = true
        saat.ilerle(20)
        u.guncelle([g("a"), g("b", "siparis")])
        saat.ilerle(100)
        XCTAssertEqual(ses.anlar, [0], "arka planda ses yok")
        u.duraklat = false
        XCTAssertEqual(ses.anlar, [0, 100], "a'nın hatırlatması ve b'nin açılışı tek ses")
        saat.ilerle(500)
        XCTAssertEqual(ses.anlar.count, 3, "yalnız b'nin tek hatırlatması")
    }

    func testAyarlarSaklanirVeUygulanir() {
        let a = SesAyarlari(depo: depo)
        XCTAssertEqual(CagriTipi.allCases.map(a.ses), [.zil, .can, .ding])
        XCTAssertEqual(a.duzey, 80)
        XCTAssertTrue(a.titresim && a.sessizdeCal)
        a.sec(.alarm, .garson)
        a.duzey = 35
        a.titresim = false
        a.sessizdeCal = false
        let b = SesAyarlari(depo: depo)
        XCTAssertEqual(b.ses(.garson), .alarm)
        XCTAssertEqual(b.ses(.hesap), .can)
        let u = Uyarilar(calar: ses, ayarlar: b)
        u.uyar(tip: "garson")
        XCTAssertEqual(ses.calinan, [.alarm])
        XCTAssertEqual(ses.sonDuzey, 35)
        XCTAssertEqual(ses.sonSessizde, false)
        XCTAssertEqual(ses.titresim, 0)
    }

    func testSessizVeSifirDuzeyCalmazAmaTitretir() {
        let a = SesAyarlari(depo: depo)
        let u = Uyarilar(calar: ses, ayarlar: a)
        a.sec(.sessiz, .garson)
        u.uyar(tip: "garson")
        a.duzey = 0
        u.uyar(tip: "hesap")
        XCTAssertEqual(ses.calinan, [])
        XCTAssertEqual(ses.titresim, 2)
        a.duzey = 50
        u.uyar(tip: "bilinmeyen")
        XCTAssertEqual(ses.calinan, [], "bilinmeyen tip garson ayarını kullanır")
    }

    // MARK: Çağrı listesi → ses

    func testYalnizCalisirkenGelenYeniCagriCalar() async {
        let bas = saat.simdi
        func c(_ id: String, _ sn: Double) -> Cagri { Cagri(id: id, masaNo: "1", tip: "garson", durum: "bekliyor", olusturma: bas.addingTimeInterval(sn)) }
        let arka = DemoArkaUc(cagrilar: [c("onceki", -60)], simdi: bas)
        let p = Profil(uid: "u1", rol: .garson, subeId: "s", ad: "Ayşe", kullaniciAdi: "ayse")
        let m = CagrilarModel(arkaUc: arka, profil: p, uyarici: uyarici(), saat: { self.saat.simdi })
        m.baslat()
        saat.ilerle(1)
        arka.cagrilar.append(c("vardiyasiz", 1))
        XCTAssertEqual(ses.calinan, [], "vardiya kapalıyken ses yok")
        saat.ilerle(2)
        m.sesiAyarla(acik: true)
        XCTAssertEqual(ses.calinan, [], "vardiya başlamadan önce bekleyenler ses çıkarmaz")
        saat.ilerle(5)
        arka.cagrilar.append(c("yeni", 5))
        XCTAssertEqual(ses.anlar, [5])
        await m.onayla(c("yeni", 5))
        XCTAssertEqual(ses.duran.last, .cagri)
        saat.ilerle(100)
        XCTAssertEqual(ses.anlar, [5], "onaylanan çağrı hatırlatılmaz")
        m.sesiAyarla(acik: false)
        arka.cagrilar.append(c("molada", 100))
        XCTAssertEqual(ses.anlar, [5], "molada ses yok")
    }
}
