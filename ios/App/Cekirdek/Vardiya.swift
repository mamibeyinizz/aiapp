import Foundation

/// `shifts` belgesi.
struct Vardiya: Identifiable, Equatable {
    var id: String
    var baslangic: Date?
    var molada = false
    var molaBaslangic: Date?
    /// false: yazma sunucuya henüz ulaşmadı.
    var yazildi = true
    var bitis: Date?
    /// `durum == "acik"`
    var acik = true
    var garsonUid = ""
    var garsonAd = ""
    /// Müdür sonradan kapattı.
    var duzeltildi = false
    /// Yalnız iOS yazar; alan yoksa nil (Android'den açılan vardiya ya da konum kontrolü kapalı şube).
    var konumDogrulandi: Bool?

    static let konumEtiketi = "Konum doğrulanmadı"
    /// Etiket yalnız alan tam olarak false ise; nil ve true için hiçbir şey yazılmaz.
    var konumDogrulanmadi: Bool { konumDogrulandi == false }
}

extension Vardiya {
    init(id: String, veri: [String: Any]) {
        self.init(
            id: id,
            baslangic: BelgeOku.zaman(veri, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
            molada: BelgeOku.mantiksal(veri["molada"]) ?? false,
            molaBaslangic: BelgeOku.zaman(veri, "molaBaslangic", "breakStart"),
            bitis: BelgeOku.zaman(veri, "bitis", "endTimestamp", "endTime", "endAt"),
            acik: BelgeOku.metin(veri["durum"]) == "acik",
            garsonUid: BelgeOku.metin(veri["garsonUid"]),
            garsonAd: BelgeOku.metin(veri["garsonAd"]),
            duzeltildi: BelgeOku.mantiksal(veri["duzeltildi"]) ?? false,
            konumDogrulandi: BelgeOku.mantiksal(veri["konumDogrulandi"])
        )
    }
}

/// `shifts/{id}/molalar` belgesi.
struct Mola: Identifiable, Equatable {
    var id: String
    var baslangic: Date?
    var bitis: Date?
}

extension Mola {
    init(id: String, veri: [String: Any]) {
        self.init(
            id: id,
            baslangic: BelgeOku.zaman(veri, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
            bitis: BelgeOku.zaman(veri, "bitis", "endTimestamp", "endTime", "endAt")
        )
    }
}

/// Vardiyam ekranının zaman metinleri (Android `ShiftDateTimeUtils`).
enum VardiyaZamani {
    static let enUzunVardiya: TimeInterval = 30 * 3600
    static let uzunMola: TimeInterval = 30 * 60
    /// Bundan kısa molayı bitirmeden önce onay istenir (yanlışlıkla çift dokunma).
    static let kisaMolaOnayi: TimeInterval = 30
    static let cokUzunMesaji = "30 saatten uzun açık. Lütfen vardiyayı bitirin."
    static let okunamadiMesaji = "Başlangıç zamanı okunamadı"
    static let birDakikadanKisa = "1 dk'dan kısa"

    enum GecenSure: Equatable {
        case sure(String)
        case cokUzun
        case okunamadi
    }

    static func gecenSure(_ baslangic: Date?, simdi: Date) -> GecenSure {
        guard let b = baslangic, simdi >= b else { return .okunamadi }
        let s = simdi.timeIntervalSince(b)
        if s > enUzunVardiya { return .cokUzun }
        return .sure(s < 60 ? birDakikadanKisa : VardiyaSeridi.kisaSure(s))
    }

    /// "1 saat 12 dakika 37 saniye"; negatif ya da 30 saatten uzunsa nil (kayda da yazılmaz).
    static func ayrintiliSure(_ s: TimeInterval) -> String? {
        guard s >= 0, s <= enUzunVardiya else { return nil }
        let t = Int(s)
        let parcalar = [(t / 3600, "saat"), (t % 3600 / 60, "dakika"), (t % 60, "saniye")].filter { $0.0 > 0 }.map { "\($0.0) \($0.1)" }
        return parcalar.isEmpty ? "0 saniye" : parcalar.joined(separator: " ")
    }

    static func bitirmeOnayiGerekir(_ molaBaslangic: Date?, simdi: Date) -> Bool {
        guard let b = molaBaslangic else { return false }
        return (0..<kisaMolaOnayi).contains(simdi.timeIntervalSince(b))
    }

    /// 30 dakikayı bulan molada "Molada · 34 dk · uzun mola"; değilse nil.
    static func uzunMolaEtiketi(_ molaBaslangic: Date?, simdi: Date) -> String? {
        guard let b = molaBaslangic, simdi.timeIntervalSince(b) >= uzunMola else { return nil }
        return "Molada · \(VardiyaSeridi.kisaSure(simdi.timeIntervalSince(b))) · uzun mola"
    }

    /// Mola Geçmişi satırı.
    static func molaSatiri(_ m: Mola, simdi: Date, takvim: Calendar = .current) -> (metin: String, uyari: Bool) {
        guard let b = m.baslangic else { return ("Başlangıç okunamadı", false) }
        let bas = GoreliZaman.saat(b, takvim)
        if let son = m.bitis {
            let s = son.timeIntervalSince(b)
            let sure = (0..<60).contains(s) ? birDakikadanKisa : (ayrintiliSure(s) ?? "Veri eksik")
            return ("\(bas) – \(GoreliZaman.saat(son, takvim)) (\(sure))", false)
        }
        let s = max(0, simdi.timeIntervalSince(b))
        let uzun = s >= uzunMola
        return ("\(bas) – Devam ediyor (\(ayrintiliSure(s) ?? "Veri eksik"))\(uzun ? " · uzun mola" : "")", uzun)
    }

    /// 1 dakikadan kısa biten molalar ayrı sayılır: "2 mola · 1 kısa".
    static func molaSayisi(_ molalar: [Mola]) -> String {
        var n = 0, kisa = 0
        for m in molalar {
            guard let b = m.baslangic else { continue }
            guard let son = m.bitis else { n += 1; continue }
            let s = son.timeIntervalSince(b)
            if s >= 60 { n += 1 } else if s >= 0 { kisa += 1 }
        }
        if n == 0 { return kisa == 0 ? "mola yok" : "\(kisa) kısa mola" }
        return kisa == 0 ? "\(n) mola" : "\(n) mola · \(kisa) kısa"
    }
}

/// Android `ShiftDateTimeUtils.shiftCardLabel` ve uzun vardiya eşikleri.
struct VardiyaSeridi: Equatable {
    enum Onem: Equatable { case normal, uzun, cokUzun }

    static let uzunVardiyaMesaji = "Vardiya 12 saatten uzun süredir açık — kapatmayı unuttunuz mu?"

    var metin: String
    var uyari: Bool
    var onem: Onem

    init(_ v: Vardiya, simdi: Date) {
        let onEk = v.molada ? "Molada" : "Vardiya açık"
        onem = .normal
        uyari = false
        guard let bas = v.molada ? v.molaBaslangic : v.baslangic, simdi >= bas else { metin = onEk; return }
        let sure = simdi.timeIntervalSince(bas)
        if !v.molada { onem = sure >= 16 * 3600 ? .cokUzun : (sure >= 12 * 3600 ? .uzun : .normal) }
        if sure > 30 * 3600 {
            metin = v.molada ? onEk : "\(onEk) · 30+ saat, bitirin"
            uyari = !v.molada
        } else if v.molada && sure >= 30 * 60 {
            metin = "\(onEk) · \(Self.kisaSure(sure)) · uzun mola"
            uyari = true
        } else {
            metin = "\(onEk) · \(Self.kisaSure(sure))"
            uyari = onem != .normal
        }
    }

    static func kisaSure(_ s: TimeInterval) -> String {
        let dk = Int(max(0, s)) / 60
        if dk < 60 { return "\(dk) dk" }
        return dk % 60 == 0 ? "\(dk / 60) sa" : "\(dk / 60) sa \(dk % 60) dk"
    }
}
