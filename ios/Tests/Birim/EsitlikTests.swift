import XCTest
@testable import QRServis

/// Android tarafı değişip iOS geride kalırsa kırılır.
final class BayrakEsitligiTests: XCTestCase {
    func testBayraklarAndroidIleAyniVeKapali() throws {
        let kotlin = try DepoDosyasi.metin("app/src/main/java/com/example/utils/FeatureFlags.kt")
        let android = Dictionary(uniqueKeysWithValues: try kotlin.eslesmeler(#"^\s*val (\w+): Boolean = (true|false)"#).map { ($0[0], $0[1] == "true") })
        XCTAssertEqual(android, OzellikBayraklari.hepsi)
        XCTAssertFalse(OzellikBayraklari.hepsi.values.contains(true))
    }

    func testVardiyaEsikleriAndroidIleAyni() throws {
        let kotlin = try DepoDosyasi.metin("app/src/main/java/com/example/utils/ShiftDateTimeUtils.kt")
        XCTAssertTrue(kotlin.contains("const val LONG_SHIFT_MS = 12 * 3600 * 1000L"))
        XCTAssertTrue(kotlin.contains("const val VERY_LONG_SHIFT_MS = 16 * 3600 * 1000L"))
        XCTAssertTrue(kotlin.contains("MAX_VALID_SHIFT_DURATION_MS = 30 * 3600 * 1000L"))
        XCTAssertTrue(kotlin.contains(VardiyaSeridi.uzunVardiyaMesaji))
        XCTAssertEqual(try kotlin.eslesmeler(#"MOLA_UZUN_DK = (\d+)"#).first?.first, "30")
        let durum = try DepoDosyasi.metin("app/src/main/java/com/example/utils/CallStatus.kt")
        XCTAssertTrue(durum.contains("HANDLED_VISIBLE_SECONDS = \(CagriDurumu.islenenGorunmeSuresi)"))
    }
}
