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

/// `branches` belgesinin personel ekranlarında gereken alanları.
struct Sube: Equatable {
    var ad = ""
    var konumKontrolu = true
    var konum: Koordinat?
    var yaricap = 150.0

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
    func konum() async throws -> Koordinat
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

    var metin: String {
        switch self {
        case .aciklama:
            return "\(Self.gerekce) Vardiya kaydına yalnız sonuç yazılır. İzin vermezseniz vardiya yine açılır, kayda \"konum doğrulanmadı\" yazılır."
        case .izinKapali:
            return "Konum izni kapalı. Vardiyayı konumsuz başlatırsanız kayda \"konum doğrulanmadı\" yazılır. İzni Ayarlar'dan açabilirsiniz."
        }
    }
}
