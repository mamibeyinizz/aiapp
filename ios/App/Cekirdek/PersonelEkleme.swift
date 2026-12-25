import Foundation

/// Yönetim sitesinin adresi (Android `AdminSite`). Şifre ve oturum anahtarı buraya gider: yalnız kendi alan adımız kabul edilir.
enum YonetimSitesi {
    static let varsayilan = "https://yonetim.qrmenuofficial.com"
    private static let alan = "qrmenuofficial.com"

    /// https + qrmenuofficial.com ya da alt alanı; port, kullanıcı bilgisi, sorgu reddedilir.
    static func temizle(_ ham: String?) -> String? {
        guard var v = ham?.trimmingCharacters(in: .whitespacesAndNewlines) else { return nil }
        while v.hasSuffix("/") { v.removeLast() }
        guard v.hasPrefix("https://"), !v.contains(where: { "?#\\".contains($0) || $0.isWhitespace }) else { return nil }
        let sunucu = v.dropFirst(8).prefix { $0 != "/" }.lowercased()
        guard sunucu == alan || sunucu.hasSuffix("." + alan) else { return nil }
        let parcalar = sunucu.split(separator: ".", omittingEmptySubsequences: false)
        return parcalar.allSatisfy { p in
            !p.isEmpty && p.first != "-" && p.last != "-" && p.unicodeScalars.allSatisfy { ("a"..."z").contains($0) || ("0"..."9").contains($0) || $0 == "-" }
        } ? v : nil
    }

    static func uc(_ taban: String?, _ yol: String) -> URL { URL(string: "\(temizle(taban) ?? varsayilan)/wp-json/qrservis/v1/\(yol)")! }
}

/// Uygulama → WordPress `/create-user` sözleşmesi (Android `WpKullaniciSozlesmesi` + `AppViewModel.addUser`).
/// Şifre ve oturum anahtarı yalnız istek gövdesindedir; günlüğe yazılmaz.
enum PersonelEkleme {
    static let kullaniciAdiIpucu = "3-32 karakter; küçük harf, rakam, nokta, tire ve alt çizgi."
    static let guncelle = "WP eklentisini güncelleyin: bu şubenin işletme kodu var, eklentiniz kodlu kullanıcı açmayı desteklemiyor. Hesap açılmadı."
    static let onaysiz = "WP eklentisini güncelleyin: eklenti işletme kodunu onaylamadı. Kullanıcı listesini kontrol edin."
    static let ulasilamiyor = "Yönetim sitesine ulaşılamıyor. Yöneticinize başvurun."
    static let mesgul = "Sunucu geçici olarak yanıt vermedi. Biraz sonra tekrar deneyin."
    static let baglantiYok = "Bağlantı hatası, tekrar deneyin"
    static let yanitsiz = "Sunucudan yanıt alınamadı; hesap açılmış olabilir. Ekip listesini kontrol edin, yoksa tekrar deneyin."
    static let genel = "Kullanıcı oluşturulamadı. Bilgileri kontrol edip tekrar deneyin."

    /// Kullanıcıya gösterilecek hata.
    struct Hata: Error, Equatable { var mesaj: String }

    /// Ağ katmanının bildirdiği hata: istek sunucuya ulaştı mı?
    enum GonderimHatasi: Error {
        case internetYok
        /// Bağlantı kurulamadı, istek gitmedi: yeniden denenebilir.
        case baglanamadi
        /// İstek gitmiş olabilir: yeniden DENENMEZ (çift hesap).
        case yanitsiz
    }

    struct Yanit { var kod: Int; var govde: Data }

    static func formHatasi(ad: String, kullaniciAdi: String, sifre: String) -> String? {
        if [ad, kullaniciAdi, sifre].contains(where: { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) { return "Lütfen tüm alanları doldurunuz." }
        return sifre.utf16.count < 6 ? "Şifre en az 6 karakter olmalı" : nil
    }

    static func istek(ad: String, kullaniciAdi: String, sifre: String, subeId: String, isletmeKodu: String?, rol: Rol = .garson) throws -> [String: String] {
        let kod = IsletmeKodu.normalize(isletmeKodu), kullanici = IsletmeKodu.normalize(kullaniciAdi)
        guard let eposta = try? IsletmeKodu.eposta(kullaniciAdi: kullanici, kod: kod) else { throw Hata(mesaj: "Kullanıcı adı ya da şubenin işletme kodu geçersiz.") }
        var a = ["sifre": sifre, "rol": rol.rawValue, "ad": ad.trimmingCharacters(in: .whitespacesAndNewlines), "branchId": subeId]
        if kod.isEmpty {
            a["kullaniciAdi"] = kullanici
        } else {
            a["kodluKullaniciAdi"] = kullanici
            a["isletmeKodu"] = kod
            a["eposta"] = eposta
        }
        return a
    }

    /// 502/503 (ters vekil sayfası) ve kurulamayan bağlantıda 1 sn, 2 sn sonra yeniden dener. 504 denenmez: istek işlenmiş olabilir.
    static func gonder(_ dene: () async throws -> Yanit, bekle: (Double) async -> Void) async throws -> Yanit {
        var deneme = 0
        while true {
            do {
                let y = try await dene()
                guard [502, 503].contains(y.kod), !jsonMu(y.govde) else { return y }
                if deneme == 2 { throw Hata(mesaj: mesgul) }
            } catch GonderimHatasi.baglanamadi {
                if deneme == 2 { throw Hata(mesaj: mesgul) }
            } catch GonderimHatasi.internetYok { throw Hata(mesaj: baglantiYok) } catch GonderimHatasi.yanitsiz { throw Hata(mesaj: yanitsiz) }
            deneme += 1
            await bekle(Double(deneme))
        }
    }

    /// Hesap açıldıysa sessizce döner. Kodlu şubede eklenti kodu ve e-postayı aynen onaylamadıkça başarı sayılmaz.
    static func degerlendir(istek: [String: String], _ y: Yanit) throws {
        let j = (try? JSONSerialization.jsonObject(with: y.govde)) as? [String: Any]
        let basarili = BelgeOku.mantiksal(j?["success"]) == true
        if basarili {
            guard let kod = istek["isletmeKodu"] else { return }
            guard j?["isletmeKodu"] as? String == kod, j?["email"] as? String == istek["eposta"] else { throw Hata(mesaj: onaysiz) }
            return
        }
        if (300..<400).contains(y.kod) || (y.kod == 404 && [nil, "rest_no_route"].contains(j?["code"] as? String)) { throw Hata(mesaj: ulasilamiyor) }
        if istek["isletmeKodu"] != nil, j?["isletmeKodu"] == nil { throw Hata(mesaj: guncelle) }
        let ham = ["msg", "message", "error"].lazy.compactMap { j?[$0] as? String }.first { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        throw Hata(mesaj: sunucuMesaji(ham))
    }

    /// Sunucu metni yalnız Türkçeyse gösterilir; İngilizce/teknik metin kullanıcıya sızmaz (Android `ErrorUtils.parseError`).
    static func sunucuMesaji(_ ham: String?) -> String {
        guard let ham else { return genel }
        let k = ham.lowercased()
        func var_(_ p: String...) -> Bool { p.contains { k.contains($0) } }
        if var_("network error", "failed to connect", "unavailable", "unable to resolve host") { return baglantiYok }
        if var_("too-many-requests", "too_many_requests", "too many requests") { return "Çok fazla deneme yapıldı, lütfen biraz bekleyin" }
        if var_("invalid-email", "invalid_email", "badly formatted") { return "Giriş bilgileri geçersiz" }
        if var_("permission_denied", "permission-denied", "insufficient permissions") { return "Erişim izniniz yok" }
        if var_("already_exists", "already-exists") { return "Bu kayıt zaten mevcut" }
        let turkce = ham.contains { "çÇğĞıİöÖşŞüÜ".contains($0) }
            || var_("hata", "olamaz", "oturum", "zaten", "yetki", "garson", "deneyin", "gerekli", "izni")
        return turkce ? ham : genel
    }

    private static func jsonMu(_ d: Data) -> Bool {
        String(decoding: d, as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines).hasPrefix("{")
    }
}
