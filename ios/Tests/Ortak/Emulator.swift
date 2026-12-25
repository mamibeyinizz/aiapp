import Foundation
import XCTest

/// Firebase emülatörü (kök firebase.json: auth 9099, firestore 8088; kurallar depodaki firestore.rules).
/// "demo-" ile başlayan proje kimliği canlı hiçbir kaynağa bağlanamaz.
enum Emulator {
    static let proje = "demo-qrservis"
    static let sifre = "test-sifre-1"
    private static let auth = "http://localhost:9099"
    private static let belgeler = "http://localhost:8088/v1/projects/\(proje)/databases/(default)/documents"

    struct IstekHatasi: Error { var kod: Int; var yanit: String }

    /// CI'da emülatör şarttır (EMULATOR_GEREKLI=1): yoksa test atlanmaz, kırılır.
    static func hazirla() async throws {
        do {
            try await istek("DELETE", "\(auth)/emulator/v1/projects/\(proje)/accounts")
            // Kapanmakta olan istemcinin dinleyicisi varken emülatör silmeye 499 dönebilir; silme tekrarlanabilir bir istektir.
            for deneme in 1...5 {
                do {
                    try await istek("DELETE", "http://localhost:8088/emulator/v1/projects/\(proje)/databases/(default)/documents")
                    break
                } catch let h as IstekHatasi where h.kod == 499 && deneme < 5 { try await Task.sleep(nanoseconds: 500_000_000) }
            }
        } catch let hata as URLError {
            if ProcessInfo.processInfo.environment["EMULATOR_GEREKLI"] == "1" { throw hata }
            throw XCTSkip("Firebase emülatörü çalışmıyor")
        }
    }

    /// Auth hesabı (kullaniciAdi@qrservis.local) + isteğe bağlı users belgesi; uid döner.
    @discardableResult
    static func kullanici(_ ad: String, _ belge: [String: Any]?) async throws -> String {
        let y = try await istek("POST", "\(auth)/identitytoolkit.googleapis.com/v1/accounts:signUp?key=sahte",
                                ["email": "\(ad)@qrservis.local", "password": sifre, "returnSecureToken": true])
        guard let uid = y["localId"] as? String else { throw IstekHatasi(kod: 0, yanit: "\(y)") }
        if let belge { try await yaz("users/\(uid)", belge) }
        return uid
    }

    static func yaz(_ yol: String, _ alanlar: [String: Any]) async throws {
        try await istek("PATCH", "\(belgeler)/\(yol)", ["fields": alanlar.mapValues(deger)])
    }

    /// Belgenin ham alanları: ["durum": ["stringValue": "bekliyor"]]
    static func oku(_ yol: String) async throws -> [String: [String: Any]] {
        try await istek("GET", "\(belgeler)/\(yol)")["fields"] as? [String: [String: Any]] ?? [:]
    }

    /// Koleksiyonun ilk 100 belgesinin ham alanları.
    static func liste(_ koleksiyon: String) async throws -> [[String: [String: Any]]] {
        let b = try await istek("GET", "\(belgeler)/\(koleksiyon)?pageSize=100")["documents"] as? [[String: Any]] ?? []
        return b.compactMap { $0["fields"] as? [String: [String: Any]] }
    }

    /// Kişinin açık vardiyasının ham alanları; yoksa nil.
    static func acikVardiya(_ uid: String) async throws -> [String: [String: Any]]? {
        try await liste("shifts").first { $0["garsonUid"]?["stringValue"] as? String == uid && $0["durum"]?["stringValue"] as? String == "acik" }
    }

    private static func deger(_ v: Any) -> [String: Any] {
        switch v {
        case let s as String: return ["stringValue": s]
        case let b as Bool: return ["booleanValue": b]
        case let i as Int: return ["integerValue": "\(i)"]
        case let o as Double: return ["doubleValue": o]
        case let d as Date: return ["timestampValue": ISO8601DateFormatter().string(from: d)]
        case let m as [String: Any]: return ["mapValue": ["fields": m.mapValues(deger)]]
        case let l as [Any]: return ["arrayValue": ["values": l.map(deger)]]
        case is NSNull: return ["nullValue": NSNull()]
        default: preconditionFailure("desteklenmeyen değer: \(v)")
        }
    }

    @discardableResult
    private static func istek(_ yontem: String, _ adres: String, _ govde: [String: Any]? = nil) async throws -> [String: Any] {
        var r = URLRequest(url: URL(string: adres)!, timeoutInterval: 60)
        r.httpMethod = yontem
        r.setValue("Bearer owner", forHTTPHeaderField: "Authorization")  // emülatörün yönetici anahtarı
        if let govde {
            r.httpBody = try JSONSerialization.data(withJSONObject: govde)
            r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (veri, yanit) = try await URLSession.shared.data(for: r)
        let kod = (yanit as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(kod) else { throw IstekHatasi(kod: kod, yanit: String(decoding: veri, as: UTF8.self)) }
        return (try? JSONSerialization.jsonObject(with: veri)) as? [String: Any] ?? [:]
    }
}
