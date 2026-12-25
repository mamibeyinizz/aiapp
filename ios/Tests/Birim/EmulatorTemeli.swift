import XCTest
@testable import QRServis

/// Emülatörlü testlerin ortak kısmı: temiz veri, kapalı oturum, kurulmuş bağlantı.
@MainActor
class EmulatorTemeli: XCTestCase {
    /// Firebase süreç başına bir kez yapılandırılır.
    static let ortakArka = FirebaseArkaUc(emulator: true)
    var arka: FirebaseArkaUc { Self.ortakArka }

    override func setUp() async throws {
        try await Emulator.hazirla()
        await MainActor.run { Self.ortakArka.cikisYap() }
        try await Self.baglantiyiBekle()
    }

    private static var bagli = false

    /// SDK ilk bağlantıyı 10 sn'de kuramazsa okuma `.ag` döner. Sunucudan gelen herhangi bir yanıt (oturumsuz okumada `.izin`)
    /// bağlantının kurulduğunu gösterir; testler ancak ondan sonra başlar.
    private static func baglantiyiBekle() async throws {
        guard !bagli else { return }
        let son = Date().addingTimeInterval(90)
        while !bagli {
            do { _ = try await ortakArka.kullaniciKaydi(uid: "yok"); bagli = true } catch VeriHatasi.izin { bagli = true } catch {
                if Date() > son { throw error }
                try await Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
    }

    func gir(_ ad: String = "garson1") async throws -> String {
        try await arka.girisYap(eposta: "\(ad)@qrservis.local", sifre: Emulator.sifre)
    }

    /// Dinleyicinin `kosul`u sağlayan ilk sonucunu bekler.
    func bekle<T>(_ ad: String, _ dinle: (@escaping @MainActor (T) -> Void) -> DinlemeyiBitir, _ kosul: @escaping (T) -> Bool) async -> T? {
        let b = expectation(description: ad)
        b.assertForOverFulfill = false
        var sonuc: T?
        let bitir = dinle { v in
            if sonuc == nil, kosul(v) { sonuc = v; b.fulfill() }
        }
        await fulfillment(of: [b], timeout: 15)
        bitir()
        return sonuc
    }

    func cagriSonucu(_ sube: String) async -> Result<CagriAnlik, VeriHatasi>? {
        await bekle("çağrılar \(sube)", { self.arka.cagrilariDinle(subeId: sube, baslangic: CagriDurumu.canliPencereBaslangici(Date()), $0) }) { (s: Result<CagriAnlik, VeriHatasi>) in
            if case .success(let a) = s { return !a.onbellekten }
            return true
        }
    }

    func reddedilir(_ islem: () async throws -> Void, _ mesaj: String) async {
        do { try await islem(); XCTFail("kabul edildi: \(mesaj)") } catch { XCTAssertEqual(error as? VeriHatasi, .izin, mesaj) }
    }
}
