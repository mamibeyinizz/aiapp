import Foundation

/// Kişiye gelen duyurular ve okundu işareti.
@MainActor
final class DuyurularModel: ObservableObject {
    @Published private(set) var duyurular: [Duyuru] = []
    @Published private(set) var yuklendi = false
    @Published private(set) var serit: VeriHatasi?

    let uid: String
    private let arkaUc: ArkaUc
    private let subeId: String
    private var bitir: DinlemeyiBitir?
    private var isaretlenen: Set<String> = []

    init(arkaUc: ArkaUc, profil: Profil) {
        self.arkaUc = arkaUc
        uid = profil.uid
        subeId = profil.subeId
    }

    /// Müdürün "Yönetim" listesi: admin'den gelenler (kendisinin ve başka müdürün gönderdikleri hariç).
    var yonetimden: [Duyuru] { duyurular.filter(\.yonetimden) }
    var okunmamisYonetim: Int { yonetimden.lazy.filter { !$0.okundu(self.uid) }.count }

    var okunmamis: Int { duyurular.lazy.filter { !$0.okundu(self.uid) }.count }

    func baslat() {
        guard bitir == nil else { return }
        bitir = arkaUc.duyurulariDinle(uid: uid, subeId: subeId) { [weak self] sonuc in
            guard let self else { return }
            switch sonuc {
            case .success(let d):
                if duyurular != d { duyurular = d }
                if !yuklendi { yuklendi = true }
                if serit != nil { serit = nil }
            case .failure(let h): serit = h
            }
        }
    }

    func durdur() {
        bitir?()
        bitir = nil
    }

    func tekrarDene() {
        durdur()
        serit = nil
        baslat()
    }

    /// Yazma başarısızsa duyuru okunmamış kalır; yeniden açılınca tekrar denenir.
    func okunduYap(_ d: Duyuru) async {
        guard !d.okundu(uid), isaretlenen.insert(d.id).inserted else { return }
        try? await arkaUc.duyuruyuOkunduYap(id: d.id, uid: uid)
        isaretlenen.remove(d.id)
    }
}
