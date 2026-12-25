import Foundation

/// Müdür > Gün Sonu Raporu (salt okunur).
@MainActor
final class GunRaporuModel: ObservableObject {
    @Published private(set) var gun: Date
    @Published private(set) var rapor: GunRaporu?
    @Published private(set) var hata: VeriHatasi?

    private let arkaUc: MudurUclari
    private let subeId: String
    private let saat: () -> Date
    private var istekNo = 0

    init(arkaUc: MudurUclari, profil: Profil, saat: @escaping () -> Date = Date.init) {
        self.arkaUc = arkaUc
        subeId = profil.subeId
        self.saat = saat
        gun = GunRaporu.gun(saat()).bas
    }

    var bugunMu: Bool { gun == GunRaporu.gun(saat()).bas }
    var gunAdi: String { GunRaporu.gunAdi(gun, simdi: saat()) }

    func sec(_ an: Date) async {
        let yeni = min(GunRaporu.gun(an).bas, GunRaporu.gun(saat()).bas)
        guard yeni != gun else { return }
        gun = yeni
        await yukle()
    }

    func kaydir(_ gunSayisi: Int) async {
        if let d = Calendar.current.date(byAdding: .day, value: gunSayisi, to: gun) { await sec(d) }
    }

    func yukle() async {
        istekNo += 1
        let no = istekNo
        rapor = nil
        hata = nil
        let g = GunRaporu.gun(gun)
        do {
            async let cagrilar = arkaUc.gununCagrilari(subeId: subeId, bas: g.bas, son: g.son)
            let vardiyalar = try await arkaUc.vardiyalariOku(subeId: subeId, bas: GunRaporu.vardiyaSorguBasi(g.bas), son: g.son)
            // Molası okunamayan vardiya "molasız" sayılmaz: rapor hata verir (Android sessizce 0 yazıyordu).
            let molalar = try await arkaUc.molalariOku(vardiyalar.map(\.id))
            let c = try await cagrilar
            guard no == istekNo else { return }
            rapor = GunRaporu(cagrilar: c, vardiyalar: vardiyalar.map { KisiKaydi(vardiya: $0, molalar: molalar[$0.id] ?? []) }, bas: g.bas, son: g.son, simdi: saat())
        } catch {
            guard no == istekNo else { return }
            hata = VeriHatasi.donustur(error)
        }
    }
}
