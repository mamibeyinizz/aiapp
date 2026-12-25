import Foundation

/// Şubenin API anahtarı. Yazdırılınca, günlüğe düşünce ya da yansıtılınca değeri görünmez; değere yalnız `deger` ile ulaşılır.
struct GizliAnahtar: Equatable, CustomStringConvertible, CustomDebugStringConvertible, CustomReflectable {
    let deger: String

    var bos: Bool { deger.isEmpty }
    var description: String { "GizliAnahtar(gizli)" }
    var debugDescription: String { description }
    var customMirror: Mirror { Mirror(self, children: []) }

    static let uzunluk = 32
    static let alfabe = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789")

    /// Android biçimi: 32 harf/rakam. `SystemRandomNumberGenerator` Apple sistemlerinde kriptografik üreteçtir; seçim eşit olasılıklıdır.
    static func uret() -> GizliAnahtar { GizliAnahtar(deger: rastgele(uzunluk)) }

    static func rastgele(_ n: Int) -> String {
        var g = SystemRandomNumberGenerator()
        return String((0..<n).map { _ in alfabe.randomElement(using: &g)! })
    }
}

/// Admin'in gördüğü şube. Anahtar yalnız burada okunur; personel ve müdür ekranlarının `Sube`'sinde yoktur.
struct SubeKaydi: Identifiable, Equatable {
    var id: String
    var bilgi = Sube()
    var slug = ""
    var aktif = true
    var olusturma: Date?
    var anahtar = GizliAnahtar(deger: "")

    var ad: String { bilgi.ad.isEmpty ? "Adsız şube" : bilgi.ad }
    /// Kontrol açık ama koordinat yok: vardiyalar doğrulanmadan açılır (yeni şubenin ilk hali).
    var konumEksik: Bool { bilgi.konumKontrolu && bilgi.konum == nil }

    func kartAltYazisi(personel: Int) -> String { (slug.isEmpty ? "" : "@\(slug) · ") + "\(personel) kullanıcı" }

    var konumEtiketi: String { konumEksik ? "Konum girilmemiş" : bilgi.konumKontrolu ? "Konum kontrolü açık" : "Konum kontrolü kapalı" }

    /// En yeni üstte; tarihi olmayan eski kayıt sonda (Android onu hiç göstermiyor).
    static func sirala(_ s: [SubeKaydi]) -> [SubeKaydi] {
        s.sorted { a, b in
            a.olusturma == b.olusturma ? Ekip.adSirasi(a.ad, a.id, b.ad, b.id) : (a.olusturma ?? .distantPast) > (b.olusturma ?? .distantPast)
        }
    }
}

extension SubeKaydi {
    init(id: String, veri: [String: Any]) {
        self.init(id: id, bilgi: Sube(veri: veri), slug: BelgeOku.metin(veri["slug"]), aktif: BelgeOku.mantiksal(veri["aktif"]) ?? true,
                  olusturma: BelgeOku.zaman(veri, "createdAt"), anahtar: GizliAnahtar(deger: BelgeOku.metin(veri["apiKey"])))
    }
}

/// Şube adı ve slug'ının denetimi.
enum SubeFormu {
    /// Android `addBranch`: küçük harf, kırpılmış, boşluk yerine tire. "İ" düz "i" olur (Android görünmez bir nokta işareti bırakıyor).
    static func slug(_ s: String) -> String {
        kirp(s).replacingOccurrences(of: "İ", with: "i").lowercased().replacingOccurrences(of: " ", with: "-")
    }

    static func kirp(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }

    static func bosHatasi(ad: String, slug s: String) -> String? { kirp(ad).isEmpty || slug(s).isEmpty ? "Lütfen tüm alanları doldurun." : nil }

    /// Eklemede ve düzenlemede: başka bir şube aynı slug'ı ya da adı kullanıyor mu. `haric`: düzenlenen şube.
    static func cakisma(ad: String, slug s: String, haric: String? = nil, _ subeler: [SubeKaydi]) -> String? {
        let digerleri = subeler.filter { $0.id != haric }, yeni = slug(s)
        if digerleri.contains(where: { slug($0.slug) == yeni }) {
            return "Bu slug (\(yeni)) ile bir şube zaten mevcut. Lütfen farklı bir slug belirleyin."
        }
        return digerleri.contains { ayniAd($0.bilgi.ad, ad) } ? "Bu isimde (\(kirp(ad))) bir şube zaten mevcut. Lütfen farklı bir isim belirleyin." : nil
    }

    /// Büyük/küçük harf farkı aynı ad sayılır (Türkçe kuralıyla). Silme onayında yazılan ad da böyle karşılaştırılır.
    static func ayniAd(_ a: String, _ b: String) -> Bool {
        func duz(_ s: String) -> String { kirp(s).lowercased(with: Locale(identifier: "tr_TR")) }
        return duz(a) == duz(b)
    }
}

/// `users` belgesi, admin gözüyle: bütün roller. Rolü tanınmayan kayıt gizlenmez, düzenlenerek düzeltilebilir.
struct Kullanici: Identifiable, Equatable {
    var id: String
    var ad = ""
    var kullaniciAdi = ""
    var isletmeKodu = ""
    var rol: Rol?
    var subeId = ""
    var aktif = true
    var olusturma: Date?

    /// Personel ekranı, duyuru hedefi ve okunma listesi için.
    var uye: EkipUyesi {
        EkipUyesi(id: id, ad: ad, kullaniciAdi: kullaniciAdi, isletmeKodu: isletmeKodu, rol: rol ?? .garson, aktif: aktif, olusturma: olusturma)
    }
    var gorunenAd: String { uye.gorunenAd }
    var rolEtiketi: String { rol?.etiket ?? "Geçersiz rol" }
    var altYazi: String { "\(rolEtiketi) · \(uye.hesapEtiketi)" }

    /// Admin kendini ya da başka bir admini değiştiremez. `firestore.rules` bunu engellemiyor; denetim yalnız uygulamada.
    func degistirebilir(_ yapan: Profil) -> Bool { yapan.rol == .admin && rol != .admin && id != yapan.uid }

    /// Müdürler, garsonlar, mutfak/bar/komi, tanınmayan rol; her grupta ada göre.
    static func sirala(_ k: [Kullanici]) -> [Kullanici] {
        func sira(_ r: Rol?) -> Int { r.flatMap { Rol.allCases.firstIndex(of: $0) } ?? 99 }
        return k.sorted { a, b in
            sira(a.rol) == sira(b.rol) ? Ekip.adSirasi(a.gorunenAd, a.id, b.gorunenAd, b.id) : sira(a.rol) < sira(b.rol)
        }
    }
}

extension Kullanici {
    init(id: String, veri: [String: Any]) {
        self.init(id: id, ad: BelgeOku.metin(veri["ad"]), kullaniciAdi: BelgeOku.metin(veri["kullaniciAdi"]), isletmeKodu: BelgeOku.metin(veri["isletmeKodu"]),
                  rol: (veri["rol"] as? String).flatMap(Rol.init(rawValue:)), subeId: BelgeOku.metin(veri["branchId"]),
                  aktif: BelgeOku.mantiksal(veri["aktif"]) ?? true, olusturma: BelgeOku.zaman(veri, "createdAt"))
    }
}

/// Kullanıcı listesinin çipleri (Android `UserFilters`).
enum KullaniciSuzgeci: CaseIterable {
    case tumu, mudurler, garsonlar, saha, aktif, pasif

    private var ad: String {
        switch self {
        case .tumu: return "Tümü"
        case .mudurler: return "Müdürler"
        case .garsonlar: return "Garsonlar"
        case .saha: return "Mutfak/Bar/Komi"
        case .aktif: return "Aktif"
        case .pasif: return "Pasif"
        }
    }

    func icerir(_ k: Kullanici) -> Bool {
        switch self {
        case .tumu: return true
        case .mudurler: return k.rol == .mudur
        case .garsonlar: return k.rol == .garson
        case .saha: return [.mutfak, .bar, .komi].contains(k.rol)
        case .aktif: return k.aktif
        case .pasif: return !k.aktif
        }
    }

    /// Kimsesi olmayan rol çipi gösterilmez.
    static func cipler(_ k: [Kullanici]) -> [(suzgec: KullaniciSuzgeci, etiket: String)] {
        allCases.compactMap { s in
            let n = k.filter(s.icerir).count
            return n == 0 && [.mudurler, .garsonlar, .saha].contains(s) ? nil : (s, "\(s.ad) (\(n))")
        }
    }
}

/// Türkçe harfe duyarsız arama: "ayse yil" → "Ayşe Yılmaz" (Android `KullaniciArama`).
enum KullaniciArama {
    static func katla(_ s: String) -> String {
        s.replacingOccurrences(of: "ı", with: "i").folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US"))
    }

    static func suz(_ k: [Kullanici], _ sorgu: String) -> [Kullanici] {
        let parcalar = katla(sorgu).split(whereSeparator: \.isWhitespace).map { $0.drop { $0 == "@" } }.filter { !$0.isEmpty }
        guard !parcalar.isEmpty else { return k }
        return k.filter { u in
            let alan = katla("\(u.ad) \(u.kullaniciAdi) \(u.uye.hesapEtiketi)")
            return parcalar.allSatisfy { alan.contains($0) }
        }
    }
}

/// Toplu pasife alma: seçim kuralları ve sonuç metni.
enum TopluPasif {
    /// Seçiliyken listeden düşen, pasifleşen ya da admin yapılan kişi atlanır.
    static func hedefler(_ k: [Kullanici], secili: Set<String>, yapan: Profil) -> [Kullanici] {
        k.filter { secili.contains($0.id) && $0.aktif && $0.degistirebilir(yapan) }
    }

    static func soru(_ n: Int) -> String {
        "\(n) kullanıcı pasife alınacak. Çağrı, vardiya ve duyurulara erişemezler; geçmiş kayıtları korunur. Sonra tek tek yeniden aktif edebilirsiniz."
    }

    struct Sonuc: Equatable {
        var alinan = 0
        var alinamayan = 0
        var neden: String?

        var metin: String {
            guard alinamayan > 0 else { return "\(alinan) kullanıcı pasife alındı." }
            let son = "\(alinamayan) kullanıcı alınamadı (\(neden ?? "bilinmeyen hata")) ve hâlâ aktif."
            return alinan == 0 ? son : "\(alinan) kullanıcı pasife alındı, \(son)"
        }
    }
}
