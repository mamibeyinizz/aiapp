import Foundation

/// Müdürün şubesindeki personel (`users` belgesi).
struct EkipUyesi: Identifiable, Hashable {
    var id: String
    var ad = ""
    var kullaniciAdi = ""
    var isletmeKodu = ""
    var rol = Rol.garson
    var aktif = true
    var olusturma: Date?

    static let roller: [Rol] = [.garson, .mutfak, .bar, .komi]

    var gorunenAd: String { ad.isEmpty ? kullaniciAdi : ad }
    /// Kodlu hesapta "mehmet @kafeadi", kodsuzda "@mehmet".
    var hesapEtiketi: String { isletmeKodu.isEmpty ? "@\(kullaniciAdi)" : IsletmeKodu.gosterim(kullaniciAdi: kullaniciAdi, kod: isletmeKodu) }
}

extension EkipUyesi {
    /// Ekip dışı rol (müdür, admin) nil.
    init?(id: String, veri: [String: Any]) {
        guard let rol = (veri["rol"] as? String).flatMap(Rol.init(rawValue:)), Self.roller.contains(rol) else { return nil }
        self.init(id: id, ad: BelgeOku.metin(veri["ad"]), kullaniciAdi: BelgeOku.metin(veri["kullaniciAdi"]),
                  isletmeKodu: BelgeOku.metin(veri["isletmeKodu"]), rol: rol,
                  aktif: BelgeOku.mantiksal(veri["aktif"]) ?? true, olusturma: BelgeOku.zaman(veri, "createdAt"))
    }
}

/// Ekip listesinin sırası ve metinleri (Android `TeamRoster`).
enum Ekip {
    enum Durum: Int { case vardiyada, molada, degil }

    static func durum(_ v: Vardiya?) -> Durum { v.map { $0.molada ? .molada : .vardiyada } ?? .degil }

    /// Kişi başına açık vardiya; ikisi açıksa en son başlayan.
    static func acikVardiyalar(_ v: [Vardiya]) -> [String: Vardiya] {
        Dictionary(v.filter { !$0.garsonUid.isEmpty }.map { ($0.garsonUid, $0) }) {
            ($0.baslangic ?? .distantPast) >= ($1.baslangic ?? .distantPast) ? $0 : $1
        }
    }

    /// Vardiyadakiler, moladakiler, diğerleri; her grupta Türkçe alfabe.
    static func sirala(_ uyeler: [EkipUyesi], _ acik: [String: Vardiya]) -> [EkipUyesi] {
        uyeler.sorted { a, b in
            let da = durum(acik[a.id]).rawValue, db = durum(acik[b.id]).rawValue
            return da != db ? da < db : adSirasi(a.gorunenAd, a.id, b.gorunenAd, b.id)
        }
    }

    static func adSirasi(_ a: String, _ aId: String, _ b: String, _ bId: String) -> Bool {
        switch a.compare(b, options: [.caseInsensitive], range: nil, locale: Locale(identifier: "tr_TR")) {
        case .orderedAscending: return true
        case .orderedDescending: return false
        case .orderedSame: return aId < bId
        }
    }

    /// Vardiyada: "2 sa 15 dk". Süre okunamıyorsa ya da akla yatkın değilse nil.
    static func gecenSure(_ v: Vardiya, simdi: Date) -> String? {
        guard let b = v.molada ? v.molaBaslangic : v.baslangic, simdi >= b else { return nil }
        let s = simdi.timeIntervalSince(b)
        return s > (v.molada ? KisiKaydi.enUzunMola : VardiyaZamani.enUzunVardiya) ? nil : VardiyaSeridi.kisaSure(s)
    }

    static func rozet(_ v: Vardiya?, simdi: Date) -> String {
        guard let v else { return "Vardiyada değil" }
        let sure = gecenSure(v, simdi: simdi).map { " · \($0)" } ?? ""
        return (v.molada ? "Molada" : "Vardiyada") + sure
    }

    /// "Mehmet, Garson, vardiyada, 3 sa 12 dk"; unutulan vardiyada kehribar rengin karşılığı sözle de söylenir.
    static func erisimEtiketi(_ u: EkipUyesi, _ v: Vardiya?, simdi: Date) -> String {
        let durumu = v.map { $0.molada ? "molada" : "vardiyada" } ?? "vardiyada değil"
        return [u.gorunenAd, u.rol.etiket, durumu, v.flatMap { gecenSure($0, simdi: simdi) },
                UnutulmusVardiya.kapatilabilir(v, simdi: simdi) ? "vardiya 12 saati geçti" : nil,
                v?.konumDogrulanmadi == true ? Vardiya.konumEtiketi.lowercased(with: Locale(identifier: "tr_TR")) : nil, u.aktif ? nil : "hesap pasif"]
            .compactMap { $0 }.joined(separator: ", ")
    }
}

/// 12 saati geçen açık vardiyayı müdürün kapatması (kural `managerClosesForgottenShift`).
enum UnutulmusVardiya {
    static let esik: TimeInterval = 12 * 3600
    /// Bitiş "şimdi"ye bu kadar yakınsa sunucu saati yazılır: telefon saati ilerideyse kural reddetmesin.
    static let simdiPayi: TimeInterval = 120

    static func kapatilabilir(_ v: Vardiya?, simdi: Date) -> Bool {
        guard let v, v.acik, v.bitis == nil, let b = v.baslangic else { return false }
        return simdi.timeIntervalSince(b) >= esik
    }

    /// Öneri: başlangıç + 8 saat; süren mola daha geç başladıysa molanın başlangıcı. Şimdiyi geçmez.
    static func onerilenBitis(_ v: Vardiya, simdi: Date) -> Date {
        guard let b = v.baslangic else { return simdi }
        return min(max(b.addingTimeInterval(8 * 3600), acikMola(v) ?? b), simdi)
    }

    static func hata(_ v: Vardiya, bitis: Date, simdi: Date) -> String? {
        if let b = v.baslangic, bitis <= b { return "Bitiş, başlangıçtan sonra olmalı." }
        if bitis > simdi { return "Bitiş şimdiden sonra olamaz." }
        if let m = acikMola(v), bitis < m { return "Bitiş, açık molanın başlangıcından önce olamaz." }
        return nil
    }

    static func sunucuSaati(_ bitis: Date, simdi: Date) -> Bool { simdi.timeIntervalSince(bitis) < simdiPayi }

    private static func acikMola(_ v: Vardiya) -> Date? { v.molada ? v.molaBaslangic : nil }
}

/// Bir vardiya ve molaları: kişi detayı kartı ve toplamlar.
struct KisiKaydi: Identifiable, Equatable {
    static let enUzunMola: TimeInterval = 24 * 3600

    var vardiya: Vardiya
    var molalar: [Mola] = []
    var id: String { vardiya.id }

    /// Toplama giren süre: giriş ve çıkışı olan, 0–30 saat arası vardiya.
    var gecerliSure: TimeInterval? {
        guard let b = vardiya.baslangic, let s = vardiya.bitis else { return nil }
        let d = s.timeIntervalSince(b)
        return (0...VardiyaZamani.enUzunVardiya).contains(d) ? d : nil
    }

    var suruyor: Bool { vardiya.acik && vardiya.bitis == nil && vardiya.baslangic != nil }

    /// Kartın "Toplam" satırı.
    var toplamMetni: String {
        guard let b = vardiya.baslangic else { return "Giriş kaydı yok" }
        if suruyor { return "Devam ediyor" }
        guard let s = vardiya.bitis else { return "Çıkış kaydı yok" }
        if s < b { return "Hatalı kayıt: zaman sırası bozuk" }
        return VardiyaZamani.ayrintiliSure(s.timeIntervalSince(b)) ?? "Hatalı kayıt: 30 saatten uzun"
    }

    var cikisMetni: String { vardiya.bitis.map { TrTarih.metin($0, "d MMMM yyyy · HH:mm") } ?? (suruyor ? "Devam ediyor" : "Kayıt yok") }

    static func molaSuresi(_ m: Mola) -> TimeInterval? {
        guard let b = m.baslangic, let s = m.bitis else { return nil }
        let d = s.timeIntervalSince(b)
        return (0...enUzunMola).contains(d) ? d : nil
    }

    static func molaMetni(_ m: Mola) -> String {
        guard let b = m.baslangic else { return "Mola başlangıcı okunamadı" }
        let bas = TrTarih.metin(b, "d MMMM · HH:mm")
        guard let s = m.bitis else { return "\(bas) → Devam ediyor" }
        let sure = s < b ? "Hatalı kayıt: zaman sırası bozuk"
            : molaSuresi(m).flatMap(VardiyaZamani.ayrintiliSure) ?? "Hatalı kayıt: 24 saatten uzun"
        return "\(bas) → \(GoreliZaman.saat(s)) (\(sure))"
    }
}

/// Brüt / mola / net. Android toplama girmeyen vardiyanın molasını da düşüyor; burada yalnız sayılan vardiyaların molası düşülür.
struct KisiOzeti: Equatable {
    var brut: TimeInterval = 0
    var mola: TimeInterval = 0
    /// Süren ya da süresi hatalı olduğu için toplama girmeyen kayıt sayısı.
    var haric = 0
    var net: TimeInterval { max(0, brut - mola) }

    init(_ kayitlar: [KisiKaydi]) {
        for k in kayitlar {
            guard let s = k.gecerliSure else { haric += 1; continue }
            brut += s
            mola += k.molalar.compactMap(KisiKaydi.molaSuresi).reduce(0, +)
        }
    }

    /// Android `formatReportTotal`.
    static func toplam(_ s: TimeInterval) -> String {
        s <= 0 ? "0 dk" : (s < 60 ? VardiyaZamani.birDakikadanKisa : VardiyaSeridi.kisaSure(s))
    }
}
