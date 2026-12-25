import Foundation

enum Aciliyet: Equatable {
    case normal, dikkat, acil

    static let dikkatEsigi: TimeInterval = 60
    static let acilEsigi: TimeInterval = 180

    init(bekleme: TimeInterval) {
        self = bekleme >= Self.acilEsigi ? .acil : (bekleme >= Self.dikkatEsigi ? .dikkat : .normal)
    }
}

/// Canlı listedeki satır: tek çağrı ya da aynı masanın 2+ bekleyen çağrısı.
enum CanliSatir: Identifiable, Equatable {
    case tek(Cagri)
    case grup(masaNo: String, cagrilar: [Cagri])

    var id: String {
        switch self {
        case .tek(let c): return c.id
        case .grup(let masa, _): return "group_\(masa)"
        }
    }
}

/// Android `LiveCalls.kt` + `FormatUtils.formatMasaTitle`: saf sıralama/biçim mantığı, yazma yok.
enum CanliCagrilar {
    static func bekleme(_ c: Cagri, _ simdi: Date) -> TimeInterval {
        max(0, simdi.timeIntervalSince(c.olusturma ?? simdi))
    }

    static func rozet(_ bekleme: TimeInterval) -> String {
        let sn = Int(max(0, bekleme))
        if sn < 60 { return "<1 dk" }
        let dk = sn / 60
        if dk < 60 { return "\(dk) dk" }
        let sa = dk / 60
        if sa < 24 { return dk % 60 == 0 ? "\(sa) sa" : "\(sa) sa \(dk % 60) dk" }
        return "\(sa / 24) gün"
    }

    /// Bekleyenler en uzun bekleyen üstte (createdAt'siz olanlar bekleyenlerin sonunda, kararlı), kapananlar girdi sırasıyla altta.
    static func sirala(_ cagrilar: [Cagri]) -> [Cagri] {
        let bekleyen = cagrilar.filter { !CagriDurumu.kapandi($0.durum) }.enumerated().sorted { a, b in
            switch (a.element.olusturma, b.element.olusturma) {
            case let (x?, y?) where x != y: return x < y
            case (_?, nil): return true
            case (nil, _?): return false
            default: return a.offset < b.offset
            }
        }
        return bekleyen.map(\.element) + cagrilar.filter { CagriDurumu.kapandi($0.durum) }
    }

    /// Girdi `sirala` çıktısı. Grup, en eski çağrısının yerinde durur; masa no'su boş ve kapanmış çağrılar gruplanmaz.
    static func grupla(_ sirali: [Cagri]) -> [CanliSatir] {
        func masa(_ c: Cagri) -> String? {
            let m = c.masaNo.trimmingCharacters(in: .whitespacesAndNewlines)
            return CagriDurumu.kapandi(c.durum) || m.isEmpty ? nil : m
        }
        let masalar = Dictionary(grouping: sirali.filter { masa($0) != nil }, by: { masa($0)! })
        var eklenen = Set<String>()
        return sirali.compactMap { c in
            guard let m = masa(c), let grup = masalar[m], grup.count >= 2 else { return .tek(c) }
            return eklenen.insert(m).inserted ? .grup(masaNo: m, cagrilar: grup) : nil
        }
    }

    /// Kapanan çağrılar 20 sn sonra listeden düşer; bekleyenler süresiz kalır.
    /// `gizleme`: müdürün "Onaylananları gizle" anı; o ana kadar kapananlar hemen düşer.
    static func gorunenler(_ cagrilar: [Cagri], gorulme: [String: Date], simdi: Date, gizleme: Date? = nil) -> [Cagri] {
        cagrilar.filter {
            guard CagriDurumu.kapandi($0.durum) else { return true }
            let kapanma = CagriDurumu.kapanmaAni($0, gorulme: gorulme[$0.id])
            if let gizleme, kapanma <= gizleme { return false }
            return CagriDurumu.halaGorunur(kapanma, simdi)
        }
    }

    /// "Tümünü onayla": bekleyen, sipariş OLMAYAN çağrılar (sipariş tek tek bakılıp onaylanır).
    static func topluOnaylanabilir(_ cagrilar: [Cagri]) -> [Cagri] {
        cagrilar.filter { !$0.siparisMi && !CagriDurumu.kapandi($0.durum) }
    }

    static func tipEtiketi(_ c: Cagri) -> String {
        switch c.tip {
        case "siparis": return c.urunAdedi > 0 ? "Sipariş · \(c.urunAdedi) ürün" : "Sipariş"
        case "hesap": return "Hesap istiyor"
        default: return "Garson çağırıyor"
        }
    }

    /// Çağrıda masanın adı değil adresi (slug) gelir: Türkçe harfleri silinmiş sık bölüm adları geri çevrilir.
    private static let bolumler = [
        "bahce": "Bahçe", "cati": "Çatı", "ust": "Üst", "on": "Ön", "ic": "İç", "dis": "Dış",
        "kosk": "Köşk", "sezlong": "Şezlong", "vip": "VIP",
    ]

    /// "masa-31", "Masa Masa 5" → "Masa 31", "Masa 5"; adı "Masa" ile başlamayan masa "bahce-12" → "Bahçe 12".
    static func masaBasligi(_ masaNo: String) -> String {
        var temiz = Substring(masaNo.trimmingCharacters(in: .whitespacesAndNewlines))
        var masali = false
        while temiz.lowercased().hasPrefix("masa") {
            masali = true
            temiz = temiz.dropFirst(4).drop { "- :_".contains($0) }
        }
        guard let ilk = temiz.first else { return "Masa" }
        let ad = temiz.split { "-_ ".contains($0) }.map { k in
            bolumler[k.lowercased()] ?? k.prefix(1).uppercased(with: Locale(identifier: "tr_TR")) + k.dropFirst()
        }.joined(separator: " ")
        return !masali && ilk.isLetter ? ad : "Masa \(ad)"
    }

    // MARK: VoiceOver

    private static func sesliBekleme(_ b: TimeInterval) -> String {
        let dk = Int(max(0, b)) / 60
        if dk < 1 { return "1 dakikadan az süredir" }
        if dk < 60 { return "\(dk) dakikadır" }
        return dk < 24 * 60 ? "\(dk / 60) saattir" : "\(dk / (24 * 60)) gündür"
    }

    private static func sesliTip(_ c: Cagri) -> String {
        switch c.tip {
        case "siparis": return c.urunAdedi > 0 ? "sipariş, \(c.urunAdedi) ürün" : "sipariş"
        case "hesap": return "hesap isteği"
        default: return "garson çağrısı"
        }
    }

    static func kartAciklamasi(_ c: Cagri, bekleme: TimeInterval) -> String {
        let ek: String
        switch Aciliyet(bekleme: bekleme) {
        case .acil: ek = ", acil"
        case .dikkat: ek = ", dikkat"
        case .normal: ek = ""
        }
        return "\(masaBasligi(c.masaNo)), \(sesliTip(c)), \(sesliBekleme(bekleme)) bekliyor\(ek)"
    }

    static func kapananAciklamasi(_ c: Cagri) -> String {
        let durum = CagriDurumu.iptalMi(c.durum) ? "iptal edildi"
            : CagriDurumu.etiket(c.durum).lowercased(with: Locale(identifier: "tr_TR"))
        return "\(masaBasligi(c.masaNo)), \(sesliTip(c)), \(durum)"
    }
}

/// Ardışık listelerden durum geçişlerini çıkarır (Android'deki knownCallStates / handledSeenAt).
struct CagriGecisleri {
    struct Onay: Equatable {
        var masaNo: String
        var onaylayanAd: String
    }

    private var bilinen: [String: String] = [:]
    /// Çağrının bu cihazda kapandığının görüldüğü an.
    private(set) var gorulme: [String: Date] = [:]

    /// Yeni listeyi işler; son bekliyor → işlendi geçişini döndürür.
    mutating func isle(_ cagrilar: [Cagri], simdi: Date) -> Onay? {
        var onay: Onay?
        for c in cagrilar {
            if let eski = bilinen[c.id], eski != c.durum, !CagriDurumu.kapandi(eski), CagriDurumu.kapandi(c.durum) {
                if gorulme[c.id] == nil { gorulme[c.id] = simdi }
                if eski == CagriDurumu.bekliyor && CagriDurumu.islendi(c.durum) {
                    onay = Onay(masaNo: c.masaNo, onaylayanAd: c.onaylayanAd)
                }
            }
        }
        bilinen = Dictionary(cagrilar.map { ($0.id, $0.durum) }, uniquingKeysWith: { _, son in son })
        gorulme = gorulme.filter { bilinen[$0.key] != nil }
        return onay
    }
}
