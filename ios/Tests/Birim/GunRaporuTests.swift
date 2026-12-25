import XCTest
@testable import QRServis

/// Android `ManagerFeaturesTest` "Gün sonu raporu" bölümüyle aynı veri ve aynı beklenen sayılar (15 Aralık 2026, İstanbul).
final class GunRaporuTests: XCTestCase {
    private let takvim: Calendar = {
        var t = Calendar(identifier: .gregorian)
        t.timeZone = TimeZone(identifier: "Europe/Istanbul")!
        return t
    }()
    private let sa = 3600.0, dk = 60.0
    private var gun: (bas: Date, son: Date) { GunRaporu.gun(ISO8601DateFormatter().date(from: "2026-12-15T12:00:00+03:00")!, takvim: takvim) }

    private func cagri(_ id: String, _ tip: String, _ olusturma: Date, _ onay: Date? = nil, durum: String? = nil) -> Cagri {
        Cagri(id: id, tip: tip, durum: durum ?? (onay == nil ? "bekliyor" : "onaylandi"), onaylayanUid: onay == nil ? "" : "g1",
              onaylayanAd: onay == nil ? "" : "Ad g1", olusturma: olusturma, onaylanma: onay)
    }

    private func vardiya(_ uid: String, _ ad: String, _ bas: Date, _ son: Date?, duzeltildi: Bool = false, _ molalar: [(Date, Date?)] = []) -> KisiKaydi {
        KisiKaydi(vardiya: Vardiya(id: "v-\(uid)", baslangic: bas, bitis: son, acik: son == nil, garsonUid: uid, garsonAd: ad, duzeltildi: duzeltildi),
                  molalar: molalar.enumerated().map { Mola(id: "\($0.offset)", baslangic: $0.element.0, bitis: $0.element.1) })
    }

    func testGunSiniriYerelGeceYarisi() {
        let g = gun
        XCTAssertEqual(g.son.timeIntervalSince(g.bas), 24 * sa)
        XCTAssertEqual(takvim.dateComponents([.day, .hour], from: g.bas), DateComponents(day: 15, hour: 0))
        XCTAssertEqual(GunRaporu.gun(g.son.addingTimeInterval(-0.001), takvim: takvim).bas, g.bas)
        XCTAssertEqual(GunRaporu.gun(g.son, takvim: takvim).bas, g.son)
        XCTAssertEqual(GunRaporu.vardiyaSorguBasi(g.bas), g.bas.addingTimeInterval(-30 * sa))
    }

    func testBosGun() {
        let r = GunRaporu(cagrilar: [], vardiyalar: [], bas: gun.bas, son: gun.son, simdi: gun.son.addingTimeInterval(sa))
        XCTAssertTrue(r.bos && r.tipler.isEmpty && r.personel.isEmpty)
    }

    func testGeceYarisiKirpma() {
        let (bas, son) = gun
        let sonAn = son.addingTimeInterval(-0.001)
        let r = GunRaporu(cagrilar: [
            cagri("önce", "garson", bas.addingTimeInterval(-0.001), bas.addingTimeInterval(dk)),
            cagri("ilk", "garson", bas, bas.addingTimeInterval(2 * dk)),
            cagri("son", "garson", sonAn, sonAn.addingTimeInterval(3 * dk)),
            cagri("sonra", "garson", son, son.addingTimeInterval(dk)),
        ], vardiyalar: [vardiya("g1", "Ad g1", bas.addingTimeInterval(-2 * sa), bas.addingTimeInterval(3 * sa),
                                [(bas.addingTimeInterval(-sa), bas.addingTimeInterval(sa))])],
        bas: bas, son: son, simdi: son.addingTimeInterval(5 * sa))
        XCTAssertEqual(r.cagriSayisi, 2)
        XCTAssertEqual(r.tipler, [.init(tip: "garson", sayi: 2, onaylanan: 2, iptal: 0, ortalamaMs: 150_000, enUzunMs: 180_000)])
        XCTAssertEqual(r.personel, [.init(uid: "g1", ad: "Ad g1", onay: 2, ortalamaMs: 150_000, vardiyaMs: 10_800_000, molaMs: 3_600_000, duzeltildi: false, acik: false)])
    }

    func testOnaylanmamisVeIptalOrtalamayaGirmez() {
        let (bas, son) = gun
        func an(_ s: Double, _ sn: Double = 0) -> Date { bas.addingTimeInterval(s * sa + sn) }
        let r = GunRaporu(cagrilar: [
            cagri("a", "hesap", an(1), an(1, 30)),
            cagri("b", "hesap", an(2)),
            cagri("c", "siparis", an(3), durum: "iptal"),
            cagri("d", "siparis", an(4), an(4, 4 * dk)),
            cagri("e", "garson", an(5), an(5, -1)),
        ], vardiyalar: [], bas: bas, son: son, simdi: son.addingTimeInterval(sa))
        XCTAssertEqual(r.cagriSayisi, 5)
        XCTAssertEqual(r.tipler, [
            .init(tip: "garson", sayi: 1, onaylanan: 0, iptal: 0, ortalamaMs: nil, enUzunMs: nil),
            .init(tip: "hesap", sayi: 2, onaylanan: 1, iptal: 0, ortalamaMs: 30_000, enUzunMs: 30_000),
            .init(tip: "siparis", sayi: 2, onaylanan: 1, iptal: 1, ortalamaMs: 240_000, enUzunMs: 240_000),
        ])
        XCTAssertEqual(r.tipler.map { GunRaporu.yanitMetni($0.ortalamaMs) }, ["—", "30 sn", "4 dk"])
        XCTAssertEqual(r.personel.map(\.onay), [2])
        XCTAssertEqual(r.personel.map(\.vardiyaMetni), ["Vardiya yok"], "onayı var, o gün vardiya kaydı yok")
    }

    func testDuzeltilmisVeAcikVardiya() {
        let (bas, son) = gun
        func an(_ s: Double) -> Date { bas.addingTimeInterval(s * sa) }
        let r = GunRaporu(cagrilar: [], vardiyalar: [
            vardiya("g2", "Can", an(10), nil),
            vardiya("g1", "Ali", an(1), an(9), duzeltildi: true, [(an(3), an(3.5)), (an(8), nil)]),
            vardiya("g3", "Dün", an(-9), an(0)),  // güne taşmayan vardiya listeye girmez
        ], bas: bas, son: son, simdi: an(20))
        XCTAssertEqual(r.personel, [
            .init(uid: "g1", ad: "Ali", onay: 0, ortalamaMs: nil, vardiyaMs: 28_800_000, molaMs: 5_400_000, duzeltildi: true, acik: false),
            .init(uid: "g2", ad: "Can", onay: 0, ortalamaMs: nil, vardiyaMs: 36_000_000, molaMs: 0, duzeltildi: false, acik: true),
        ])
        XCTAssertEqual(r.personel.map(\.vardiyaMetni), ["Vardiya 8 sa · Mola 1 sa 30 dk", "Vardiya 10 sa · Mola 0 dk"])
        XCTAssertEqual(GunRaporu.sureMetni(90 * 60_000), "1 sa 30 dk")
    }

    /// Firestore damgası mikrosaniyelidir; Android ms'ye aşağı yuvarlar, ortalama da ms'ye kesilir.
    func testMilisaniyeYuvarlama() {
        let (bas, son) = gun
        let r = GunRaporu(cagrilar: [
            cagri("a", "garson", bas.addingTimeInterval(10.123999), bas.addingTimeInterval(11.124)),
            cagri("b", "garson", bas.addingTimeInterval(20), bas.addingTimeInterval(20.002)),
            cagri("c", "yeni", bas, nil), cagri("d", "", bas, nil),
        ], vardiyalar: [], bas: bas, son: son, simdi: son)
        XCTAssertEqual(r.tipler.first?.ortalamaMs, (1001 + 2) / 2)
        XCTAssertEqual(r.tipler.map(\.etiket), ["Garson çağrısı", "Diğer", "yeni"])
    }

    func testGunAdi() {
        let simdi = gun.bas.addingTimeInterval(60)
        func ad(_ gunOnce: Int) -> String { GunRaporu.gunAdi(takvim.date(byAdding: .day, value: -gunOnce, to: gun.bas)!, simdi: simdi, takvim: takvim) }
        XCTAssertEqual([0, 1, 2, 7].map(ad), ["Bugün", "Dün", "Pazar", "Salı"])
    }

    func testUstSinirdaUyari() {
        let (bas, son) = gun
        let c = (0..<GunRaporu.cagriSiniri).map { cagri("\($0)", "garson", bas) }
        XCTAssertTrue(GunRaporu(cagrilar: c, vardiyalar: [], bas: bas, son: son, simdi: son).eksik)
        XCTAssertFalse(GunRaporu(cagrilar: Array(c.dropLast()), vardiyalar: [], bas: bas, son: son, simdi: son).eksik)
    }
}
