import Foundation

/// Gün Sonu Raporu hesabı (Android `DayReport.build` ile aynı sonuç; milisaniye tam sayılarıyla).
struct GunRaporu: Equatable {
    struct Tip: Identifiable, Equatable {
        var tip: String
        var sayi: Int
        var onaylanan: Int
        var iptal: Int
        var ortalamaMs: Int64?
        var enUzunMs: Int64?
        var id: String { tip }

        var etiket: String {
            switch tip {
            case "garson": return "Garson çağrısı"
            case "hesap": return "Hesap isteği"
            case "siparis": return "Sipariş"
            default: return tip.trimmingCharacters(in: .whitespaces).isEmpty ? "Diğer" : tip
            }
        }
    }

    struct Personel: Identifiable, Equatable {
        var uid: String
        var ad: String
        var onay: Int
        var ortalamaMs: Int64?
        var vardiyaMs: Int64
        var molaMs: Int64
        var duzeltildi: Bool
        var acik: Bool
        /// Günün vardiyalarından en az biri konum doğrulanmadan başladı.
        var konumDogrulanmadi = false
        var id: String { uid }

        /// Süreler o güne kırpıldığından kaydı olan herkesin süresi sıfırdan büyüktür; sıfır, "o gün kaydı yok" demektir.
        var vardiyaMetni: String {
            vardiyaMs > 0 ? "Vardiya \(GunRaporu.sureMetni(vardiyaMs)) · Mola \(GunRaporu.sureMetni(molaMs))" : "Vardiya yok"
        }
    }

    /// Bir günün çağrı üst sınırı; ulaşılırsa sayılar eksik olabilir.
    static let cagriSiniri = 2000

    var cagriSayisi: Int
    var tipler: [Tip]
    var personel: [Personel]
    var eksik = false
    var bos: Bool { cagriSayisi == 0 && personel.isEmpty }

    /// Yerel günün [başlangıç, bitiş) aralığı.
    static func gun(_ an: Date, takvim: Calendar = .current) -> (bas: Date, son: Date) {
        let bas = takvim.startOfDay(for: an)
        return (bas, takvim.date(byAdding: .day, value: 1, to: bas)!)
    }

    /// "Bugün", "Dün", öncesinde günün adı. Tarih yanındaki seçicide yazar.
    static func gunAdi(_ gun: Date, simdi: Date, takvim: Calendar = .current) -> String {
        let bugun = takvim.startOfDay(for: simdi)
        switch takvim.startOfDay(for: gun) {
        case bugun: return "Bugün"
        case takvim.date(byAdding: .day, value: -1, to: bugun): return "Dün"
        default: return TrTarih.metin(gun, "EEEE", takvim)
        }
    }

    /// Bir önceki gün başlayıp bu güne taşan vardiyalar da gelir.
    static func vardiyaSorguBasi(_ gunBasi: Date) -> Date { gunBasi.addingTimeInterval(-VardiyaZamani.enUzunVardiya) }

    /// Onay − oluşturma; biri yoksa ya da negatifse nil (ortalamaya girmez).
    static func yanitMs(_ c: Cagri) -> Int64? {
        guard let o = c.olusturma, let a = c.onaylanma else { return nil }
        let d = ms(a) - ms(o)
        return d >= 0 ? d : nil
    }

    init(cagrilar: [Cagri], vardiyalar: [KisiKaydi], bas: Date, son: Date, simdi: Date) {
        let bas = Self.ms(bas), son = Self.ms(son), simdi = Self.ms(simdi)
        let gunun = cagrilar.filter { $0.olusturma.map { (bas..<son).contains(Self.ms($0)) } ?? false }
        cagriSayisi = gunun.count

        let sabit = ["garson", "hesap", "siparis"]
        func sira(_ t: String) -> Int { sabit.firstIndex(of: t) ?? .max }
        tipler = Dictionary(grouping: gunun, by: \.tip).map { tip, liste in
            let yanitlar = liste.compactMap(Self.yanitMs)
            return Tip(tip: tip, sayi: liste.count, onaylanan: yanitlar.count, iptal: liste.filter { CagriDurumu.iptalMi($0.durum) }.count,
                       ortalamaMs: Self.ortalama(yanitlar), enUzunMs: yanitlar.max())
        }.sorted { (sira($0.tip), $0.tip) < (sira($1.tip), $1.tip) }

        let onaylar = Dictionary(grouping: gunun.filter { Self.yanitMs($0) != nil }, by: \.onaylayanUid)
        let kisininVardiyalari = Dictionary(grouping: vardiyalar.filter { $0.vardiya.baslangic != nil }, by: \.vardiya.garsonUid)
        let sinir = min(son, simdi)
        func kirp(_ a: Int64, _ b: Int64) -> Int64 { max(0, min(b, sinir) - max(a, bas)) }

        personel = Set(onaylar.keys).union(kisininVardiyalari.keys).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.compactMap { uid in
            let onay = onaylar[uid] ?? []
            var vardiya: Int64 = 0, mola: Int64 = 0
            let gunundekiler = (kisininVardiyalari[uid] ?? []).filter { k in
                let b = Self.ms(k.vardiya.baslangic!), s = k.vardiya.bitis.map(Self.ms) ?? simdi
                let parca = kirp(b, s)
                guard parca > 0 else { return false }
                vardiya += parca
                // Açık kalmış mola vardiyanın sonunda biter.
                for m in k.molalar { if let mb = m.baslangic { mola += kirp(Self.ms(mb), min(m.bitis.map(Self.ms) ?? s, s)) } }
                return true
            }
            guard !gunundekiler.isEmpty || !onay.isEmpty else { return nil }
            let ad = gunundekiler.map(\.vardiya.garsonAd).first { !$0.isEmpty } ?? onay.map(\.onaylayanAd).first { !$0.isEmpty } ?? uid
            return Personel(uid: uid, ad: ad, onay: onay.count, ortalamaMs: Self.ortalama(onay.compactMap(Self.yanitMs)), vardiyaMs: vardiya, molaMs: mola,
                            duzeltildi: gunundekiler.contains { $0.vardiya.duzeltildi }, acik: gunundekiler.contains { $0.vardiya.bitis == nil },
                            konumDogrulanmadi: gunundekiler.contains { $0.vardiya.konumDogrulanmadi })
        }.sorted { Ekip.adSirasi($0.ad, $0.uid, $1.ad, $1.uid) }
        eksik = cagrilar.count >= Self.cagriSiniri
    }

    /// "45 sn", "3 dk", "1 sa 5 dk"; yoksa "—".
    static func yanitMetni(_ ms: Int64?) -> String {
        guard let ms else { return "—" }
        return ms < 60_000 ? "\(max(0, ms) / 1000) sn" : sureMetni(ms)
    }

    static func sureMetni(_ ms: Int64) -> String { VardiyaSeridi.kisaSure(TimeInterval(ms / 1000)) }

    private static func ortalama(_ d: [Int64]) -> Int64? { d.isEmpty ? nil : d.reduce(0, +) / Int64(d.count) }

    /// Kotlin `Date.time` gibi aşağı yuvarlar; küçük pay Double'ın son basamak hatasını giderir.
    private static func ms(_ d: Date) -> Int64 { Int64((d.timeIntervalSince1970 * 1000 + 0.0005).rounded(.down)) }
}
