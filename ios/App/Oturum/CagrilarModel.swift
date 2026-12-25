import Foundation

/// Garsonun ve müdürün canlı çağrı listesi: dinleyici, görünür satırlar, onay, iptal, çağrı sesi ve kendi işlem geçmişi.
@MainActor
final class CagrilarModel: ObservableObject {
    @Published private(set) var satirlar: [CanliSatir] = []
    @Published private(set) var yuklendi = false
    @Published private(set) var serit: VeriHatasi?
    @Published private(set) var islemde: Set<String> = []
    @Published var onayOlayi: CagriGecisleri.Onay?
    @Published var bildirim: String?

    private let arkaUc: ArkaUc
    private let profil: Profil
    private let cevrimdisiGecikmesi: UInt64
    private let saat: () -> Date
    private let uyarici: CagriUyarici?
    private let depo: UserDefaults
    private static let gizlemeAnahtari = "cagri.gizleme"
    /// Müdürün "Onaylananları gizle" anı; Android gibi yalnız bu cihazda tutulur.
    private var gizleme: Date?
    /// Çağrı sesi bu andan sonra oluşan çağrılar için çalar; nil: ses kapalı.
    private var sesBaslangici: Date?
    @Published private(set) var cagrilar: [Cagri] = []
    private var gecisler = CagriGecisleri()
    private var hatalar: [String: VeriHatasi] = [:]
    private var bitir: [String: DinlemeyiBitir] = [:]
    private var pencere: Date?
    private var tik: Task<Void, Never>?
    private var cevrimdisi: Task<Void, Never>?

    init(arkaUc: ArkaUc, profil: Profil, uyarici: CagriUyarici? = nil, cevrimdisiGecikmesi: TimeInterval = 5,
         depo: UserDefaults = .standard, saat: @escaping () -> Date = Date.init) {
        self.arkaUc = arkaUc
        self.profil = profil
        self.uyarici = uyarici
        self.cevrimdisiGecikmesi = UInt64(cevrimdisiGecikmesi * 1_000_000_000)
        self.depo = depo
        self.saat = saat
        if profil.rol == .mudur { gizleme = depo.object(forKey: Self.gizlemeAnahtari) as? Date }
    }

    /// O ana kadar onaylanan/iptal edilenler canlı listeden kalkar; sunucuya yazılmaz, geçmiş etkilenmez.
    func onaylananlariGizle() {
        gizleme = saat()
        depo.set(gizleme, forKey: Self.gizlemeAnahtari)
        satirlariYenile()
        bildirim = "Onaylanan çağrılar gizlendi."
    }

    /// Ekran açılınca ve uygulama öne gelince çağrılır; açık dinleyiciyi yeniden kurmaz (24 saatlik pencere kaydıysa hariç).
    func baslat() {
        guard !profil.subeId.isEmpty else { return }
        if bitir["cagrilar"] == nil || pencere != CagriDurumu.canliPencereBaslangici(saat()) { cagrilariDinle() }
        satirlariYenile()
    }

    func durdur() {
        bitir.values.forEach { $0() }
        bitir = [:]
        tik?.cancel()
        cevrimdisi?.cancel()
        sesiAyarla(acik: false)
    }

    /// Vardiya açık ve molada değilken çağrı sesi çalar. Vardiya başlamadan önce bekleyen çağrılar ses çıkarmaz.
    func sesiAyarla(acik: Bool) {
        guard acik != (sesBaslangici != nil) else { return }
        sesBaslangici = acik ? saat() : nil
        uyariyiGuncelle()
    }

    func arkaPlanda(_ evet: Bool) { uyarici?.duraklat = evet }

    private func uyariyiGuncelle(haric: String? = nil) {
        guard let bas = sesBaslangici else { uyarici?.guncelle([]); return }
        uyarici?.guncelle(cagrilar.filter { $0.id != haric && $0.durum == CagriDurumu.bekliyor }.map {
            .init(id: $0.id, tip: $0.tip, uyarilabilir: $0.olusturma.map { $0 >= bas } ?? false)
        })
    }

    func gecmis(yalnizBugun: Bool) -> [Cagri] {
        IslemGecmisi.benim(cagrilar, uid: profil.uid, ad: profil.ad, yalnizBugun: yalnizBugun, simdi: saat())
    }

    func tekrarDene() {
        for ad in hatalar.keys { bitir.removeValue(forKey: ad)?() }
        hatalar = [:]
        serit = nil
        baslat()
    }

    private func cagrilariDinle() {
        bitir.removeValue(forKey: "cagrilar")?()
        let bas = CagriDurumu.canliPencereBaslangici(saat())
        pencere = bas
        bitir["cagrilar"] = arkaUc.cagrilariDinle(subeId: profil.subeId, baslangic: bas) { [weak self] sonuc in
            guard let self else { return }
            switch sonuc {
            case .success(let anlik):
                hataBildir("cagrilar", nil)
                baglantiyiIzle(anlik.onbellekten)
                if let onay = gecisler.isle(anlik.cagrilar, simdi: saat()) { onayOlayi = onay }
                if cagrilar != anlik.cagrilar { cagrilar = anlik.cagrilar }
                if !yuklendi { yuklendi = true }
                satirlariYenile()
                uyariyiGuncelle()
            case .failure(let h): hataBildir("cagrilar", h)
            }
        }
    }

    /// Firestore çevrimdışıyken hata vermez, eski listeyi gösterir. Garson yeni çağrı gelmediğini sanmasın diye
    /// sunucuyla eşitlenemeyen durum birkaç saniye sürerse "Bağlantı yok" şeridi çıkar.
    private func baglantiyiIzle(_ onbellekten: Bool) {
        if !onbellekten {
            cevrimdisi?.cancel()
            cevrimdisi = nil
            hataBildir("baglanti", nil)
        } else if cevrimdisi == nil {
            cevrimdisi = Task { [weak self, cevrimdisiGecikmesi] in
                try? await Task.sleep(nanoseconds: cevrimdisiGecikmesi)
                if !Task.isCancelled { self?.hataBildir("baglanti", .ag) }
            }
        }
    }

    private func hataBildir(_ kaynak: String, _ hata: VeriHatasi?) {
        hatalar[kaynak] = hata
        let yeni = VeriHatasi.enOnemli(hatalar.values)
        if serit != yeni { serit = yeni }
    }

    /// Satırlar yalnız değiştiyse yayınlanır. Saniyelik tik, yalnız ekranda 20 sn sonra düşecek kapanmış çağrı varken çalışır.
    private func satirlariYenile() {
        let gorunen = CanliCagrilar.gorunenler(cagrilar, gorulme: gecisler.gorulme, simdi: saat(), gizleme: gizleme)
        let yeni = CanliCagrilar.grupla(CanliCagrilar.sirala(gorunen))
        if yeni != satirlar { satirlar = yeni }
        tik?.cancel()
        guard gorunen.contains(where: { CagriDurumu.kapandi($0.durum) }) else { return }
        tik = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            if !Task.isCancelled { self?.satirlariYenile() }
        }
    }

    // MARK: Yazma

    func onayla(_ c: Cagri) async {
        await yaz(c, varsayilan: "Çağrı onaylanamadı.", onEk: "Çağrı onaylanamadı: ") {
            try await self.arkaUc.cagriyiOnayla(id: c.id, uid: self.profil.uid, ad: self.profil.ad)
        }
    }

    func iptalEt(_ c: Cagri, neden: String) async {
        let n = neden.trimmingCharacters(in: .whitespacesAndNewlines)
        guard c.siparisMi, !n.isEmpty else { return }
        let oldu = await yaz(c, varsayilan: "Sipariş iptal edilemedi.", onEk: "") {
            try await self.arkaUc.siparisiIptalEt(id: c.id, neden: n, uid: self.profil.uid, ad: self.profil.ad)
        }
        if oldu { bildirim = "Sipariş iptal edildi" }
    }

    /// Çift dokunma koruması: aynı çağrının yazması sürerken ikincisi yok sayılır.
    @discardableResult
    private func yaz(_ c: Cagri, varsayilan: String, onEk: String, _ islem: () async throws -> Void) async -> Bool {
        guard islemde.insert(c.id).inserted else { return false }
        defer { islemde.remove(c.id) }
        do {
            try await islem()
            uyariyiGuncelle(haric: c.id)  // son bekleyen onaylandıysa ses hemen susar
            return true
        } catch {
            let h = VeriHatasi.donustur(error)
            // Kurallar yalnız 'bekliyor' çağrıyı değiştirir: başkası önce davrandıysa red "izin" hatası olarak gelir.
            let baskasiAldi = h == .izin && !cagrilar.contains { $0.id == c.id && $0.durum == CagriDurumu.bekliyor }
            bildirim = baskasiAldi ? "Bu çağrı zaten işleme alınmış." : onEk + h.islemMesaji(varsayilan)
            return false
        }
    }
}
