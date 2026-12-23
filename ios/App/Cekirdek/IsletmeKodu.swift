import Foundation

/// Android `IsletmeKodu.kt` / TS `isletmeKodu.ts` ile aynı kural.
/// Üçü de shared/test-vectors/isletme-kodu.json ile test edilir. (Kod önerme kısmı admin ekranıyla Faz 4'te gelir.)
enum IsletmeKodu {
    static let alanAdi = "qrservis.local"
    static let ayrac: Character = "+"
    static let minUzunluk = 3
    static let maxUzunluk = 20

    static let ayrilmis: Set<String> = [
        "admin", "test", "qrservis", "root", "system", "destek", "support", "api", "www", "demo",
        "null", "undefined", "yonetim", "panel", "app", "mail", "isletme", "sube",
    ]

    enum Hata: Error, Equatable {
        case bos, uzunluk, karakter, ayrilmis, kullaniciAdi

        var mesaj: String {
            switch self {
            case .bos: return "İşletme kodu boş olamaz."
            case .uzunluk: return "İşletme kodu 3-20 karakter olmalı."
            case .karakter: return "İşletme kodu yalnız küçük harf, rakam ve tire içerebilir; tireyle başlayıp bitemez."
            case .ayrilmis: return "Bu işletme kodu ayrılmış; başka bir kod seçin."
            case .kullaniciAdi: return "Kullanıcı adı geçersiz."
            }
        }
    }

    /// Dilden bağımsız küçük harf: Türkçe cihazda "I" → "ı" olmaz (Kotlin `lowercase()` gibi).
    static func normalize(_ ham: String?) -> String {
        (ham ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    /// nil = geçerli. Girdi olduğu gibi denetlenir.
    static func dogrula(_ kod: String) -> Hata? {
        if kod.isEmpty { return .bos }
        if kod.utf16.count < minUzunluk || kod.utf16.count > maxUzunluk { return .uzunluk }
        func harfRakam(_ s: Unicode.Scalar) -> Bool { ("a"..."z").contains(s) || ("0"..."9").contains(s) }
        let s = Array(kod.unicodeScalars)
        guard s.allSatisfy({ harfRakam($0) || $0 == "-" }), harfRakam(s[0]), harfRakam(s[s.count - 1]) else { return .karakter }
        return ayrilmis.contains(kod) ? .ayrilmis : nil
    }

    static func gecerli(_ kod: String) -> Bool { dogrula(kod) == nil }

    static func eposta(kullaniciAdi: String, kod: String?) throws -> String {
        let ad = normalize(kullaniciAdi)
        guard !ad.isEmpty, !ad.contains(where: { $0 == ayrac || $0 == "@" || $0.isWhitespace }) else { throw Hata.kullaniciAdi }
        let k = normalize(kod)
        if k.isEmpty { return "\(ad)@\(alanAdi)" }
        if let hata = dogrula(k) { throw hata }
        return "\(ad)\(ayrac)\(k)@\(alanAdi)"
    }

    /// Kodsuz (mevcut) hesapların e-postası.
    static func eskiEposta(_ kullaniciAdi: String) -> String { normalize(kullaniciAdi) + "@" + alanAdi }

    static func gosterim(kullaniciAdi: String, kod: String?) -> String {
        let k = (kod ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return k.isEmpty ? kullaniciAdi : "\(kullaniciAdi) @\(k)"
    }

    struct Ayrisim: Equatable {
        var kullaniciAdi: String
        var kod: String?
    }

    /// "mehmet@kafeadi", "mehmet @kafeadi" ya da tam e-posta. Boşluklar atılır, küçük harfe çevrilir.
    static func ayristir(_ girdi: String) -> Ayrisim {
        let s = String(girdi.filter { !$0.isWhitespace }).lowercased()
        guard let at = s.firstIndex(of: "@") else { return Ayrisim(kullaniciAdi: s, kod: nil) }
        let sol = String(s[..<at])
        let sag = String(s[s.index(after: at)...])
        if sag == alanAdi {
            guard let p = sol.firstIndex(of: ayrac) else { return Ayrisim(kullaniciAdi: sol, kod: nil) }
            let kod = String(sol[sol.index(after: p)...])
            return Ayrisim(kullaniciAdi: String(sol[..<p]), kod: kod.isEmpty ? nil : kod)
        }
        return Ayrisim(kullaniciAdi: sol, kod: sag.isEmpty ? nil : sag)
    }
}
