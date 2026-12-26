import AVFoundation
import XCTest
@testable import QRServis

/// Uygulama paketindeki dosyalar gerçekten var ve açılıyor.
final class KaynakTests: XCTestCase {
    func testSeslerAcilirVeUcSaniyeyiAsmaz() throws {
        for s in Ses.allCases where s != .sessiz {
            let u = try XCTUnwrap(Bundle.main.url(forResource: s.dosya, withExtension: "wav"), s.ad)
            // Oynatıcı yerine dosya okunur: AVAudioPlayer ile bu test Codemagic'te 210 sn sürdü (GitHub'da 2,5 sn).
            let dosya = try AVAudioFile(forReading: u)
            XCTAssertGreaterThan(dosya.length, 0, s.ad)
            let tampon = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: dosya.processingFormat, frameCapacity: AVAudioFrameCount(dosya.length)), s.ad)
            try dosya.read(into: tampon)
            XCTAssertEqual(AVAudioFramePosition(tampon.frameLength), dosya.length, s.ad)
            let sure = Double(dosya.length) / dosya.processingFormat.sampleRate
            XCTAssertTrue((1...CagriUyarisi.enUzunCalma).contains(sure), "\(s.ad): \(sure)")
        }
    }

    func testLisansMetinleriPakette() {
        for l in Lisans.hepsi { XCTAssertGreaterThan(l.paragraflar().count, 2, l.ad) }
    }

    func testKonumAciklamalariBilgiListesinde() {
        let b = Bundle.main.infoDictionary ?? [:]
        XCTAssertEqual(b["NSLocationWhenInUseUsageDescription"] as? String, KonumSorusu.sistemMetni)
        let amaclar = b["NSLocationTemporaryUsageDescriptionDictionary"] as? [String: String]
        for a in KonumAmaci.allCases { XCTAssertNotNil(amaclar?[a.rawValue], a.rawValue) }
    }

    /// Release paketine deneme ayarı girmesin: korumalardan biri kaldırılırsa burada görülür (asıl denetim: denetim/magaza.sh).
    func testMagazaKorumalariYerinde() throws {
        let proje = try DepoDosyasi.metin("ios/project.yml")
        for satir in ["INFOPLIST_FILE: Info-Magaza.plist", "EXCLUDED_SOURCE_FILE_NAMES: GoogleService-Info-Sahte.plist",
                      "denetim/magaza.sh", "-remove NSAppTransportSecurity"] {
            XCTAssertTrue(proje.contains(satir), satir)
        }
        let b = Bundle.main.infoDictionary
        for (ayar, anahtar) in [("MARKETING_VERSION", "CFBundleShortVersionString"), ("CURRENT_PROJECT_VERSION", "CFBundleVersion")] {
            let deger = b?[anahtar] as? String ?? "yok"
            XCTAssertTrue(proje.contains("\(ayar): \"\(deger)\""), "\(anahtar): \(deger)")
        }
    }

    func testGizlilikBildirimiPaketteVeKonumuBeyanEder() throws {
        let u = try XCTUnwrap(Bundle.main.url(forResource: "PrivacyInfo", withExtension: "xcprivacy"))
        let kok = try XCTUnwrap(PropertyListSerialization.propertyList(from: Data(contentsOf: u), format: nil) as? [String: Any])
        let turler = (kok["NSPrivacyCollectedDataTypes"] as? [[String: Any]] ?? []).compactMap { $0["NSPrivacyCollectedDataType"] as? String }
        XCTAssertEqual(Set(turler), Set(["Name", "UserID", "OtherUserContent", "PreciseLocation", "OtherDataTypes"].map { "NSPrivacyCollectedDataType\($0)" }))
        XCTAssertEqual(kok["NSPrivacyTracking"] as? Bool, false)
    }
}
