import Foundation

/// Müdürün gönderdiği duyurular: gönderme, düzenleme, pasifleştirme.
@MainActor
final class GonderilenlerModel: ObservableObject {
    @Published private(set) var duyurular: [Duyuru] = []
    @Published private(set) var yuklendi = false
    @Published private(set) var serit: VeriHatasi?
    @Published var bildirim: String?

    private let arkaUc: ArkaUc
    private let profil: Profil
    private let seritDurumu: SeritDurumu
    private var bitir: DinlemeyiBitir?

    init(arkaUc: ArkaUc, profil: Profil, cevrimdisiGecikmesi: TimeInterval = 5) {
        self.arkaUc = arkaUc
        self.profil = profil
        seritDurumu = SeritDurumu(gecikme: cevrimdisiGecikmesi)
        seritDurumu.degisti = { [weak self] in self?.serit = $0 }
    }

    func baslat() {
        guard bitir == nil else { return }
        bitir = arkaUc.gonderilenleriDinle(uid: profil.uid) { [weak self] s in
            guard let self else { return }
            switch s {
            case .success(let a):
                if !a.onbellekten || !a.deger.isEmpty {
                    duyurular = a.deger
                    if !yuklendi { yuklendi = true }
                }
                seritDurumu.geldi("duyuru", onbellekten: a.onbellekten)
            case .failure(let h): seritDurumu.hata("duyuru", h)
            }
        }
    }

    func durdur() {
        bitir?()
        bitir = nil
        seritDurumu.durdur()
    }

    func tekrarDene() {
        durdur()
        _ = seritDurumu.sifirla()
        baslat()
    }

    /// `hedef` nil: şubenin bütün personeli. Hata metni döner (nil: oldu).
    func gonder(hedef: EkipUyesi?, baslik: String, metin: String) async -> String? {
        if let h = YeniDuyuru.hata(baslik: baslik, metin: metin) { return h }
        guard !profil.subeId.isEmpty else { return "Şube yetkiniz bulunamadı." }
        do {
            let sube = try? await arkaUc.subeyiOku(subeId: profil.subeId)
            let ad = sube?.ad ?? ""
            try await arkaUc.duyuruGonder(YeniDuyuru(gonderen: profil, subeAd: ad.isEmpty ? "Şubem" : ad, hedef: hedef, baslik: baslik, metin: metin))
            bildirim = "Duyuru gönderildi"
            return nil
        } catch { return VeriHatasi.donustur(error).islemMesaji("Duyuru gönderilemedi. İnternet bağlantınızı kontrol edip tekrar deneyin.") }
    }

    func duzenle(_ d: Duyuru, baslik: String, metin: String) async -> String? {
        if let h = YeniDuyuru.hata(baslik: baslik, metin: metin) { return h }
        do {
            try await arkaUc.duyuruyuDuzenle(id: d.id, baslik: YeniDuyuru.kirp(baslik), metin: YeniDuyuru.kirp(metin))
            bildirim = "Duyuru güncellendi"
            return nil
        } catch { return VeriHatasi.donustur(error).islemMesaji("Duyuru güncellenemedi.") }
    }

    func pasiflestir(_ d: Duyuru) async {
        do {
            try await arkaUc.duyuruyuPasiflestir(id: d.id)
            bildirim = "Duyuru pasifleştirildi"
        } catch { bildirim = VeriHatasi.donustur(error).islemMesaji("Duyuru pasifleştirilemedi.") }
    }
}
