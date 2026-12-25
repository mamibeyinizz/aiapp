import Foundation

/// Garsonun kendi işlemleri (Android `WaiterHistoryTab`). Kaynak canlı liste: son 24 saat.
enum IslemGecmisi {
    static func islemAni(_ c: Cagri) -> Date? { c.onaylanma ?? c.iptalZamani ?? c.olusturma }

    static func benim(_ cagrilar: [Cagri], uid: String, ad: String, yalnizBugun: Bool, simdi: Date, takvim: Calendar = .current) -> [Cagri] {
        let bugun = takvim.startOfDay(for: simdi)
        return cagrilar.filter { c in
            guard CagriDurumu.kapandi(c.durum) else { return false }
            guard c.onaylayanUid == uid || (!ad.isEmpty && (c.onaylayanAd == ad || c.iptalEdenAd == ad)) else { return false }
            return !yalnizBugun || (islemAni(c) ?? .distantPast) >= bugun
        }.sorted { (islemAni($0) ?? .distantPast) > (islemAni($1) ?? .distantPast) }
    }

    static func tipEtiketi(_ tip: String) -> String {
        switch tip {
        case "siparis": return "Sipariş"
        case "hesap": return "Hesap"
        default: return "Garson"
        }
    }

    /// Müdür Çağrı Geçmişi: "Ayşe onayladı — 12 dk önce", "Serviste — dün 21:36", "Ayşe iptal etti — şimdi".
    static func islemMetni(_ c: Cagri, simdi: Date, takvim: Calendar = .current) -> String {
        let iptal = CagriDurumu.iptalMi(c.durum)
        let an = ((iptal ? c.iptalZamani : c.onaylanma) ?? c.olusturma).map { GoreliZaman.metin($0, simdi: simdi, takvim: takvim) } ?? "-"
        if iptal { return "\(c.iptalEdenAd.isEmpty ? "Personel" : c.iptalEdenAd) iptal etti — \(an)" }
        if c.durum == CagriDurumu.onaylandi { return "\(c.onaylayanAd.isEmpty ? "Personel" : c.onaylayanAd) onayladı — \(an)" }
        return "\(CagriDurumu.etiket(c.durum)) — \(an)"
    }

    static func gecmisBasligi(_ c: Cagri) -> String { c.siparisMi ? "Sipariş (\(c.urunler.count) ürün)" : tipEtiketi(c.tip) }

    /// "Ödeme: Nakit" — yalnız hesap çağrısında ve alan doluysa. Bilinmeyen değer "Diğer"; ham değer gösterilmez.
    static func odemeSatiri(_ c: Cagri) -> String? {
        guard c.tip == "hesap" else { return nil }
        let v = c.odemeYontemi.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(with: Locale(identifier: "tr"))
        switch v {
        case "": return nil
        case "nakit", "cash": return "Ödeme: Nakit"
        case "kart", "kredi karti", "kredi kartı", "banka karti", "banka kartı", "card", "pos": return "Ödeme: Kart"
        default: return "Ödeme: Diğer"
        }
    }
}

/// Android `RelativeTime`: "şimdi", "12 dk önce", "3 sa önce", "dün 21:36", "dd.MM HH:mm".
enum GoreliZaman {
    static func metin(_ an: Date, simdi: Date, takvim: Calendar = .current) -> String {
        let sn = simdi.timeIntervalSince(an)
        if sn < 60 { return "şimdi" }
        let dk = Int(sn) / 60
        if dk < 60 { return "\(dk) dk önce" }
        switch takvim.dateComponents([.day], from: takvim.startOfDay(for: an), to: takvim.startOfDay(for: simdi)).day ?? 0 {
        case 0: return "\(dk / 60) sa önce"
        case 1: return "dün \(saat(an, takvim))"
        default: return tarihSaat(an, takvim)
        }
    }

    /// Bugünse "HH:mm", dünse "dün HH:mm", daha eskiyse "dd.MM HH:mm" (Android `formatShiftStart`).
    static func vardiyaBaslangici(_ an: Date, simdi: Date, takvim: Calendar = .current) -> String {
        let gun = takvim.dateComponents([.day], from: takvim.startOfDay(for: an), to: takvim.startOfDay(for: simdi)).day ?? 0
        if gun <= 0 { return saat(an, takvim) }
        return gun == 1 ? "dün \(saat(an, takvim))" : tarihSaat(an, takvim)
    }

    static func saat(_ an: Date, _ takvim: Calendar = .current) -> String {
        let p = takvim.dateComponents([.hour, .minute], from: an)
        return iki(p.hour) + ":" + iki(p.minute)
    }

    private static func tarihSaat(_ an: Date, _ takvim: Calendar) -> String {
        let p = takvim.dateComponents([.day, .month], from: an)
        return iki(p.day) + "." + iki(p.month) + " " + saat(an, takvim)
    }

    private static func iki(_ n: Int?) -> String { n.map { $0 < 10 ? "0\($0)" : "\($0)" } ?? "--" }
}
