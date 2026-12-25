import XCTest
@testable import QRServis

/// Android `LiveCallsTest` beklentilerinin aynısı + görünürlük ve geçiş mantığı.
final class CanliCagrilarTests: XCTestCase {
    private func c(_ id: String, _ durum: String = "bekliyor", _ sn: Double? = nil, masa: String = "", tip: String = "garson") -> Cagri {
        Cagri(id: id, masaNo: masa, tip: tip, durum: durum, olusturma: sn.map { Date(timeIntervalSince1970: $0) })
    }

    private func ozet(_ s: [CanliSatir]) -> [String] {
        s.map {
            switch $0 {
            case .tek(let c): return c.id
            case .grup(let m, let cs): return "G(\(m):\(cs.map(\.id).joined(separator: ",")))"
            }
        }
    }

    private let siparis = Cagri(id: "s", masaNo: "5", tip: "siparis", durum: "bekliyor", urunler: [.init(urunAdi: "a", adet: 2), .init(urunAdi: "b")])

    func testRozet() {
        let beklenen: [(Double, String)] = [
            (-5, "<1 dk"), (0, "<1 dk"), (59.999, "<1 dk"), (60, "1 dk"), (200, "3 dk"), (720, "12 dk"),
            (3599, "59 dk"), (3600, "1 sa"), (3900, "1 sa 5 dk"), (49 * 3600, "2 gün"),
        ]
        for (sn, metin) in beklenen { XCTAssertEqual(CanliCagrilar.rozet(sn), metin) }
    }

    func testTipEtiketi() {
        XCTAssertEqual(CanliCagrilar.tipEtiketi(siparis), "Sipariş · 3 ürün")
        XCTAssertEqual(CanliCagrilar.tipEtiketi(c("x", tip: "siparis")), "Sipariş")
        XCTAssertEqual(CanliCagrilar.tipEtiketi(c("x", tip: "hesap")), "Hesap istiyor")
        XCTAssertEqual(CanliCagrilar.tipEtiketi(c("x", tip: "")), "Garson çağırıyor")
    }

    func testAciliyetSinirlari() {
        let beklenen: [(Double, Aciliyet)] = [(-1, .normal), (59.999, .normal), (60, .dikkat), (179.999, .dikkat), (180, .acil), (3600, .acil)]
        for (sn, a) in beklenen { XCTAssertEqual(Aciliyet(bekleme: sn), a, "\(sn)") }
    }

    func testSiralama() {
        let girdi = [c("yeni", "bekliyor", 300), c("onayli", "onaylandi", 100), c("eski", "bekliyor", 100), c("iptal", "iptal", 50), c("orta", "bekliyor", 200)]
        XCTAssertEqual(CanliCagrilar.sirala(girdi).map(\.id), ["eski", "orta", "yeni", "onayli", "iptal"])
        XCTAssertEqual(CanliCagrilar.sirala([c("bos"), c("onayli", "onaylandi"), c("b", "bekliyor", 10)]).map(\.id), ["b", "bos", "onayli"])
        XCTAssertEqual(CanliCagrilar.sirala([c("a", "bekliyor", 5), c("b", "bekliyor", 5), c("c", "bekliyor", 5)]).map(\.id), ["a", "b", "c"])
    }

    func testGruplama() {
        let sirali = CanliCagrilar.sirala([
            c("a1", "bekliyor", 100, masa: "5"), c("b1", "bekliyor", 150, masa: "7"), c("a2", "bekliyor", 200, masa: " 5 "),
            c("c1", "bekliyor", 250, masa: "9"), c("a3", "onaylandi", 10, masa: "5"),
        ])
        let satirlar = CanliCagrilar.grupla(sirali)
        XCTAssertEqual(ozet(satirlar), ["G(5:a1,a2)", "b1", "c1", "a3"])
        XCTAssertEqual(satirlar.first?.id, "group_5")
        XCTAssertEqual(ozet(CanliCagrilar.grupla([c("x"), c("y"), c("z", masa: "3")])), ["x", "y", "z"])
        XCTAssertEqual(ozet(CanliCagrilar.grupla(CanliCagrilar.sirala([c("n", masa: "4"), c("d", "bekliyor", 5, masa: "4")]))), ["G(4:d,n)"])
    }

    func testTopluOnaySiparisiDisaridaBirakir() {
        let liste = [c("g"), siparis, c("h", tip: "hesap"), c("o", "onaylandi")]
        XCTAssertEqual(CanliCagrilar.topluOnaylanabilir(liste).map(\.id), ["g", "h"])
    }

    func testMasaBasligi() {
        for (girdi, beklenen) in [("5", "Masa 5"), ("masa-31", "Masa 31"), ("Masa Masa: 5", "Masa 5"), ("  ", "Masa"), ("masa", "Masa"), ("Teras 2", "Teras 2"),
                                  // Android MasaBasligiTest (34.0) ile aynı örnekler
                                  ("masa-5", "Masa 5"), ("MASA 7", "Masa 7"), ("3a", "Masa 3a"), ("", "Masa"), ("masa-", "Masa"),
                                  ("bahce-12", "Bahçe 12"), ("teras-3", "Teras 3"), ("ust-kat-4", "Üst Kat 4"), ("vip-1", "VIP 1"),
                                  ("ic-salon-2", "İç Salon 2"), ("masa-bahce-2", "Masa Bahçe 2")] {
            XCTAssertEqual(CanliCagrilar.masaBasligi(girdi), beklenen)
        }
    }

    func testVoiceOverMetinleri() {
        let hesap = c("1", masa: "5", tip: "hesap")
        XCTAssertEqual(CanliCagrilar.kartAciklamasi(hesap, bekleme: 180), "Masa 5, hesap isteği, 3 dakikadır bekliyor, acil")
        XCTAssertEqual(CanliCagrilar.kartAciklamasi(hesap, bekleme: 120), "Masa 5, hesap isteği, 2 dakikadır bekliyor, dikkat")
        XCTAssertEqual(CanliCagrilar.kartAciklamasi(c("1", masa: "5"), bekleme: 10), "Masa 5, garson çağrısı, 1 dakikadan az süredir bekliyor")
        XCTAssertEqual(CanliCagrilar.kartAciklamasi(siparis, bekleme: 60), "Masa 5, sipariş, 3 ürün, 1 dakikadır bekliyor, dikkat")
        XCTAssertEqual(CanliCagrilar.kartAciklamasi(hesap, bekleme: 7200), "Masa 5, hesap isteği, 2 saattir bekliyor, acil")
        XCTAssertEqual(CanliCagrilar.kapananAciklamasi(c("1", "onaylandi", masa: "5", tip: "hesap")), "Masa 5, hesap isteği, onaylandı")
        XCTAssertEqual(CanliCagrilar.kapananAciklamasi(c("1", "iptal", masa: "5", tip: "hesap")), "Masa 5, hesap isteği, iptal edildi")
    }

    func testKapananYirmiSaniyeGorunur() {
        let t0 = Date(timeIntervalSince1970: 10_000)
        var onayli = c("o", "onaylandi", 1)
        onayli.onaylanma = t0
        var iptal = c("i", "iptal", 1)
        iptal.iptalZamani = t0
        let wp = c("w", "hazirlaniyor", 1)  // WordPress onaylandiAt yazmaz → görülme anı
        let bekleyen = c("b", "bekliyor", 1)
        func gorunen(_ sn: Double) -> [String] {
            CanliCagrilar.gorunenler([onayli, iptal, wp, bekleyen], gorulme: ["w": t0], simdi: t0.addingTimeInterval(sn)).map(\.id)
        }
        XCTAssertEqual(gorunen(20.9), ["o", "i", "w", "b"])
        XCTAssertEqual(gorunen(21), ["b"])
        // Müdür "Onaylananları gizle": o ana kadar kapananlar düşer, sonra kapanan ve bekleyen kalır.
        var sonra = c("s", "onaylandi", 1)
        sonra.onaylanma = t0.addingTimeInterval(3)
        XCTAssertEqual(CanliCagrilar.gorunenler([onayli, iptal, wp, bekleyen, sonra], gorulme: ["w": t0], simdi: t0.addingTimeInterval(4), gizleme: t0).map(\.id), ["b", "s"])
    }

    func testGecisler() {
        var g = CagriGecisleri()
        let t = Date(timeIntervalSince1970: 50)
        XCTAssertNil(g.isle([c("1", masa: "5"), c("2", "onaylandi"), c("3")], simdi: t), "ilk yüklemede olay yok")
        XCTAssertTrue(g.gorulme.isEmpty)
        var onayli = c("1", "onaylandi", masa: "5")
        onayli.onaylayanAd = "Ayşe"
        XCTAssertEqual(g.isle([onayli, c("3", "iptal")], simdi: t), .init(masaNo: "5", onaylayanAd: "Ayşe"))
        XCTAssertEqual(Set(g.gorulme.keys), ["1", "3"])
        XCTAssertNil(g.isle([onayli], simdi: t))
        XCTAssertEqual(Set(g.gorulme.keys), ["1"], "listeden çıkanın kaydı tutulmaz")
    }

    func testCanliPencereSaatBasinaYuvarlanir() {
        let simdi = Date(timeIntervalSince1970: 1_000_000)
        let bas = CagriDurumu.canliPencereBaslangici(simdi)
        XCTAssertEqual(bas.timeIntervalSince1970.truncatingRemainder(dividingBy: 3600), 0)
        XCTAssertTrue((24 * 3600..<25 * 3600).contains(simdi.timeIntervalSince(bas)))
    }
}

final class BelgeTests: XCTestCase {
    func testBeklenmedikTiplerCokmez() {
        let c = Cagri(id: "1", veri: [
            "branchId": "s1", "masaNo": NSNumber(value: 12), "tip": "siparis", "durum": "bekliyor",
            "onaylayanUid": NSNumber(value: 7), "onaylayanAd": NSNull(), "createdAt": "bozuk", "onaylandiAt": NSNumber(value: 1),
            "items": [["urunAdi": "Çay", "adet": NSNumber(value: 2), "notOrijinal": "no sugar", "notTr": "şekersiz"], ["adet": "x"], "bozuk"] as [Any],
        ])
        XCTAssertEqual(c.masaNo, "12")
        XCTAssertEqual(c.onaylayanUid, "7")
        XCTAssertEqual(c.onaylayanAd, "")
        XCTAssertNil(c.olusturma)
        XCTAssertNil(c.onaylanma)
        XCTAssertEqual(c.urunler.map(\.adet), [2, 1])
        XCTAssertEqual(c.urunler.first?.gosterilecekNot, "şekersiz")
        XCTAssertTrue(Cagri(id: "2", veri: ["items": "dizi değil"]).urunler.isEmpty)
    }

    func testNotSecimi() {
        XCTAssertEqual(Cagri.Urun(urunAdi: "", notOrijinal: "o", notTr: "t", ceviriHata: true).gosterilecekNot, "o")
        XCTAssertEqual(Cagri.Urun(urunAdi: "", notOrijinal: "o", notTr: "").gosterilecekNot, "o")
        XCTAssertNil(Cagri.Urun(urunAdi: "", notOrijinal: "").gosterilecekNot)
    }

    func testVardiyaZamanAlanlari() {
        let t = Date(timeIntervalSince1970: 1_700_000_000)
        XCTAssertEqual(Vardiya(id: "1", veri: ["baslangic": t]).baslangic, t)
        XCTAssertEqual(Vardiya(id: "1", veri: ["startAt": NSNumber(value: 1_700_000_000)]).baslangic, t)
        XCTAssertEqual(Vardiya(id: "1", veri: ["startAt": NSNumber(value: 1_700_000_000_000)]).baslangic, t)
        XCTAssertNil(Vardiya(id: "1", veri: ["baslangic": "?"]).baslangic)
        XCTAssertTrue(Vardiya(id: "1", veri: ["molada": NSNumber(value: true)]).molada)
    }

    func testVeriHatasiOnceligi() {
        XCTAssertEqual(VeriHatasi(firestoreKodu: 7), .izin)
        XCTAssertEqual(VeriHatasi(firestoreKodu: 14), .ag)
        XCTAssertEqual(VeriHatasi(firestoreKodu: 9), .diger)
        XCTAssertEqual(VeriHatasi.enOnemli([.ag, .diger, .izin]), .izin)
        XCTAssertEqual(VeriHatasi.enOnemli([.ag, .diger]), .diger)
        XCTAssertNil(VeriHatasi.enOnemli([]))
        XCTAssertFalse(VeriHatasi.ag.tekrarDenenebilir)
        XCTAssertTrue(VeriHatasi.diger.tekrarDenenebilir)
    }
}

final class VardiyaSeridiTests: XCTestCase {
    private let bas = Date(timeIntervalSince1970: 1_000_000)

    private func serit(_ sn: Double, mola: Bool = false) -> VardiyaSeridi {
        VardiyaSeridi(Vardiya(id: "1", baslangic: bas, molada: mola, molaBaslangic: mola ? bas : nil), simdi: bas.addingTimeInterval(sn))
    }

    func testMetinler() {
        XCTAssertEqual(serit(30).metin, "Vardiya açık · 0 dk")
        XCTAssertEqual(serit(3 * 3600 + 12 * 60).metin, "Vardiya açık · 3 sa 12 dk")
        XCTAssertEqual(serit(31 * 3600).metin, "Vardiya açık · 30+ saat, bitirin")
        XCTAssertEqual(serit(300, mola: true).metin, "Molada · 5 dk")
        XCTAssertEqual(serit(34 * 60, mola: true).metin, "Molada · 34 dk · uzun mola")
        XCTAssertEqual(serit(31 * 3600, mola: true).metin, "Molada")
        XCTAssertEqual(serit(-60).metin, "Vardiya açık")
        XCTAssertEqual(VardiyaSeridi(Vardiya(id: "1"), simdi: bas).metin, "Vardiya açık")
    }

    func testOnem() {
        XCTAssertEqual(serit(12 * 3600 - 1).onem, .normal)
        XCTAssertEqual(serit(12 * 3600).onem, .uzun)
        XCTAssertEqual(serit(16 * 3600).onem, .cokUzun)
        XCTAssertEqual(serit(31 * 3600).onem, .cokUzun)
        XCTAssertEqual(serit(13 * 3600, mola: true).onem, .normal)
    }
}
