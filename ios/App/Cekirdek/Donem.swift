import Foundation

/// Geçmiş ve vardiya süzgeci (Android `StaffDateFilter`).
enum Donem: Equatable {
    case bugun, hafta, ay
    /// İki uç da dahil, gün olarak.
    case ozel(Date, Date)

    var sira: Int {
        switch self {
        case .bugun: return 0
        case .hafta: return 1
        case .ay: return 2
        case .ozel: return 3
        }
    }

    /// [bas, son): yalnız özel aralığın üst sınırı vardır. Hafta pazartesi başlar.
    func aralik(simdi: Date, takvim: Calendar = .current) -> (bas: Date, son: Date?) {
        let gun = takvim.startOfDay(for: simdi)
        switch self {
        case .bugun: return (gun, nil)
        case .hafta: return (takvim.date(byAdding: .day, value: -((takvim.component(.weekday, from: gun) + 5) % 7), to: gun)!, nil)
        case .ay: return (takvim.date(byAdding: .day, value: 1 - takvim.component(.day, from: gun), to: gun)!, nil)
        case .ozel(let a, let b):
            return (takvim.startOfDay(for: min(a, b)), takvim.date(byAdding: .day, value: 1, to: takvim.startOfDay(for: max(a, b)))!)
        }
    }

    func icerir(_ an: Date, simdi: Date, takvim: Calendar = .current) -> Bool {
        let a = aralik(simdi: simdi, takvim: takvim)
        return an >= a.bas && a.son.map { an < $0 } ?? true
    }

    func etiketler(takvim: Calendar = .current) -> [String] {
        var son = "Tarih Seç"
        if case .ozel(let a, let b) = self { son = "\(TrTarih.metin(min(a, b), "d MMM", takvim)) – \(TrTarih.metin(max(a, b), "d MMM", takvim))" }
        return ["Bugün", "Bu Hafta", "Bu Ay", son]
    }
}

/// Türkçe tarih metinleri; biçimleyici pahalı olduğu için kalıp ve saat dilimi başına bir kez kurulur.
enum TrTarih {
    private static let kilit = NSLock()
    private static var hazir: [String: DateFormatter] = [:]

    static func metin(_ an: Date, _ kalip: String, _ takvim: Calendar = .current) -> String {
        kilit.lock()
        defer { kilit.unlock() }
        let anahtar = "\(kalip)|\(takvim.timeZone.identifier)"
        if let f = hazir[anahtar] { return f.string(from: an) }
        let f = DateFormatter()
        f.locale = Locale(identifier: "tr_TR")
        f.calendar = Calendar(identifier: .gregorian)
        f.timeZone = takvim.timeZone
        f.dateFormat = kalip
        hazir[anahtar] = f
        return f.string(from: an)
    }
}
