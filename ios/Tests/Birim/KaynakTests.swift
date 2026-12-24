import AVFoundation
import XCTest
@testable import QRServis

/// Uygulama paketindeki dosyalar gerçekten var ve açılıyor.
final class KaynakTests: XCTestCase {
    func testSeslerAcilirVeUcSaniyeyiAsmaz() throws {
        for s in Ses.allCases where s != .sessiz {
            let u = try XCTUnwrap(Bundle.main.url(forResource: s.dosya, withExtension: "wav"), s.ad)
            let o = try AVAudioPlayer(contentsOf: u)
            XCTAssertTrue(o.prepareToPlay(), s.ad)
            XCTAssertTrue((1...CagriUyarisi.enUzunCalma).contains(o.duration), "\(s.ad): \(o.duration)")
        }
    }

    func testLisansMetinleriPakette() {
        for l in Lisans.hepsi { XCTAssertGreaterThan(l.paragraflar().count, 2, l.ad) }
    }

    func testKonumAciklamalariBilgiListesinde() {
        let b = Bundle.main.infoDictionary ?? [:]
        XCTAssertEqual(b["NSLocationWhenInUseUsageDescription"] as? String, KonumSorusu.gerekce)
        XCTAssertNotNil((b["NSLocationTemporaryUsageDescriptionDictionary"] as? [String: String])?["Vardiya"])
    }
}
