import XCTest
@testable import QRServis

/// Müdür işlemleri gerçek SDK ve depodaki firestore.rules ile: kendi şubesinde çalışır, başka şubede REDDEDİLİR.
@MainActor
final class EmulatorMudurTests: EmulatorTemeli {
    private var uid = ""

    override func setUp() async throws {
        try await super.setUp()
        try await Emulator.yaz("branches/sube1", ["ad": "Merkez"])
        try await Emulator.yaz("branches/sube2", ["ad": "Diğer"])
        let u = try await Emulator.kullanici("mudur1", ["ad": "Selin", "kullaniciAdi": "mudur1", "rol": "mudur", "branchId": "sube1"])
        _ = try await gir("mudur1")
        await MainActor.run { uid = u }
    }

    func testCagrilarYalnizKendiSubesinde() async throws {
        for (id, sube) in [("m1", "sube1"), ("m2", "sube2")] {
            try await Emulator.yaz("calls/\(id)", ["branchId": sube, "masaNo": "1", "tip": "garson", "durum": "bekliyor", "createdAt": Date().addingTimeInterval(-30)])
        }
        let kendi = await cagriSonucu("sube1")
        XCTAssertEqual(try XCTUnwrap(kendi).get().cagrilar.map(\.id), ["m1"])
        let diger = await cagriSonucu("sube2")
        XCTAssertEqual(diger, .failure(.izin))
        await reddedilir({ try await self.arka.cagriyiOnayla(id: "m2", uid: self.uid, ad: "Selin") }, "başka şubenin çağrısı")
        try await arka.cagriyiOnayla(id: "m1", uid: uid, ad: "Selin")
        let b = try await Emulator.oku("calls/m1")
        XCTAssertEqual(b["onaylayanUid"]?["stringValue"] as? String, uid)
    }

    /// Üç sorgu biçimi de (açık uçlu, üst sınırlı, sayfa sonrası) mevcut indekslerle ve kurallarla çalışır.
    func testGecmisSayfalariVeBaskaSube() async throws {
        let t = Date(timeIntervalSince1970: Date().timeIntervalSince1970.rounded(.down) - 60)
        try await withThrowingTaskGroup(of: Void.self) { g in
            for i in 0..<53 {
                let durum = ["onaylandi", "iptal", "serviste"][i % 3]
                g.addTask {
                    try await Emulator.yaz("calls/h\(i)", ["branchId": "sube1", "masaNo": "1", "tip": "garson", "durum": durum, "createdAt": t.addingTimeInterval(Double(-i))])
                }
            }
            g.addTask { try await Emulator.yaz("calls/bekleyen", ["branchId": "sube1", "masaNo": "1", "tip": "garson", "durum": "bekliyor", "createdAt": t]) }
            try await g.waitForAll()
        }
        let bas = t.addingTimeInterval(-3600)
        let ilk = try await arka.cagriGecmisi(subeId: "sube1", bas: bas, son: nil, devam: nil)
        XCTAssertEqual(ilk.cagrilar.map(\.id), (0..<50).map { "h\($0)" })
        XCTAssertNotNil(ilk.devam)
        let ikinci = try await arka.cagriGecmisi(subeId: "sube1", bas: bas, son: nil, devam: ilk.devam)
        XCTAssertEqual(ikinci.cagrilar.map(\.id), ["h50", "h51", "h52"])
        XCTAssertNil(ikinci.devam)
        let ust = try await arka.cagriGecmisi(subeId: "sube1", bas: t.addingTimeInterval(-2), son: t, devam: nil)
        XCTAssertEqual(ust.cagrilar.map(\.id), ["h1", "h2"], "üst sınır dahil değil")
        await reddedilir({ _ = try await self.arka.cagriGecmisi(subeId: "sube2", bas: bas, son: nil, devam: nil) }, "başka şubenin geçmişi")
    }
}
