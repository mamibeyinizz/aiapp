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
}
