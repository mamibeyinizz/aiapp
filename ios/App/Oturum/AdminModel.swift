import Foundation

/// Admin'in bütün ekranlarının verisi ve işlemleri: şubeler, kullanıcılar, duyurular.
@MainActor
final class AdminModel: ObservableObject {
    @Published private(set) var subeler: [SubeKaydi] = []
    @Published private(set) var kullanicilar: [Kullanici] = []
    @Published private(set) var duyurular: [Duyuru] = []
    /// Şubeler ve kullanıcılar birlikte: yoksa şube kartı ve silme penceresi "0 kullanıcı" derdi.
    @Published private(set) var yuklendi = false
    @Published private(set) var duyurularYuklendi = false
    @Published private(set) var serit: VeriHatasi?
    /// İşlemi süren şube, kullanıcı ve duyuru kimlikleri.
    @Published private(set) var islemde: Set<String> = []
    @Published var bildirim: String?

    let arkaUc: ArkaUc
    let profil: Profil
    private let seritDurumu: SeritDurumu
    private var bitir: [String: DinlemeyiBitir] = [:]
    private var geldi: Set<String> = []
    private static let toplu = "toplu"

    init(arkaUc: ArkaUc, profil: Profil, cevrimdisiGecikmesi: TimeInterval = 5) {
        self.arkaUc = arkaUc
        self.profil = profil
        seritDurumu = SeritDurumu(gecikme: cevrimdisiGecikmesi)
        seritDurumu.degisti = { [weak self] in self?.serit = $0 }
    }

    // MARK: Dinleyiciler

    func baslat() {
        if bitir["sube"] == nil {
            bitir["sube"] = arkaUc.subeleriDinle { [weak self] s in self?.isle("sube", s) { if $0.subeler != $1 { $0.subeler = $1 } } }
        }
        if bitir["kullanici"] == nil {
            bitir["kullanici"] = arkaUc.kullanicilariDinle { [weak self] s in self?.isle("kullanici", s) { if $0.kullanicilar != $1 { $0.kullanicilar = $1 } } }
        }
        if bitir["duyuru"] == nil {
            bitir["duyuru"] = arkaUc.butunDuyurulariDinle { [weak self] s in self?.isle("duyuru", s) { if $0.duyurular != $1 { $0.duyurular = $1 } } }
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

    private func isle<T: Collection>(_ kaynak: String, _ s: Result<Anlik<T>, VeriHatasi>, _ uygula: (AdminModel, T) -> Void) {
        switch s {
        case .success(let a):
            // Sunucunun kabul etmediği kendi yazmamız gösterilmez; boş önbellek de "kayıt yok" demek değildir.
            if !a.yazmaBekliyor, !a.onbellekten || !a.deger.isEmpty {
                uygula(self, a.deger)
                geldi.insert(kaynak)
                if !yuklendi, geldi.isSuperset(of: ["sube", "kullanici"]) { yuklendi = true }
                if !duyurularYuklendi, kaynak == "duyuru" { duyurularYuklendi = true }
            }
            seritDurumu.geldi(kaynak, onbellekten: a.onbellekten)
        case .failure(let h): seritDurumu.hata(kaynak, h)
        }
    }

    // MARK: Türetilenler

    func sube(_ id: String) -> SubeKaydi? { subeler.first { $0.id == id } }

    /// Şubenin kullanıcıları; adminler yönetilemediği için listede yok.
    func kullanicilar(_ subeId: String) -> [Kullanici] { kullanicilar.filter { $0.subeId == subeId && $0.rol != .admin } }

    func duyurular(_ subeId: String?) -> [Duyuru] { subeId.map { id in duyurular.filter { $0.subede(id) } } ?? duyurular }

    // MARK: Şube

    /// Hata metni döner (nil: oldu); aşağıdaki form işlemlerinin hepsi böyle.
    func subeEkle(ad: String, slug: String) async -> String? {
        if let h = await subeDenetimi(ad: ad, slug: slug, haric: nil, "Şube kontrolü yapılamadı.") { return h }
        return await yap("yeni-sube", .subeEkle(ad: ad, slug: slug, yapan: profil), "Şube başarıyla oluşturuldu.", "Şube eklenemedi.")
    }

    func subeDuzenle(_ s: SubeKaydi, ad: String, slug: String) async -> String? {
        if let h = await subeDenetimi(ad: ad, slug: slug, haric: s.id, "Güncelleme başarısız.") { return h }
        return await yap(s.id, .subeDuzenle(s, ad: ad, slug: slug, yapan: profil), "Şube güncellendi.", "Güncelleme başarısız.")
    }

    /// Çakışma sunucudaki güncel listeye göre denetlenir. İki admin aynı anda kaydederse kural bunu engellemez.
    private func subeDenetimi(ad: String, slug: String, haric: String?, _ olmadi: String) async -> String? {
        if let h = SubeFormu.bosHatasi(ad: ad, slug: slug) { return h }
        do { return SubeFormu.cakisma(ad: ad, slug: slug, haric: haric, try await arkaUc.subeleriOku()) } catch {
            return VeriHatasi.donustur(error).islemMesaji(olmadi)
        }
    }

    func subeAktif(_ s: SubeKaydi, _ aktif: Bool) async {
        await bildir(s.id, .subeAktif(s, aktif, yapan: profil), aktif ? "Şube aktif edildi" : "Şube pasife alındı", "Şube durumu güncellenemedi.")
    }

    func konumKontrolu(_ s: SubeKaydi, _ acik: Bool) async {
        await bildir(s.id, .konumKontrolu(s, acik, yapan: profil), acik ? "Konum kontrolü açıldı" : "Konum kontrolü kapatıldı", "Konum doğrulama ayarı güncellenemedi.")
    }

    func anahtarYenile(_ s: SubeKaydi) async {
        await bildir(s.id, .anahtarYenile(s, yapan: profil), "API anahtarı yenilendi.", "API anahtarı yenilenemedi.")
    }

    func subeSil(_ s: SubeKaydi, yazilanAd: String) async -> String? {
        guard SubeFormu.ayniAd(yazilanAd, s.ad) else { return "Yazdığınız ad şube adıyla aynı değil." }
        return await yap(s.id, .subeSil(s, kullanici: kullanicilar(s.id).count, yapan: profil), "\(s.ad) şubesi silindi.", "Silme başarısız.")
    }

    // MARK: Kullanıcı

    static let yetkiYok = "Kendi hesabınızı ya da başka bir yöneticiyi değiştiremezsiniz."

    func kullaniciDuzenle(_ k: Kullanici, ad: String, rol: Rol?) async -> String? {
        if SubeFormu.kirp(ad).isEmpty { return "Ad Soyad alanı boş bırakılamaz." }
        return await yap(k.id, .kullaniciDuzenle(guncel(k), ad: ad, rol: rol, yapan: profil), "Kullanıcı güncellendi.", "Kullanıcı bilgileri güncellenemedi.")
    }

    func kullaniciAktif(_ k: Kullanici, _ aktif: Bool) async {
        await bildir(k.id, .kullaniciAktif(guncel(k), aktif, yapan: profil), aktif ? "Kullanıcı aktif yapıldı" : "Kullanıcı pasife alındı", "Kullanıcı durumu güncellenemedi.")
    }

    func kullaniciSil(_ k: Kullanici) async {
        await bildir(k.id, .kullaniciSil(guncel(k), yapan: profil), "Kullanıcı silindi.", "Kullanıcı silinemedi.")
    }

    /// Pencere açıkken admin yapılan kişi eski kaydıyla değil, son haliyle denetlenir.
    private func guncel(_ k: Kullanici) -> Kullanici { kullanicilar.first { $0.id == k.id } ?? k }

    /// Bir parça düşerse diğerleri yine denenir; sonuç kaç kişinin alındığını ve alınamadığını söyler.
    func topluPasif(_ secili: Set<String>, subeId: String) async {
        guard islemde.insert(Self.toplu).inserted else { return }
        defer { islemde.remove(Self.toplu) }
        var sonuc = TopluPasif.Sonuc()
        for y in YonetimYazimi.topluPasif(TopluPasif.hedefler(kullanicilar(subeId), secili: secili, yapan: profil), subeId: subeId, yapan: profil) {
            do {
                try await arkaUc.yonetimYaz(y)
                sonuc.alinan += y.islemler.count
            } catch {
                sonuc.alinamayan += y.islemler.count
                sonuc.neden = VeriHatasi.donustur(error).islemMesaji("işlem başarısız")
            }
        }
        bildirim = sonuc.metin
    }

    var topluSuruyor: Bool { islemde.contains(Self.toplu) }

    // MARK: Duyuru

    func duyuruGonder(_ hedef: DuyuruHedefi, baslik: String, metin: String) async -> String? {
        if let h = YeniDuyuru.hata(baslik: baslik, metin: metin) { return h }
        var subeId = YeniDuyuru.herkes, uye: EkipUyesi?
        switch hedef {
        case .herkes: break
        case .sube(let id): subeId = id
        case .kisi(let id):
            guard let k = kullanicilar.first(where: { $0.id == id }), k.rol != .admin else { return "Lütfen bir personel seçin" }
            uye = k.uye
            if !k.subeId.isEmpty { subeId = k.subeId }
        }
        let ad = subeId == YeniDuyuru.herkes ? (uye == nil ? "Tüm Şubeler" : "Genel") : sube(subeId)?.ad
        guard let ad else { return "Lütfen bir şube seçin" }
        do {
            try await arkaUc.duyuruGonder(YeniDuyuru(gonderen: profil.subesinde(subeId), subeAd: ad, hedef: uye, baslik: baslik, metin: metin))
            bildirim = "Duyuru gönderildi"
            return nil
        } catch { return VeriHatasi.donustur(error).islemMesaji("Duyuru gönderilemedi. İnternet bağlantınızı kontrol edip tekrar deneyin.") }
    }

    func duyuruDuzenle(_ d: Duyuru, baslik: String, metin: String) async -> String? {
        if let h = YeniDuyuru.hata(baslik: baslik, metin: metin) { return h }
        return await yap(d.id, .duyuruDuzenle(d, baslik: baslik, metin: metin, yapan: profil), "Duyuru güncellendi", "Duyuru güncellenemedi.")
    }

    func duyuruPasif(_ d: Duyuru) async { await bildir(d.id, .duyuruPasif(d, yapan: profil), "Duyuru pasifleştirildi", "Duyuru pasifleştirilemedi.") }

    func duyuruSil(_ d: Duyuru) async { await bildir(d.id, .duyuruSil(d, yapan: profil), "Duyuru silindi.", "Duyuru silinemedi.") }

    // MARK: Ortak

    /// `y` nil: hedef kendisi ya da başka bir admin.
    private func yap(_ kimlik: String, _ y: YonetimYazimi?, _ oldu: String, _ olmadi: String) async -> String? {
        guard let y else { return Self.yetkiYok }
        guard islemde.insert(kimlik).inserted else { return "Önceki işlem sürüyor." }
        defer { islemde.remove(kimlik) }
        do {
            try await arkaUc.yonetimYaz(y)
            bildirim = oldu
            return nil
        } catch { return VeriHatasi.donustur(error).islemMesaji(olmadi) }
    }

    /// Penceresi olmayan işlemde hata da alt bildirimle gösterilir.
    private func bildir(_ kimlik: String, _ y: YonetimYazimi?, _ oldu: String, _ olmadi: String) async {
        if let h = await yap(kimlik, y, oldu, olmadi) { bildirim = h }
    }
}
