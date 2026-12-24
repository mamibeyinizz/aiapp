import XCTest
@testable import QRServis

final class GecmisTests: XCTestCase {
    private var takvim: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "Europe/Istanbul")!
        return c
    }()

    func testKendiIslemleriSiraliVeBugunSuzgeci() {
        let simdi = takvim.date(from: DateComponents(year: 2026, month: 5, day: 2, hour: 1))!
        func c(_ id: String, _ durum: String, uid: String? = nil, ad: String = "", iptalEden: String = "", dk: Double) -> Cagri {
            var c = Cagri(id: id, masaNo: "1", tip: "garson", durum: durum, olusturma: simdi.addingTimeInterval(-dk * 60 - 60))
            c.onaylayanUid = uid ?? ""
            c.onaylayanAd = ad
            c.iptalEdenAd = iptalEden
            if durum == "iptal" { c.iptalZamani = simdi.addingTimeInterval(-dk * 60) } else { c.onaylanma = simdi.addingTimeInterval(-dk * 60) }
            return c
        }
        let hepsi = [
            c("dun", "onaylandi", uid: "u1", dk: 90), c("bugun", "onaylandi", uid: "u1", dk: 30), c("iptal", "iptal", iptalEden: "Ayşe", dk: 10),
            c("adla", "onaylandi", ad: "Ayşe", dk: 20), c("baskasi", "onaylandi", uid: "u2", ad: "Ali", dk: 5),
            Cagri(id: "bekleyen", masaNo: "1", tip: "garson", durum: "bekliyor", onaylayanUid: "u1", olusturma: simdi),
        ]
        func ids(_ bugun: Bool, _ ad: String = "Ayşe") -> [String] {
            IslemGecmisi.benim(hepsi, uid: "u1", ad: ad, yalnizBugun: bugun, simdi: simdi, takvim: takvim).map(\.id)
        }
        XCTAssertEqual(ids(false), ["iptal", "adla", "bugun", "dun"])
        XCTAssertEqual(ids(true), ["iptal", "adla", "bugun"], "gece yarısından önceki işlem bugün değildir")
        XCTAssertEqual(ids(false, ""), ["bugun", "dun"], "boş ad kimseyle eşleşmez")
    }

    func testOdemeEtiketi() {
        func e(_ v: String, _ tip: String = "hesap") -> String? { IslemGecmisi.odemeSatiri(Cagri(id: "1", masaNo: "1", tip: tip, durum: "onaylandi", odemeYontemi: v)) }
        for v in ["nakit", " Nakit ", "cash"] { XCTAssertEqual(e(v), "Ödeme: Nakit", v) }
        for v in ["kart", "Kredi Kartı", "banka karti", "card", "pos"] { XCTAssertEqual(e(v), "Ödeme: Kart", v) }
        XCTAssertEqual(e("havale"), "Ödeme: Diğer")
        XCTAssertNil(e("  "))
        XCTAssertNil(e("nakit", "garson"))
        XCTAssertEqual(Cagri(id: "1", veri: ["odemeYontemi": "nakit"]).odemeYontemi, "nakit")
    }

    func testGoreliZaman() {
        let t = takvim.date(from: DateComponents(year: 2026, month: 1, day: 1, hour: 21, minute: 40))!
        func m(_ dk: Double) -> String { GoreliZaman.metin(t.addingTimeInterval(-dk * 60), simdi: t, takvim: takvim) }
        XCTAssertEqual([-5, 0.9, 1, 59, 60, 200].map(m), ["şimdi", "şimdi", "1 dk önce", "59 dk önce", "1 sa önce", "3 sa önce"])
        XCTAssertEqual(m(24 * 60), "dün 21:40", "yıl sınırı")
        XCTAssertEqual(m(48 * 60), "30.12 21:40")
    }
}

final class DuyuruTests: XCTestCase {
    func testHedefSuzgeciTekrarVeSira() {
        func d(_ id: String, _ tip: String, sube: String = "s1", uid: String = "", sn: Double) -> Duyuru {
            Duyuru(id: id, subeId: sube, hedefTipi: tip, hedefUid: uid, olusturma: Date(timeIntervalSince1970: sn))
        }
        let subeden = [d("sube", "branch", sn: 1), d("herkes", "all_staff", sube: "all", sn: 5), d("baskasina", "user", uid: "u2", sn: 9), d("bana", "user", uid: "u1", sn: 3)]
        let banaOlan = [d("bana", "user", uid: "u1", sn: 3), d("baskaSubedenBana", "user", sube: "s2", uid: "u1", sn: 4)]
        XCTAssertEqual(Duyuru.birlestir([subeden, banaOlan], uid: "u1", subeId: "s1").map(\.id), ["herkes", "baskaSubedenBana", "bana", "sube"])
        XCTAssertFalse(d("x", "branch", sube: "s2", sn: 0).bana(uid: "u1", subeId: "s1"))
    }

    func testKaynakVeOkuma() {
        XCTAssertEqual(Duyuru(id: "1", gonderenRol: "admin").kaynak, "Yönetim")
        XCTAssertEqual(Duyuru(id: "1", subeId: "all", gonderenRol: "mudur").kaynak, "Müdür")
        XCTAssertEqual(Duyuru(id: "1", hedefTipi: "all_staff").gonderen, "Yönetim (Admin)")
        XCTAssertEqual(Duyuru(id: "1").gonderen, "Şube Müdürü")
        let zaman = Date(timeIntervalSince1970: 7)
        let o = Duyuru(id: "1", veri: ["branchId": "s1", "title": "B", "message": "M", "createdAt": zaman, "readUids": ["u1", 3] as [Any], "targetUserId": "u9", "senderName": NSNull()])
        XCTAssertEqual(o, Duyuru(id: "1", subeId: "s1", hedefSubeId: "s1", hedefUid: "u9", baslik: "B", metin: "M", olusturma: zaman, okuyanlar: ["u1"]))
        XCTAssertEqual([0, 9, 10].map(Duyuru.rozet), ["0", "9", "9+"])
        XCTAssertEqual(Duyuru.zilAciklamasi(3), "Duyurular, 3 okunmamış")
    }
}

@MainActor
final class DuyurularModelTests: XCTestCase {
    func testAcincaOkunduOlur() async {
        let arka = DemoArkaUc()
        let m = DuyurularModel(arkaUc: arka, profil: Profil(uid: "garson", rol: .garson, subeId: "demo-sube", ad: "", kullaniciAdi: "garson"))
        m.baslat()
        XCTAssertEqual(m.duyurular.map(\.id), ["d1", "d2", "d3"])
        XCTAssertEqual(m.okunmamis, 2)
        arka.yazmaHatasi = .ag
        await m.okunduYap(m.duyurular[0])
        XCTAssertEqual(m.okunmamis, 2, "yazılamadıysa okunmamış kalır")
        arka.yazmaHatasi = nil
        await m.okunduYap(m.duyurular[0])
        XCTAssertEqual(m.okunmamis, 1)
        let n = arka.yazmaSayisi
        await m.okunduYap(m.duyurular[0])
        XCTAssertEqual(arka.yazmaSayisi, n, "okunmuş duyuru yeniden yazılmaz")
    }
}
