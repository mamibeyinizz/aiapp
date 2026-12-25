import Foundation

/// Müdür > Ekip: personel, açık vardiyalar, unutulan vardiyayı kapatma, garson ekleme, silme.
@MainActor
final class EkipModel: ObservableObject {
    @Published private(set) var uyeler: [EkipUyesi] = []
    @Published private(set) var acikVardiyalar: [String: Vardiya] = [:]
    /// İki dinleyici de yanıtlamadan liste gösterilmez: yoksa vardiyadaki kişi "Vardiyada değil" görünür.
    @Published private(set) var yuklendi = false
    @Published private(set) var serit: VeriHatasi?
    @Published private(set) var islemde: Set<String> = []
    @Published var bildirim: String?

    let arkaUc: MudurUclari
    let profil: Profil
    /// Admin aynı ekranı yalnız okur: ekleme ve silme Kullanıcılar bölümünde, vardiya kapatma müdürdedir.
    var saltOkunur: Bool { profil.rol == .admin }
    private let seritDurumu: SeritDurumu
    private let saat: () -> Date
    private let bekle: (Double) async -> Void
    private var bitir: [String: DinlemeyiBitir] = [:]
    private var geldi: Set<String> = []

    init(arkaUc: MudurUclari, profil: Profil, cevrimdisiGecikmesi: TimeInterval = 5, saat: @escaping () -> Date = Date.init,
         bekle: @escaping (Double) async -> Void = { try? await Task.sleep(nanoseconds: UInt64($0 * 1_000_000_000)) }) {
        self.arkaUc = arkaUc
        self.profil = profil
        self.saat = saat
        self.bekle = bekle
        seritDurumu = SeritDurumu(gecikme: cevrimdisiGecikmesi)
        seritDurumu.degisti = { [weak self] in self?.serit = $0 }
    }

    func baslat() {
        guard !profil.subeId.isEmpty else { return }
        if bitir["ekip"] == nil {
            bitir["ekip"] = arkaUc.ekibiDinle(subeId: profil.subeId) { [weak self] s in self?.isle("ekip", s) { $0.uyeler = $1; $0.sirala() } }
        }
        if bitir["vardiya"] == nil {
            bitir["vardiya"] = arkaUc.acikVardiyalariDinle(subeId: profil.subeId) { [weak self] s in
                self?.isle("vardiya", s) { $0.acikVardiyalar = Ekip.acikVardiyalar($1); $0.sirala() }
            }
        }
    }

    func durdur() {
        bitir.values.forEach { $0() }
        bitir = [:]
        seritDurumu.durdur()
    }

    func tekrarDene() {
        for ad in seritDurumu.sifirla() { bitir.removeValue(forKey: ad)?() }
        baslat()
    }

    private func isle<T: Collection>(_ kaynak: String, _ s: Result<Anlik<T>, VeriHatasi>, _ uygula: (EkipModel, T) -> Void) {
        switch s {
        case .success(let a):
            // Boş önbellek "ekip yok" demek değildir: sunucu yanıtı beklenir.
            if !a.onbellekten || !a.deger.isEmpty {
                uygula(self, a.deger)
                geldi.insert(kaynak)
                if !yuklendi, geldi.count == 2 { yuklendi = true }
            }
            seritDurumu.geldi(kaynak, onbellekten: a.onbellekten)
        case .failure(let h): seritDurumu.hata(kaynak, h)
        }
    }

    private func sirala() { uyeler = Ekip.sirala(uyeler, acikVardiyalar) }

    // MARK: İşlemler

    /// Unutulan vardiyayı kapatır; hata metni döner (nil: oldu).
    func vardiyayiKapat(_ v: Vardiya, bitis: Date) async -> String? {
        let simdi = saat()
        guard UnutulmusVardiya.kapatilabilir(v, simdi: simdi) else { return "Yalnız 12 saati geçen açık vardiya kapatılabilir." }
        if let h = UnutulmusVardiya.hata(v, bitis: bitis, simdi: simdi) { return h }
        do {
            try await arkaUc.vardiyayiKapat(v, bitis: UnutulmusVardiya.sunucuSaati(bitis, simdi: simdi) ? nil : bitis,
                                            uid: profil.uid, ad: String((profil.ad.isEmpty ? "Müdür" : profil.ad).prefix(100)))
            bildirim = "Vardiya kapatıldı."
            return nil
        } catch { return VeriHatasi.donustur(error).islemMesaji("Vardiya kapatılamadı.") }
    }

    func sil(_ u: EkipUyesi) async {
        guard islemde.insert(u.id).inserted else { return }
        defer { islemde.remove(u.id) }
        do {
            try await arkaUc.personeliSil(uid: u.id)
            bildirim = "Personel silindi."
        } catch { bildirim = VeriHatasi.donustur(error).islemMesaji("Kullanıcı silinemedi.") }
    }

    /// WordPress yoluyla hesap açar; hata metni döner (nil: oldu). Müdür yalnız garson, admin müdür de ekler; şube `profil.subeId`dir.
    func garsonEkle(ad: String, kullaniciAdi: String, sifre: String, rol: Rol = .garson) async -> String? {
        guard rol == .garson || (rol == .mudur && profil.rol == .admin) else { return "Bu rolde kullanıcı ekleyemezsiniz." }
        if let h = PersonelEkleme.formHatasi(ad: ad, kullaniciAdi: kullaniciAdi, sifre: sifre) { return h }
        guard !profil.subeId.isEmpty else { return "Şube bilgisi bulunamadı." }
        do {
            guard let anahtar = await arkaUc.oturumAnahtari(), !anahtar.isEmpty else { throw PersonelEkleme.Hata(mesaj: "Oturum bulunamadı") }
            let kod: String?
            do { kod = try await arkaUc.subeKaydi(subeId: profil.subeId).isletmeKodu } catch {
                throw PersonelEkleme.Hata(mesaj: VeriHatasi.donustur(error).islemMesaji("Şube bilgisi okunamadı, tekrar deneyin."))
            }
            let istek = try PersonelEkleme.istek(ad: ad, kullaniciAdi: kullaniciAdi, sifre: sifre, subeId: profil.subeId, isletmeKodu: kod, rol: rol)
            let adres = YonetimSitesi.uc(await arkaUc.yonetimSitesi(), "create-user")
            let govde = try JSONSerialization.data(withJSONObject: istek.merging(["idToken": anahtar]) { a, _ in a })
            let yanit = try await PersonelEkleme.gonder({ try await self.arkaUc.wpGonder(adres, govde) }, bekle: bekle)
            try PersonelEkleme.degerlendir(istek: istek, yanit)
            bildirim = "\(profil.rol == .admin ? "Kullanıcı" : "Garson") başarıyla oluşturuldu."
            return nil
        } catch { return (error as? PersonelEkleme.Hata)?.mesaj ?? PersonelEkleme.genel }
    }
}

/// Gezinme yolunda taşınabilsin: kimliği nesnenin kendisidir.
extension EkipModel: Hashable {
    nonisolated static func == (a: EkipModel, b: EkipModel) -> Bool { a === b }
    nonisolated func hash(into h: inout Hasher) { h.combine(ObjectIdentifier(self)) }
}

/// Bir kişinin vardiya kayıtları ve brüt/mola/net toplamı.
@MainActor
final class KisiModel: ObservableObject {
    @Published private(set) var donem = Donem.bugun
    /// Seçili dönemin kayıtları, en yeni üstte.
    @Published private(set) var kayitlar: [KisiKaydi] = []
    @Published private(set) var ozet = KisiOzeti([])
    @Published private(set) var yuklendi = false
    @Published private(set) var hata: VeriHatasi?

    let uye: EkipUyesi
    private let arkaUc: MudurUclari
    private let subeId: String
    private let saat: () -> Date
    private var vardiyalar: [Vardiya]?
    /// Molalar yalnız gösterilen dönem için okunur; biten vardiyanınki yeniden okunmaz.
    private var molalar: [String: [Mola]] = [:]
    private var istekNo = 0

    init(arkaUc: MudurUclari, uye: EkipUyesi, subeId: String, saat: @escaping () -> Date = Date.init) {
        self.arkaUc = arkaUc
        self.uye = uye
        self.subeId = subeId
        self.saat = saat
    }

    func sec(_ d: Donem) async {
        guard d != donem else { return }
        donem = d
        await yukle()
    }

    func yenile() async {
        vardiyalar = nil
        molalar = [:]
        await yukle()
    }

    func yukle() async {
        istekNo += 1
        let no = istekNo
        hata = nil
        yuklendi = false
        do {
            let hepsi: [Vardiya]
            if let v = vardiyalar { hepsi = v } else { hepsi = try await arkaUc.kisininVardiyalari(uid: uye.id, subeId: subeId) }
            guard no == istekNo else { return }
            vardiyalar = hepsi
            let secilen = hepsi.filter { v in (v.baslangic ?? v.bitis).map { donem.icerir($0, simdi: saat()) } ?? false }
                .sorted { ($0.baslangic ?? $0.bitis!) > ($1.baslangic ?? $1.bitis!) }
            let yeni = try await arkaUc.molalariOku(secilen.map(\.id).filter { molalar[$0] == nil })
            guard no == istekNo else { return }
            molalar.merge(yeni) { $1 }
            kayitlar = secilen.map { KisiKaydi(vardiya: $0, molalar: molalar[$0.id] ?? []) }
            ozet = KisiOzeti(kayitlar)
            yuklendi = true
        } catch {
            guard no == istekNo else { return }
            hata = VeriHatasi.donustur(error)
        }
    }
}
