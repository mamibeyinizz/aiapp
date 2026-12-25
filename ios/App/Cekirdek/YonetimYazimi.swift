import Foundation

/// Bir admin işleminin bütün yazmaları. Denetim kaydıyla birlikte TEK toplu yazmada gider: kayıtsız değişiklik ya da değişikliksiz kayıt olmaz.
/// API anahtarı yalnız `alanlar` içinde `GizliAnahtar` olarak taşınır; denetim metnine hiç girmez.
struct YonetimYazimi {
    enum Islem {
        case ekle(String, [String: Any])
        case guncelle(String, [String: Any])
        case sil(String)
    }

    /// Yazılırken sunucu saatine çevrilir.
    enum Damga { case sunucuSaati }

    /// Toplu yazma başına en çok yazım; denetim kaydı dahil.
    static let enCokYazim = 400

    var yapan: Profil
    /// Denetim kaydının şubesi.
    var subeId: String
    var baslik: String
    var ayrinti: String
    var islemler: [Islem]

    var yazimSayisi: Int { islemler.count + 1 }
}

// MARK: Şube

extension YonetimYazimi {
    private init(_ yapan: Profil, _ s: SubeKaydi, _ baslik: String, _ ayrinti: String, _ alanlar: [String: Any]) {
        self.init(yapan: yapan, subeId: s.id, baslik: baslik, ayrinti: ayrinti, islemler: [.guncelle("branches/\(s.id)", alanlar)])
    }

    static func subeEkle(ad: String, slug: String, yapan: Profil) -> YonetimYazimi {
        let ad = SubeFormu.kirp(ad), slug = SubeFormu.slug(slug), id = GizliAnahtar.rastgele(20)
        return .init(yapan: yapan, subeId: id, baslik: "Şube Oluşturuldu", ayrinti: "Şube: \(ad) (\(slug))", islemler: [.ekle("branches/\(id)", [
            "ad": ad, "slug": slug, "apiKey": GizliAnahtar.uret(), "locationCheckEnabled": true, "aktif": true, "createdAt": Damga.sunucuSaati,
        ])])
    }

    static func subeDuzenle(_ s: SubeKaydi, ad: String, slug: String, yapan: Profil) -> YonetimYazimi {
        let ad = SubeFormu.kirp(ad), slug = SubeFormu.slug(slug)
        return .init(yapan, s, "Şube Bilgisi Güncellendi", "Ad: \(ad), Slug: \(slug)", ["ad": ad, "slug": slug])
    }

    static func subeAktif(_ s: SubeKaydi, _ aktif: Bool, yapan: Profil) -> YonetimYazimi {
        .init(yapan, s, "Şube Durumu Değiştirildi", aktif ? "Şube aktif edildi" : "Şube pasife alındı", ["aktif": aktif])
    }

    static func konumKontrolu(_ s: SubeKaydi, _ acik: Bool, yapan: Profil) -> YonetimYazimi {
        .init(yapan, s, "GPS Kısıtı Güncellendi", acik ? "GPS kısıtı açıldı" : "GPS kısıtı kapatıldı", ["locationCheckEnabled": acik])
    }

    static func anahtarYenile(_ s: SubeKaydi, yapan: Profil) -> YonetimYazimi {
        .init(yapan, s, "API Anahtarı Yenilendi", "API anahtarı yönetici tarafından yenilendi.", ["apiKey": GizliAnahtar.uret()])
    }

    /// Yalnız şube belgesi: kullanıcılar, çağrılar, vardiyalar ve duyurular kalır.
    static func subeSil(_ s: SubeKaydi, kullanici n: Int, yapan: Profil) -> YonetimYazimi {
        .init(yapan: yapan, subeId: s.id, baslik: "Şube Silindi", ayrinti: "Şube: \(s.ad) (\(s.slug)). Kalan kullanıcı kaydı: \(n).", islemler: [.sil("branches/\(s.id)")])
    }
}

// MARK: Kullanıcı (kendisi ya da başka bir admin hedefse nil)

extension YonetimYazimi {
    static func kullaniciDuzenle(_ k: Kullanici, ad: String, rol: Rol?, yapan: Profil) -> YonetimYazimi? {
        guard k.degistirebilir(yapan) else { return nil }
        let ad = SubeFormu.kirp(ad)
        var alanlar: [String: Any] = ["ad": ad]
        var ayrinti = "Kullanıcı: \(ad) (\(k.kullaniciAdi))"
        if let rol, rol != k.rol {
            guard rol == .mudur || rol == .garson else { return nil }
            alanlar["rol"] = rol.rawValue
            ayrinti += ", Rol: \(k.rolEtiketi) → \(rol.etiket)"
        }
        return .init(yapan: yapan, subeId: k.subeId, baslik: "Kullanıcı Güncellendi", ayrinti: ayrinti, islemler: [.guncelle("users/\(k.id)", alanlar)])
    }

    static func kullaniciAktif(_ k: Kullanici, _ aktif: Bool, yapan: Profil) -> YonetimYazimi? {
        guard k.degistirebilir(yapan) else { return nil }
        return .init(yapan: yapan, subeId: k.subeId, baslik: aktif ? "Kullanıcı Aktif Edildi" : "Kullanıcı Pasife Alındı",
                     ayrinti: "Kullanıcı: \(k.gorunenAd) (\(k.kullaniciAdi))", islemler: [.guncelle("users/\(k.id)", ["aktif": aktif])])
    }

    /// Yalnız `users` belgesi: giriş hesabı istemciden silinemez.
    static func kullaniciSil(_ k: Kullanici, yapan: Profil) -> YonetimYazimi? {
        guard k.degistirebilir(yapan) else { return nil }
        return .init(yapan: yapan, subeId: k.subeId, baslik: "Kullanıcı Silindi", ayrinti: "Kullanıcı: \(k.gorunenAd) (\(k.kullaniciAdi))", islemler: [.sil("users/\(k.id)")])
    }

    /// Her parça kendi denetim kaydıyla en çok 400 yazım; parçalar birbirinden bağımsızdır.
    static func topluPasif(_ hedefler: [Kullanici], subeId: String, yapan: Profil) -> [YonetimYazimi] {
        let izinli = hedefler.filter { $0.aktif && $0.degistirebilir(yapan) }, boy = enCokYazim - 1
        return stride(from: 0, to: izinli.count, by: boy).map { i in
            let parca = izinli[i..<min(i + boy, izinli.count)]
            return .init(yapan: yapan, subeId: subeId, baslik: "Toplu Pasife Alma", ayrinti: "\(parca.count) kullanıcı: " + parca.map(\.kullaniciAdi).joined(separator: ", "),
                         islemler: parca.map { .guncelle("users/\($0.id)", ["aktif": false]) })
        }
    }
}

// MARK: Duyuru (gönderme: `YeniDuyuru`)

extension YonetimYazimi {
    private init(_ yapan: Profil, _ d: Duyuru, _ baslik: String, _ islem: Islem) {
        self.init(yapan: yapan, subeId: d.subeId, baslik: baslik, ayrinti: "Başlık: \(d.baslik)", islemler: [islem])
    }

    static func duyuruDuzenle(_ d: Duyuru, baslik: String, metin: String, yapan: Profil) -> YonetimYazimi {
        var yeni = d
        yeni.baslik = YeniDuyuru.kirp(baslik)
        return .init(yapan, yeni, "Duyuru Düzenlendi", .guncelle("announcements/\(d.id)", ["title": yeni.baslik, "message": YeniDuyuru.kirp(metin)]))
    }

    static func duyuruPasif(_ d: Duyuru, yapan: Profil) -> YonetimYazimi { .init(yapan, d, "Duyuru Pasifleştirildi", .guncelle("announcements/\(d.id)", ["active": false])) }

    static func duyuruSil(_ d: Duyuru, yapan: Profil) -> YonetimYazimi { .init(yapan, d, "Duyuru Silindi", .sil("announcements/\(d.id)")) }
}
