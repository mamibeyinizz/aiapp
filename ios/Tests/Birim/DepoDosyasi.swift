import Foundation
import XCTest

/// Testler Android kaynağını ve ortak vektörleri depodan okur (simülatör, ana makinenin dosyalarını görür).
enum DepoDosyasi {
    static func oku(_ yol: String, file: StaticString = #filePath) throws -> Data {
        var dizin = URL(fileURLWithPath: "\(file)").deletingLastPathComponent()
        while dizin.path != "/" {
            let aday = dizin.appendingPathComponent(yol)
            if FileManager.default.fileExists(atPath: aday.path) { return try Data(contentsOf: aday) }
            dizin.deleteLastPathComponent()
        }
        throw Hata.bulunamadi(yol)
    }

    static func metin(_ yol: String) throws -> String { String(decoding: try oku(yol), as: UTF8.self) }

    enum Hata: Error { case bulunamadi(String) }
}

extension String {
    /// Düzenli ifadenin tüm eşleşmelerindeki yakalama grupları.
    func eslesmeler(_ desen: String) throws -> [[String]] {
        let re = try NSRegularExpression(pattern: desen, options: [.anchorsMatchLines])
        let ns = self as NSString
        return re.matches(in: self, range: NSRange(location: 0, length: ns.length)).map { m in
            (1..<m.numberOfRanges).map { m.range(at: $0).location == NSNotFound ? "" : ns.substring(with: m.range(at: $0)) }
        }
    }
}
