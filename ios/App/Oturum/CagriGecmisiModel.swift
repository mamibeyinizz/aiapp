import Foundation

/// Müdürün çağrı geçmişi: 50'lik sayfalar.
@MainActor
final class CagriGecmisiModel: ObservableObject {
    @Published private(set) var donem = Donem.bugun
    @Published private(set) var cagrilar: [Cagri] = []
    @Published private(set) var yuklendi = false
    @Published private(set) var yukleniyor = false
    @Published private(set) var hata: VeriHatasi?

    private let arkaUc: MudurUclari
    private let subeId: String
    private let saat: () -> Date
    private var devam: Any?
    private var istekNo = 0
    private var sonYukleme: Date?

    init(arkaUc: MudurUclari, profil: Profil, saat: @escaping () -> Date = Date.init) {
        self.arkaUc = arkaUc
        subeId = profil.subeId
        self.saat = saat
    }

    /// Sekme her açıldığında çağrılır; yarım dakikadan yeni liste yeniden okunmaz.
    func gorundu() async {
        if let s = sonYukleme, hata == nil, saat().timeIntervalSince(s) < 30 { return }
        await yenile()
    }

    func sec(_ d: Donem) async {
        guard d != donem else { return }
        donem = d
        cagrilar = []
        yuklendi = false
        await yenile()
    }

    func yenile() async {
        devam = nil
        await yukle(ilk: true)
    }

    /// Listenin sonuna 5 satır kala sonraki sayfa istenir.
    func satirGorundu(_ c: Cagri) async {
        guard devam != nil, !yukleniyor, hata == nil, cagrilar.suffix(5).contains(where: { $0.id == c.id }) else { return }
        await yukle(ilk: false)
    }

    func tekrarDene() async { await yukle(ilk: cagrilar.isEmpty || devam == nil) }

    /// Süzgeç hızlı değişirse geç gelen eski yanıt atılır.
    private func yukle(ilk: Bool) async {
        guard !subeId.isEmpty else { hata = .diger; return }
        istekNo += 1
        let no = istekNo
        yukleniyor = true
        hata = nil
        let a = donem.aralik(simdi: saat())
        do {
            let s = try await arkaUc.cagriGecmisi(subeId: subeId, bas: a.bas, son: a.son, devam: ilk ? nil : devam)
            guard no == istekNo else { return }
            let bilinen = ilk ? [] : Set(cagrilar.map(\.id))
            cagrilar = (ilk ? [] : cagrilar) + s.cagrilar.filter { !bilinen.contains($0.id) }
            devam = s.devam
            yuklendi = true
            if ilk { sonYukleme = saat() }
        } catch {
            guard no == istekNo else { return }
            hata = VeriHatasi.donustur(error)
        }
        yukleniyor = false
    }
}
