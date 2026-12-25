import XCTest
@testable import QRServis

/// Müdür ekranlarının modelleri; bellek içi demo veriyle.
@MainActor
final class MudurModelTests: XCTestCase {
    private let mudur = Profil(uid: "mudur", rol: .mudur, subeId: "demo-sube", ad: "Selin Demir", kullaniciAdi: "mudur")
    private let depo = UserDefaults(suiteName: "MudurTests-\(UUID().uuidString)")!

    // MARK: Çağrılar

    func testOnaylananlariGizleYalnizMudurdeVeKalici() async {
        let t = Date()
        var onayli = Cagri(id: "o", masaNo: "1", tip: "garson", durum: "onaylandi", olusturma: t.addingTimeInterval(-60))
        onayli.onaylanma = t.addingTimeInterval(-2)
        let bekleyen = Cagri(id: "b", masaNo: "2", tip: "hesap", durum: "bekliyor", olusturma: t.addingTimeInterval(-50))
        let arka = DemoArkaUc(oturumUid: "mudur", cagrilar: [onayli, bekleyen])
        func model(_ p: Profil) -> CagrilarModel {
            let m = CagrilarModel(arkaUc: arka, profil: p, depo: depo, saat: { t })
            m.baslat()
            return m
        }
        let m = model(mudur)
        XCTAssertEqual(m.satirlar.map(\.id), ["b", "o"], "vardiya olmadan liste dolu")
        m.onaylananlariGizle()
        XCTAssertEqual(m.satirlar.map(\.id), ["b"])
        XCTAssertEqual(m.bildirim, "Onaylanan çağrılar gizlendi.")
        XCTAssertEqual(arka.yazmaSayisi, 0, "sunucuya yazılmaz")
        m.durdur()
        XCTAssertEqual(model(mudur).satirlar.map(\.id), ["b"], "yeniden açılışta gizli kalır")
        var garson = mudur
        garson.rol = .garson
        XCTAssertEqual(model(garson).satirlar.map(\.id), ["b", "o"], "aynı telefondaki garsonu etkilemez")
    }

    func testYonetimSeridiYalnizOkunmamisYonetimDuyurusunuSayar() async throws {
        let arka = DemoArkaUc(oturumUid: "mudur")
        let m = DuyurularModel(arkaUc: arka, profil: mudur)
        m.baslat()
        XCTAssertEqual(m.yonetimden.map(\.id), ["d3"], "müdürlerin duyurusu yönetimden sayılmaz")
        XCTAssertEqual(m.okunmamisYonetim, 1)
        await m.okunduYap(try XCTUnwrap(m.yonetimden.first))
        XCTAssertEqual(m.okunmamisYonetim, 0)
    }
}
