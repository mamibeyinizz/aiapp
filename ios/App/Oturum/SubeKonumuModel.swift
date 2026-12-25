import Foundation

/// Müdür > Şube Konumu: nokta haritadan, GPS'ten ya da elle seçilir; Kaydet'e basılana kadar hiçbir şey yazılmaz.
@MainActor
final class SubeKonumuModel: ObservableObject {
    @Published private(set) var sube: Sube?
    @Published private(set) var hata: VeriHatasi?
    @Published private(set) var secim: Koordinat?
    @Published var yaricap = "150"
    @Published private(set) var gpsSuruyor = false
    @Published private(set) var kaydediliyor = false
    /// Konum izni kapalı: GPS çalışmaz; harita ve elle giriş çalışmaya devam eder.
    @Published private(set) var izinKapali = false
    @Published var bildirim: String?

    private let arkaUc: MudurUclari
    private let konum: KonumServisi
    private let profil: Profil

    init(arkaUc: MudurUclari, konum: KonumServisi, profil: Profil) {
        self.arkaUc = arkaUc
        self.konum = konum
        self.profil = profil
    }

    var degisti: Bool { secim != sube?.konum || KonumGirisi.yaricap(yaricap).map(Double.init) != sube?.yaricap }

    func yukle() async {
        hata = nil
        do {
            let s = try await arkaUc.subeKaydi(subeId: profil.subeId)
            sube = s
            secim = s.konum
            yaricap = "\(Int(s.yaricap.rounded()))"
        } catch { hata = VeriHatasi.donustur(error) }
    }

    func sec(_ k: Koordinat) { secim = k }

    /// Elle girilen koordinat; hata metni döner (nil: oldu).
    func elleSec(enlem: String, boylam: String) -> String? {
        switch KonumGirisi.koordinat(enlem: enlem, boylam: boylam) {
        case .success(let k): secim = k; return nil
        case .failure(let h): return h.mesaj
        }
    }

    func gpsKullan() async {
        guard !gpsSuruyor else { return }
        gpsSuruyor = true
        defer { gpsSuruyor = false }
        let izin = await konum.izinIste()
        izinKapali = izin != .verildi
        guard !izinKapali else { return }
        do { secim = try await konum.konum(.subeKonumu) } catch KonumHatasi.yaklasik {
            bildirim = "Tam konum verilmedi. Haritadan seçin ya da koordinat girin."
        } catch KonumHatasi.izinYok { izinKapali = true } catch {
            bildirim = "Konum alınamadı. Haritadan seçin ya da koordinat girin."
        }
    }

    func kaydet() async {
        guard !kaydediliyor else { return }
        guard let k = secim else { bildirim = "Önce şubenin konumunu seçin."; return }
        guard KonumGirisi.yaricapHatasi(yaricap) == nil, let r = KonumGirisi.yaricap(yaricap) else { bildirim = KonumGirisi.yaricapHatasi(yaricap); return }
        kaydediliyor = true
        defer { kaydediliyor = false }
        do {
            let tasindi = k != sube?.konum
            try await arkaUc.subeKonumunuKaydet(k, yaricap: r, adresiSil: tasindi, kaydeden: profil)
            sube?.konum = k
            sube?.yaricap = Double(r)
            sube?.konumKontrolu = true
            if tasindi { sube?.adres = "" }
            bildirim = "Şube konumu güncellendi"
        } catch { bildirim = VeriHatasi.donustur(error).islemMesaji("Konum güncellenemedi.") }
    }
}
