import Foundation

/// `calls` belgesi (Android `Call`).
struct Cagri: Identifiable, Equatable {
    struct Urun: Equatable {
        var urunAdi: String
        var adet: Int = 1
        var notOrijinal: String?
        var notTr: String?
        var ceviriHata = false

        /// Çeviri başarısızsa özgün not, değilse Türkçesi (yoksa özgünü).
        var gosterilecekNot: String? {
            let secilen = ceviriHata ? notOrijinal : ((notTr?.isEmpty ?? true) ? notOrijinal : notTr)
            return (secilen?.isEmpty ?? true) ? nil : secilen
        }
    }

    var id: String
    var subeId = ""
    var masaNo = ""
    var tip = ""
    var durum = ""
    var onaylayanUid = ""
    var onaylayanAd = ""
    var olusturma: Date?
    var onaylanma: Date?
    var iptalNedeni = ""
    var iptalEdenAd = ""
    var iptalZamani: Date?
    var odemeYontemi = ""
    var urunler: [Urun] = []

    var siparisMi: Bool { tip == "siparis" }
    var urunAdedi: Int { urunler.reduce(0) { $0 + max(0, $1.adet) } }
}

/// WordPress (Admin SDK) alanları beklenmedik tipte yazabilir (ör. onaylayanUid sayı). Yanlış tip çökmez, boş sayılır.
enum BelgeOku {
    static func metin(_ v: Any?) -> String {
        if let s = v as? String { return s }
        guard let n = v as? NSNumber else { return "" }
        if tamMantiksal(n) { return n.boolValue ? "true" : "false" }
        return n.stringValue
    }

    static func tamsayi(_ v: Any?) -> Int? {
        guard let n = v as? NSNumber, !tamMantiksal(n) else { return nil }
        let d = n.doubleValue
        guard d.isFinite, abs(d) < 1e15 else { return nil }
        return Int(d)
    }

    static func mantiksal(_ v: Any?) -> Bool? {
        guard let n = v as? NSNumber, tamMantiksal(n) else { return v as? Bool }
        return n.boolValue
    }

    private static func tamMantiksal(_ n: NSNumber) -> Bool {
        #if canImport(ObjectiveC)
        return CFGetTypeID(n) == CFBooleanGetTypeID()
        #else
        return String(cString: n.objCType) == "c"
        #endif
    }

    /// Android `extractTimestamp`: Timestamp (burada Date'e çevrilmiş gelir), epoch sn/ms sayısı ya da ISO metni; ilk okunabilen alan.
    static func zaman(_ veri: [String: Any], _ alanlar: String...) -> Date? {
        for alan in alanlar {
            guard let v = veri[alan], !(v is NSNull) else { continue }
            if let d = v as? Date { return d }
            if let n = tamsayi(v) {
                return n > 100_000_000_000 ? Date(timeIntervalSince1970: Double(n) / 1000) : (n > 0 ? Date(timeIntervalSince1970: Double(n)) : nil)
            }
            if let s = v as? String, let d = isoBicim.date(from: String(s.trimmingCharacters(in: .whitespaces).prefix(19))) { return d }
        }
        return nil
    }

    private static let isoBicim: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        return f
    }()
}

extension Cagri {
    /// `veri`: Timestamp alanları Date'e çevrilmiş Firestore belgesi.
    init(id: String, veri: [String: Any]) {
        self.init(id: id)
        subeId = BelgeOku.metin(veri["branchId"])
        masaNo = BelgeOku.metin(veri["masaNo"])
        tip = BelgeOku.metin(veri["tip"])
        durum = BelgeOku.metin(veri["durum"])
        onaylayanUid = BelgeOku.metin(veri["onaylayanUid"])
        onaylayanAd = BelgeOku.metin(veri["onaylayanAd"])
        olusturma = veri["createdAt"] as? Date
        onaylanma = veri["onaylandiAt"] as? Date
        iptalNedeni = BelgeOku.metin(veri["iptalNedeni"])
        iptalEdenAd = BelgeOku.metin(veri["iptalEdenAd"])
        iptalZamani = veri["iptalAt"] as? Date
        odemeYontemi = BelgeOku.metin(veri["odemeYontemi"])
        urunler = (veri["items"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }.map {
            Urun(
                urunAdi: $0["urunAdi"] as? String ?? "",
                adet: BelgeOku.tamsayi($0["adet"]) ?? 1,
                notOrijinal: $0["notOrijinal"] as? String,
                notTr: $0["notTr"] as? String,
                ceviriHata: BelgeOku.mantiksal($0["ceviri_hata"]) ?? false
            )
        }
    }
}
