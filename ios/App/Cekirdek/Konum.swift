import Foundation

struct Koordinat: Equatable {
    var enlem: Double
    var boylam: Double

    /// Metre (haversine). 150 m ölçeğinde Android'in elipsoit hesabından farkı 1 metrenin altındadır.
    func uzaklik(_ d: Koordinat) -> Double {
        let r = Double.pi / 180
        let a = pow(sin((d.enlem - enlem) * r / 2), 2) + cos(enlem * r) * cos(d.enlem * r) * pow(sin((d.boylam - boylam) * r / 2), 2)
        return 2 * 6_371_008.8 * asin(min(1, sqrt(a)))
    }
}

/// `branches` belgesinin personel ve müdür ekranlarında gereken alanları.
struct Sube: Equatable {
    var ad = ""
    var konumKontrolu = true
    var konum: Koordinat?
    var yaricap = 150.0
    var adres = ""
    var isletmeKodu: String?

    init(ad: String = "", konumKontrolu: Bool = true, konum: Koordinat? = nil, yaricap: Double = 150) {
        self.ad = ad
        self.konumKontrolu = konumKontrolu
        self.konum = konum
        self.yaricap = yaricap
    }

    init(veri: [String: Any]) {
        func sayi(_ alan: String) -> Double? { (veri[alan] as? NSNumber)?.doubleValue }
        ad = BelgeOku.metin(veri["ad"])
        konumKontrolu = BelgeOku.mantiksal(veri["locationCheckEnabled"]) ?? true
        if let e = sayi("lat"), let b = sayi("lng") { konum = Koordinat(enlem: e, boylam: b) }
        yaricap = sayi("radius") ?? 150
        adres = BelgeOku.metin(veri["address"])
        isletmeKodu = veri["isletmeKodu"] as? String
    }
}

/// Müdürün elle girdiği koordinat ve yarıçap (Android `BranchLocationScreen`).
enum KonumGirisi {
    static let yaricapAraligi = 20...5000

    /// Virgül ondalık ayırıcı sayılır; sınır dışı ya da sayı olmayan girdi nil.
    static func enlem(_ s: String) -> Double? { sayi(s, 90) }
    static func boylam(_ s: String) -> Double? { sayi(s, 180) }

    static func koordinat(enlem e: String, boylam b: String) -> Result<Koordinat, Hata> {
        guard let en = enlem(e) else { return .failure(Hata(mesaj: "Geçerli bir enlem değeri girin (-90 ile +90 arası)")) }
        guard let boy = boylam(b) else { return .failure(Hata(mesaj: "Geçerli bir boylam değeri girin (-180 ile +180 arası)")) }
        return .success(Koordinat(enlem: en, boylam: boy))
    }

    struct Hata: Error, Equatable { var mesaj: String }

    static func yaricap(_ s: String) -> Int? { Int(s.trimmingCharacters(in: .whitespaces)) }

    static func yaricapHatasi(_ s: String) -> String? {
        guard let r = yaricap(s) else { return "Yarıçap girin (metre)." }
        if r < yaricapAraligi.lowerBound { return "En az \(yaricapAraligi.lowerBound) m olmalı." }
        return r > yaricapAraligi.upperBound ? "En fazla \(yaricapAraligi.upperBound) m olabilir." : nil
    }

    static func metin(_ k: Koordinat) -> String { String(format: "%.5f, %.5f", locale: Locale(identifier: "en_US_POSIX"), k.enlem, k.boylam) }

    private static func sayi(_ s: String, _ sinir: Double) -> Double? {
        let t = s.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
        guard t.allSatisfy({ $0.isASCII && ($0.isNumber || ".-+".contains($0)) }), let d = Double(t), abs(d) <= sinir else { return nil }
        return d
    }
}

enum KonumIzni { case sorulmadi, verildi, reddedildi }

enum KonumHatasi: Error {
    /// Kullanıcı yalnız yaklaşık konum veriyor: şubede olup olmadığı anlaşılamaz, izin verilmemiş sayılır.
    case yaklasik
    case izinYok
    case alinamadi
}

@MainActor
protocol KonumServisi: AnyObject {
    var izin: KonumIzni { get }
    /// Sistem izin penceresi; kullanıcı yanıtlayınca döner.
    func izinIste() async -> KonumIzni
    /// Tek seferlik konum. Hatalar `KonumHatasi`.
    func konum(_ amac: KonumAmaci) async throws -> Koordinat
}

/// Yaklaşık konum açıkken tam konum istenirken gösterilen gerekçe (Info.plist anahtarı).
enum KonumAmaci: String, CaseIterable {
    case vardiya = "Vardiya"
    case subeKonumu = "SubeKonumu"
}

/// Vardiya başlatırken gösterilen konum penceresi.
enum KonumSorusu: Identifiable {
    /// İzin hiç sorulmadı: sistem penceresinden önce neden istendiği anlatılır.
    case aciklama
    /// İzin daha önce reddedildi: iOS pencereyi bir daha göstermez.
    case izinKapali

    var id: Self { self }

    /// Android `KonumAciklama.METIN` (ilk cümle).
    static let gerekce = "Vardiya başlatırken işyerinde olduğunuzu doğrulamak için konumunuz yalnız bu cihazda şube konumuyla karşılaştırılır; sunucuya gönderilmez ve saklanmaz."

    /// Sistem izin penceresi tek metin gösterir: garson ve müdür kullanımı birlikte anlatılır.
    static let sistemMetni = "\(gerekce) Müdür ya da yönetici, isterse bulunduğu yeri şubenin konumu olarak kaydedebilir."

    var metin: String {
        switch self {
        case .aciklama:
            return "\(Self.gerekce) Vardiya kaydına yalnız sonuç yazılır. İzin vermezseniz vardiya yine açılır, kayda \"konum doğrulanmadı\" yazılır."
        case .izinKapali:
            return "Konum izni kapalı. Vardiyayı konumsuz başlatırsanız kayda \"konum doğrulanmadı\" yazılır. İzni Ayarlar'dan açabilirsiniz."
        }
    }
}
