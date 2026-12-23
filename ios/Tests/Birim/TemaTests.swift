import UIKit
import XCTest
@testable import QRServis

final class TemaEsitligiTests: XCTestCase {
    func testRenklerAndroidIleAyni() throws {
        let kotlin = try DepoDosyasi.metin("app/src/main/java/com/example/ui/theme/Color.kt")
        let android = Dictionary(uniqueKeysWithValues: try kotlin.eslesmeler(#"^val (\w+)\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)"#).map { ($0[0], UInt32($0[1], radix: 16)!) })
        XCTAssertGreaterThan(android.count, 10)
        for (ad, hex) in Renk.hex { XCTAssertEqual(android[ad], hex, ad) }
    }

    func testYaziRolleriAndroidIleAyni() throws {
        let kotlin = try DepoDosyasi.metin("app/src/main/java/com/example/ui/theme/Type.kt")
        let stiller = Dictionary(uniqueKeysWithValues: try kotlin.eslesmeler(#"^private val (\w+) = style\((\d+), (\d+), FontWeight\.(\w+)(.*)$"#).map { ($0[0], $0) })
        let roller = try kotlin.eslesmeler(#"^    (\w+) = (\w+),$"#)
        XCTAssertEqual(Set(roller.map { $0[0] }), Set(Yazi.allCases.map(\.rawValue)))
        for r in roller {
            let s = try XCTUnwrap(stiller[r[1]]), olcu = try XCTUnwrap(Yazi(rawValue: r[0])).olcu
            XCTAssertEqual(olcu.boyut, CGFloat(Int(s[1])!), r[0])
            XCTAssertEqual(olcu.satir, CGFloat(Int(s[2])!), r[0])
            XCTAssertEqual(olcu.agirlik, s[3] == "Normal" ? "Regular" : s[3], r[0])
            XCTAssertEqual(olcu.esRakam, s[4].contains("tnum = true"), r[0])
            XCTAssertEqual(olcu.aralik > 0, s[4].contains("letterSpacing"), r[0])
        }
    }

    func testInterYaziTipiPaketteVeKayitli() throws {
        for y in Yazi.allCases {
            XCTAssertNotNil(UIFont(name: y.postScriptAdi, size: 12), y.postScriptAdi)
        }
        for (ios, android) in [("Inter-Regular", "inter_regular"), ("Inter-SemiBold", "inter_semibold"), ("Inter-Bold", "inter_bold")] {
            let yol = try XCTUnwrap(Bundle.main.url(forResource: ios, withExtension: "ttf"))
            XCTAssertEqual(try Data(contentsOf: yol), try DepoDosyasi.oku("app/src/main/res/font/\(android).ttf"), ios)
        }
        XCTAssertNotNil(Bundle.main.url(forResource: "Inter-OFL", withExtension: "txt"), "yazı tipi lisansı")
    }
}
