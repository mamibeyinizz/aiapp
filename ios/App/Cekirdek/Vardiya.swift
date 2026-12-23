import Foundation

/// `shifts` belgesinin çağrı ekranında gereken alanları.
struct Vardiya: Equatable {
    var id: String
    var baslangic: Date?
    var molada = false
    var molaBaslangic: Date?
}

extension Vardiya {
    init(id: String, veri: [String: Any]) {
        self.init(
            id: id,
            baslangic: BelgeOku.zaman(veri, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
            molada: BelgeOku.mantiksal(veri["molada"]) ?? false,
            molaBaslangic: BelgeOku.zaman(veri, "molaBaslangic", "breakStart")
        )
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
