import Foundation

/// `announcements` belgesi (Android `Announcement`).
struct Duyuru: Identifiable, Equatable {
    var id: String
    var subeId = ""
    var hedefSubeId = ""
    var gonderenUid = ""
    var gonderenAd = ""
    var gonderenRol = "mudur"
    /// all_staff | all | branch | user
    var hedefTipi = "all"
    var hedefUid = ""
    var hedefAd = ""
    var baslik = ""
    var metin = ""
    var olusturma: Date?
    var okuyanlar: [String] = []

    /// Android `Roles.isManagementAnnouncement`.
    var yonetimden: Bool {
        gonderenRol == Rol.admin.rawValue || hedefTipi == "all_staff" || (subeId == "all" && gonderenRol != Rol.mudur.rawValue)
    }

    var kaynak: String { yonetimden ? "Yönetim" : "Müdür" }
    var gonderen: String { gonderenAd.isEmpty ? (yonetimden ? "Yönetim (Admin)" : "Şube Müdürü") : gonderenAd }

    func okundu(_ uid: String) -> Bool { okuyanlar.contains(uid) }

    /// Garson/mutfak/bar/komi bu duyuruyu görür mü.
    func bana(uid: String, subeId benim: String) -> Bool {
        switch hedefTipi {
        case "all_staff", "all": return true
        case "branch" where subeId == benim || hedefSubeId == benim || subeId == "all": return true
        default: return !uid.isEmpty && hedefUid == uid
        }
    }

    /// Birden çok sorgunun sonuçları: tekrarsız, yalnız bana gelenler, en yeni üstte.
    static func birlestir(_ parcalar: [[Duyuru]], uid: String, subeId: String) -> [Duyuru] {
        var gorulen = Set<String>()
        return parcalar.joined()
            .filter { gorulen.insert($0.id).inserted && $0.bana(uid: uid, subeId: subeId) }
            .sorted { ($0.olusturma ?? .distantPast) > ($1.olusturma ?? .distantPast) }
    }

    /// Rozet: 9'dan büyük sayılar "9+".
    static func rozet(_ n: Int) -> String { n > 9 ? "9+" : "\(n)" }
    static func zilAciklamasi(_ n: Int) -> String { n > 0 ? "Duyurular, \(n) okunmamış" : "Duyurular" }
}

extension Duyuru {
    init(id: String, veri: [String: Any]) {
        func dolu(_ alan: String) -> String? { veri[alan] == nil || veri[alan] is NSNull ? nil : BelgeOku.metin(veri[alan]) }
        self.init(id: id)
        subeId = dolu("branchId") ?? ""
        hedefSubeId = dolu("targetBranchId") ?? subeId
        gonderenUid = dolu("senderUid") ?? ""
        gonderenAd = dolu("senderName") ?? ""
        hedefAd = dolu("targetUserName") ?? ""
        gonderenRol = dolu("senderRole") ?? "mudur"
        hedefTipi = dolu("targetType") ?? "all"
        hedefUid = dolu("targetUserUid") ?? dolu("targetUserId") ?? ""
        baslik = dolu("title") ?? ""
        metin = dolu("message") ?? ""
        olusturma = veri["createdAt"] as? Date
        okuyanlar = (veri["readUids"] as? [Any] ?? []).compactMap { $0 as? String }
    }
}

/// Gönderilen duyuruyu kim okudu (Android `AnnouncementReads`).
struct DuyuruOkunma: Equatable {
    struct Kisi: Identifiable, Equatable {
        var id: String
        var ad: String
    }

    var okudu: [Kisi]
    var okumadi: [Kisi]
    var etiket: String { "\(okudu.count)/\(okudu.count + okumadi.count) okudu" }

    /// Pasif ya da duyurudan sonra eklenen kişi yalnız okuduysa sayılır.
    init(_ d: Duyuru, ekip: [EkipUyesi]) {
        let kisiler: [Kisi]
        if d.hedefTipi == "user", !d.hedefUid.isEmpty {
            let ad = ekip.first { $0.id == d.hedefUid }?.gorunenAd ?? (d.hedefAd.isEmpty ? "Seçili personel" : d.hedefAd)
            kisiler = [Kisi(id: d.hedefUid, ad: ad)]
        } else {
            kisiler = ekip.filter { u in
                guard u.id != d.gonderenUid else { return false }
                if d.okundu(u.id) { return true }
                guard u.aktif else { return false }
                guard let duyuru = d.olusturma, let uye = u.olusturma else { return true }
                return uye <= duyuru
            }.map { Kisi(id: $0.id, ad: $0.gorunenAd) }
        }
        let sirali = kisiler.sorted { Ekip.adSirasi($0.ad, $0.id, $1.ad, $1.id) }
        okudu = sirali.filter { d.okundu($0.id) }
        okumadi = sirali.filter { !d.okundu($0.id) }
    }
}

/// Gönderilecek duyuru. Müdür yalnız kendi şubesini ya da ekibinden birini hedefler; admin'de `gonderen.subeId` hedef şubedir.
struct YeniDuyuru: Equatable {
    static let baslikSiniri = 80
    static let metinSiniri = 1000

    /// Admin bütün şubelere gönderirken şube yerine.
    static let herkes = "all"

    var gonderen: Profil
    var subeAd: String
    /// nil: şubenin bütün personeli.
    var hedef: EkipUyesi?
    var baslik: String
    var metin: String

    static func hata(baslik: String, metin: String) -> String? {
        if kirp(baslik).isEmpty || kirp(metin).isEmpty { return "Duyuru başlığı ve mesajı boş bırakılamaz." }
        if kirp(baslik).count > baslikSiniri { return "Başlık en fazla \(baslikSiniri) karakter olabilir." }
        return kirp(metin).count > metinSiniri ? "Mesaj en fazla \(metinSiniri) karakter olabilir." : nil
    }

    static func kirp(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// `createdAt` dışında belgenin bütün alanları.
    var alanlar: [String: Any] {
        [
            "branchId": gonderen.subeId, "branchName": subeAd,
            "senderUid": gonderen.uid, "senderName": gonderen.ad.isEmpty ? (gonderen.rol == .admin ? "Yönetici (Admin)" : "Şube Müdürü") : gonderen.ad, "senderRole": gonderen.rol.rawValue,
            "targetType": hedefTipi, "targetBranchId": gonderen.subeId, "targetBranchName": subeAd,
            "targetUserUid": hedef?.id ?? "", "targetUserId": hedef?.id ?? "", "targetUserName": hedef?.gorunenAd ?? "",
            "title": Self.kirp(baslik), "message": Self.kirp(metin), "active": true, "readUids": [String](),
        ]
    }

    private var hedefTipi: String { hedef != nil ? "user" : gonderen.subeId == Self.herkes ? "all_staff" : "branch" }

    var denetimMetni: String {
        "Başlık: \(Self.kirp(baslik)) | Hedef: \(hedefTipi) (\(hedef?.gorunenAd ?? subeAd))"
    }
}

/// Admin duyuru ekranı: hedef ve okuması beklenenler.
enum DuyuruHedefi: Equatable {
    case herkes
    case sube(String)
    case kisi(String)
}

extension Duyuru {
    /// Bir şubenin duyuruları: o şubeye, oradaki bir kişiye ya da herkese gönderilenler.
    func subede(_ id: String) -> Bool { subeId == id || hedefSubeId == id || subeId == YeniDuyuru.herkes }

    func hedefEtiketi(_ subeler: [SubeKaydi]) -> String {
        if hedefTipi == "user" { return "Personel: \(hedefAd.isEmpty ? "Seçili personel" : hedefAd)" }
        if hedefTipi == "all_staff" || subeId == YeniDuyuru.herkes { return "Tüm Şubeler" }
        return "Şube: \(subeler.first { $0.id == subeId }?.ad ?? "Silinmiş şube")"
    }

    /// Yönetim duyurusunu müdürler de okur; müdürün kendi duyurusunu yalnız ekibi. Adminler sayılmaz.
    func kitle(_ kullanicilar: [Kullanici]) -> [EkipUyesi] {
        let herkese = hedefTipi == "all_staff" || subeId == YeniDuyuru.herkes
        return kullanicilar.filter { k in
            guard let rol = k.rol, rol != .admin, herkese || k.subeId == subeId else { return false }
            return rol != .mudur || yonetimden
        }.map(\.uye)
    }
}
