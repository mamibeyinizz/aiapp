import Foundation

/// `announcements` belgesi (Android `Announcement`).
struct Duyuru: Identifiable, Equatable {
    var id: String
    var subeId = ""
    var hedefSubeId = ""
    var gonderenAd = ""
    var gonderenRol = "mudur"
    /// all_staff | all | branch | user
    var hedefTipi = "all"
    var hedefUid = ""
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
        gonderenAd = dolu("senderName") ?? ""
        gonderenRol = dolu("senderRole") ?? "mudur"
        hedefTipi = dolu("targetType") ?? "all"
        hedefUid = dolu("targetUserUid") ?? dolu("targetUserId") ?? ""
        baslik = dolu("title") ?? ""
        metin = dolu("message") ?? ""
        olusturma = veri["createdAt"] as? Date
        okuyanlar = (veri["readUids"] as? [Any] ?? []).compactMap { $0 as? String }
    }
}
