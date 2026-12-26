#if DEBUG
import Foundation

/// Bellek içi sahte sunucu: arayüz testleri ve ekran görüntüleri için. Yayın derlemesine girmez, ağa çıkmaz.
/// Kullanıcı adı rolü seçer (garson, mudur, admin, mutfak, bar, komi). Şifre: demo1234
/// "garson.kapali": vardiyasız. "garson.uzun": 17 saatlik vardiya. "garson.mola": 34 dakikalık mola.
@MainActor
final class DemoArkaUc: ArkaUc {
    static let sifre = "demo1234"
    private(set) var oturumUid: String?
    var cagrilar: [Cagri] { didSet { yayinla() } }
    var vardiya: Vardiya? { didSet { if vardiya != oldValue { vardiyaDinleyen?(.success(vardiya)) } } }
    var molalar: [Mola] = [] { didSet { molaDinleyen?(.success(molalar)) } }
    var duyurular: [Duyuru] = [] { didSet { duyuruYayinla() } }
    /// Garson ve müdür ekranlarının şubesi; admin listesindeki kaydın kendisidir.
    var sube: Sube {
        get { subeKayitlari.first { $0.id == "demo-sube" }?.bilgi ?? Sube() }
        set { if let i = subeKayitlari.firstIndex(where: { $0.id == "demo-sube" }) { subeKayitlari[i].bilgi = newValue } }
    }
    /// Son vardiyanın kaydına yazılan değer (iç nil: alan yazılmadı).
    private(set) var yazilanKonum: Bool??
    /// Testte bir sonraki yazmayı düşürür.
    var yazmaHatasi: VeriHatasi?
    /// Testte profil okumasının sonucu (nil: kullanıcı adına göre).
    var kayitSonucu: Result<KullaniciKaydi, VeriHatasi>?
    private(set) var yazmaSayisi = 0
    /// Testte tek seferlik okumaları düşürür / bekletir.
    var okumaHatasi: VeriHatasi?
    var okumaBekletici: (() async -> Void)?
    var gecmisIstekleri = 0
    // Müdür ekranları (DemoMudur.swift)
    var ekip: [EkipUyesi] { didSet { ekipYayinla() } }
    /// Kapalılar dahil bütün vardiyalar.
    var ekipVardiyalari: [KisiKaydi] { didSet { vardiyalarDinleyen?(.success(Anlik(deger: demoAcikVardiyalar, onbellekten: demoOnbellekten))) } }
    var demoOnbellekten = false
    // Admin ekranları (DemoAdmin.swift)
    var subeKayitlari: [SubeKaydi] = [] { didSet { subeDinleyen?(.success(Anlik(deger: SubeKaydi.sirala(subeKayitlari), onbellekten: demoOnbellekten))) } }
    /// `ekip` dışındaki herkes: müdürler, adminler, başka şubelerin personeli.
    var digerKullanicilar: [Kullanici] = [] { didSet { ekipYayinla() } }
    var yonetimYazimlari: [YonetimYazimi] = []
    /// Testte seçilen yazmaları düşürür.
    var yonetimYazmaHatasi: ((YonetimYazimi) -> VeriHatasi?)?
    var subeDinleyen: (@MainActor (Result<Anlik<[SubeKaydi]>, VeriHatasi>) -> Void)?
    var kullaniciDinleyen: (@MainActor (Result<Anlik<[Kullanici]>, VeriHatasi>) -> Void)?
    var butunDuyuruDinleyen: (@MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void)?
    var ekipSubesi = "demo-sube"
    var demoYonetimSitesi: String?
    /// Sahte WordPress: nil ise hesabı açar ve ekibe ekler.
    var wpYaniti: ((URL, [String: String]) async throws -> PersonelEkleme.Yanit)?
    var gonderilenDinleyen: (uid: String, degisti: @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void)?
    var ekipDinleyen: (@MainActor (Result<Anlik<[EkipUyesi]>, VeriHatasi>) -> Void)?
    var vardiyalarDinleyen: (@MainActor (Result<Anlik<[Vardiya]>, VeriHatasi>) -> Void)?
    private(set) var cikisSayisi = 0
    // Hesabımı Sil
    enum SilmeAdimi: Equatable { case vardiya, sifre, belge, hesap, yerel }
    private(set) var silmeAdimlari: [SilmeAdimi] = []
    private(set) var silinenBelgeler: Set<String> = []
    private(set) var silinenHesaplar: Set<String> = []
    /// Testte seçilen adımı düşürür.
    var silmeHatasi: ((SilmeAdimi) -> Error?)?
    private var dinleyen: (@MainActor (Result<CagriAnlik, VeriHatasi>) -> Void)?
    private var dustu: (@MainActor () -> Void)?
    private var vardiyaDinleyen: (@MainActor (Result<Vardiya?, VeriHatasi>) -> Void)?
    private var molaDinleyen: (@MainActor (Result<[Mola], VeriHatasi>) -> Void)?
    private var duyuruDinleyen: (uid: String, sube: String, degisti: @MainActor (Result<[Duyuru], VeriHatasi>) -> Void)?

    /// `-demoOturum` ile açılışta giriş yapılmış profil.
    private(set) var hazirProfil: Profil?

    convenience init(hazirOturum ad: String?) {
        self.init()
        if let ad, case .gecerli(let p) = Self.kayit(ad) {
            oturumAc(ad)
            hazirProfil = p
        }
    }

    init(oturumUid: String? = nil, cagrilar: [Cagri]? = nil, simdi: Date = Date()) {
        self.oturumUid = oturumUid
        self.cagrilar = cagrilar ?? Self.ornekCagrilar(simdi)
        vardiya = Vardiya(id: "v1", baslangic: simdi.addingTimeInterval(-(3 * 3600 + 12 * 60)))
        molalar = Self.ornekMolalar(simdi)
        duyurular = Self.ornekDuyurular(simdi)
        ekip = Self.ornekEkip(simdi)
        ekipVardiyalari = Self.ornekVardiyalar(simdi)
        subeKayitlari = Self.ornekSubeler(simdi)
        digerKullanicilar = Self.ornekDigerKullanicilar(simdi)
    }

    static func ornekCagrilar(_ t: Date) -> [Cagri] {
        func once(_ sn: Double) -> Date { t.addingTimeInterval(-sn) }
        return [
            Cagri(id: "c1", masaNo: "5", tip: "hesap", durum: "bekliyor", olusturma: once(250)),
            Cagri(id: "c2", masaNo: "12", tip: "siparis", durum: "bekliyor", olusturma: once(95), urunler: [
                .init(urunAdi: "Türk Kahvesi", adet: 2, notOrijinal: "no sugar please", notTr: "Şekersiz lütfen"),
                .init(urunAdi: "Çilekli Cheesecake", adet: 1),
            ]),
            Cagri(id: "c3", masaNo: "5", tip: "garson", durum: "bekliyor", olusturma: once(20)),
            Cagri(id: "c4", masaNo: "3", tip: "garson", durum: "bekliyor", olusturma: once(8)),
            // Garsonun geçmişi; canlı listeden çoktan düşmüş.
            Cagri(id: "g1", masaNo: "8", tip: "hesap", durum: "onaylandi", onaylayanUid: "garson", onaylayanAd: "Ayşe Yılmaz",
                  olusturma: once(780), onaylanma: once(720), odemeYontemi: "kart"),
            Cagri(id: "g2", masaNo: "2", tip: "siparis", durum: "iptal", olusturma: once(2500), iptalNedeni: "Ürün kalmadı",
                  iptalEdenAd: "Ayşe Yılmaz", iptalZamani: once(2400), urunler: [.init(urunAdi: "Ayran", adet: 1), .init(urunAdi: "Tost", adet: 1)]),
            Cagri(id: "g3", masaNo: "11", tip: "garson", durum: "serviste", onaylayanUid: "garson", onaylayanAd: "Ayşe Yılmaz",
                  olusturma: once(3500), onaylanma: once(3400)),
            Cagri(id: "g4", masaNo: "4", tip: "hesap", durum: "onaylandi", onaylayanUid: "baska", onaylayanAd: "Mehmet Kaya",
                  olusturma: once(900), onaylanma: once(880), odemeYontemi: "nakit"),
        ]
    }

    static func ornekMolalar(_ t: Date) -> [Mola] {
        func once(_ dk: Double) -> Date { t.addingTimeInterval(-dk * 60) }
        return [
            Mola(id: "m2", baslangic: once(40), bitis: once(40).addingTimeInterval(12)),
            Mola(id: "m1", baslangic: once(110), bitis: once(95)),
        ]
    }

    static func ornekDuyurular(_ t: Date) -> [Duyuru] {
        func once(_ dk: Double) -> Date { t.addingTimeInterval(-dk * 60) }
        return [
            Duyuru(id: "d1", subeId: "demo-sube", gonderenUid: "mudur", gonderenAd: "Selin Demir", hedefTipi: "branch", baslik: "Akşam servisi",
                   metin: "Bu akşam 40 kişilik grup rezervasyonu var. 19.00'da teras masaları birleştirilecek, servis düzeni mutfak panosunda. Teras ekibi 18.30'da hazır olsun; içecekler önce, yemekler toplu çıkacak. Hesap tek masadan alınacak, ayrı fiş kesilmeyecek. Çocuk sandalyesi depoda; iki tanesi şimdiden çıkarılsın.",
                   olusturma: once(35)),
            Duyuru(id: "d2", subeId: "demo-sube", gonderenUid: "mudur", gonderenAd: "Selin Demir", hedefTipi: "user", hedefUid: "garson", hedefAd: "Ayşe Yılmaz",
                   baslik: "Yarınki vardiya", metin: "Yarın 12.00'de başlayabilir misin?", olusturma: once(170)),
            Duyuru(id: "d3", subeId: "all", gonderenRol: "admin", hedefTipi: "all_staff", baslik: "Yeni menü yayında",
                   metin: "Kış menüsü bütün şubelerde açıldı.", olusturma: once(60 * 30), okuyanlar: ["garson", "mutfak"]),
        ]
    }

    func girisYap(eposta: String, sifre: String) async throws -> String {
        try? await Task.sleep(nanoseconds: 150_000_000)
        let ad = eposta.components(separatedBy: "@")[0]
        guard sifre == Self.sifre, Rol(rawValue: ad.components(separatedBy: ".")[0]) != nil, !silinenHesaplar.contains(ad) else { throw GirisHatasi.kimlik }
        oturumAc(ad)
        return ad
    }

    private func oturumAc(_ ad: String) {
        if ad.hasSuffix(".kapali") { (vardiya, molalar) = (nil, []) }
        if ad.hasSuffix(".uzun") { vardiya?.baslangic = Date().addingTimeInterval(-17 * 3600) }
        if ad.hasSuffix(".mola") {
            let bas = Date().addingTimeInterval(-34 * 60)
            molalar = [Mola(id: "m3", baslangic: bas)] + molalar.filter { $0.id != "m2" }
            vardiya = Vardiya(id: "v1", baslangic: vardiya?.baslangic, molada: true, molaBaslangic: bas)
        }
        oturumUid = ad
    }

    func cikisYap() {
        oturumUid = nil
        cikisSayisi += 1
    }

    func oturumDususunuDinle(_ dustu: @escaping @MainActor () -> Void) { self.dustu = dustu }

    func oturumuDusur() {
        oturumUid = nil
        dustu?()
    }

    func kullaniciKaydi(uid: String) async throws -> KullaniciKaydi {
        if let s = kayitSonucu { return try s.get() }
        if silinenBelgeler.contains(uid) { return .yok }
        return Self.kayit(uid)
    }

    private func silmeAdimi(_ a: SilmeAdimi) async throws {
        silmeAdimlari.append(a)
        await Task.yield()
        if let h = silmeHatasi?(a) { throw h }
    }

    func acikVardiyaVar(uid: String) async throws -> Bool {
        try await silmeAdimi(.vardiya)
        return vardiya != nil
    }

    func sifreyiDogrula(_ sifre: String) async throws {
        try await silmeAdimi(.sifre)
        if sifre != Self.sifre { throw GirisHatasi.kimlik }
    }

    /// Sunucudaki gibi: profili kalmayan kişinin bütün dinleyicileri izin hatası alır.
    func kullaniciBelgesiniSil(uid: String) async throws {
        try await silmeAdimi(.belge)
        silinenBelgeler.insert(uid)
        dinleyen?(.failure(.izin))
        vardiyaDinleyen?(.failure(.izin))
        molaDinleyen?(.failure(.izin))
        duyuruDinleyen?.degisti(.failure(.izin))
        ekipDinleyen?(.failure(.izin))
        vardiyalarDinleyen?(.failure(.izin))
    }

    /// SDK gibi silince oturumu da düşürür.
    func girisHesabiniSil(uid: String) async throws {
        try await silmeAdimi(.hesap)
        guard oturumUid == uid else { throw GirisHatasi.oturumGecersiz }
        silinenHesaplar.insert(uid)
        oturumuDusur()
    }

    func yerelVeriyiSil() { silmeAdimlari.append(.yerel) }

    private static func kayit(_ uid: String) -> KullaniciKaydi {
        guard let rol = Rol(rawValue: uid.components(separatedBy: ".")[0]) else { return .yok }
        return .gecerli(Profil(uid: uid, rol: rol, subeId: rol == .admin ? "" : "demo-sube", ad: rol == .mudur ? "Selin Demir" : rol == .admin ? "Deniz Arslan" : "Ayşe Yılmaz", kullaniciAdi: uid))
    }

    func cagrilariDinle(subeId: String, baslangic: Date, _ degisti: @escaping @MainActor (Result<CagriAnlik, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        dinleyen = degisti
        yayinla()
        return { [weak self] in self?.dinleyen = nil }
    }

    func dinleyiciyeYolla(_ s: Result<CagriAnlik, VeriHatasi>) { dinleyen?(s) }

    func acikVardiyayiDinle(uid: String, _ degisti: @escaping @MainActor (Result<Vardiya?, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        vardiyaDinleyen = degisti
        degisti(.success(vardiya))
        return { [weak self] in self?.vardiyaDinleyen = nil }
    }

    func molalariDinle(vardiyaId: String, _ degisti: @escaping @MainActor (Result<[Mola], VeriHatasi>) -> Void) -> DinlemeyiBitir {
        molaDinleyen = degisti
        degisti(.success(molalar))
        return { [weak self] in self?.molaDinleyen = nil }
    }

    func subeyiDinle(subeId: String, _ degisti: @escaping @MainActor (Sube) -> Void) -> DinlemeyiBitir {
        degisti(sube)
        return {}
    }

    func duyurulariDinle(uid: String, subeId: String, _ degisti: @escaping @MainActor (Result<[Duyuru], VeriHatasi>) -> Void) -> DinlemeyiBitir {
        duyuruDinleyen = (uid, subeId, degisti)
        duyuruYayinla()
        return { [weak self] in self?.duyuruDinleyen = nil }
    }

    private func duyuruYayinla() {
        gonderilenleriYayinla()
        butunDuyurulariYayinla()
        guard let d = duyuruDinleyen else { return }
        d.degisti(.success(Duyuru.birlestir([duyurular], uid: d.uid, subeId: d.sube)))
    }

    func cagriyiOnayla(id: String, uid: String, ad: String) async throws {
        try await yaz(id) {
            $0.durum = CagriDurumu.onaylandi
            $0.onaylayanUid = uid
            $0.onaylayanAd = ad
            $0.onaylanma = Date()
        }
    }

    func siparisiIptalEt(id: String, neden: String, uid: String, ad: String) async throws {
        try await yaz(id) {
            $0.durum = CagriDurumu.iptal
            $0.iptalNedeni = neden
            $0.iptalEdenAd = ad
            $0.iptalZamani = Date()
        }
    }

    func okumaAdimi() async throws {
        await okumaBekletici?()
        await Task.yield()
        if let h = okumaHatasi { throw h }
    }

    func subeyiOku(subeId: String) async throws -> Sube? { sube }

    func vardiyaBaslat(uid: String, ad: String, subeId: String, konumDogrulandi: Bool?) async throws {
        try await yazmaAdimi()
        yazilanKonum = .some(konumDogrulandi)
        molalar = []
        vardiya = Vardiya(id: "v2", baslangic: Date())
    }

    func molayaCik(vardiyaId: String) async throws {
        try await yazmaAdimi()
        guard var v = vardiya, v.id == vardiyaId else { throw VeriHatasi.izin }
        v.molada = true
        v.molaBaslangic = Date()
        molalar.insert(Mola(id: "m\(yazmaSayisi)-yeni", baslangic: v.molaBaslangic), at: 0)
        vardiya = v
    }

    func moladanDon(vardiyaId: String) async throws {
        try await yazmaAdimi()
        guard var v = vardiya, v.id == vardiyaId else { throw VeriHatasi.izin }
        v.molada = false
        v.molaBaslangic = nil
        molalar = molalar.map { $0.bitis == nil ? Mola(id: $0.id, baslangic: $0.baslangic, bitis: Date()) : $0 }
        vardiya = v
    }

    func vardiyayiBitir(uid: String) async throws {
        try await yazmaAdimi()
        vardiya = nil
    }

    func duyuruyuOkunduYap(id: String, uid: String) async throws {
        try await yazmaAdimi()
        guard let i = duyurular.firstIndex(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
        if !duyurular[i].okundu(uid) { duyurular[i].okuyanlar.append(uid) }
    }

    func yazmaAdimi() async throws {
        yazmaSayisi += 1
        await Task.yield()
        if let h = yazmaHatasi { throw h }
    }

    private func yaz(_ id: String, _ degistir: (inout Cagri) -> Void) async throws {
        try await yazmaAdimi()
        guard let i = cagrilar.firstIndex(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
        guard cagrilar[i].durum == CagriDurumu.bekliyor else { throw VeriHatasi.izin }
        degistir(&cagrilar[i])
    }

    private func yayinla() { dinleyen?(.success(CagriAnlik(cagrilar: cagrilar, onbellekten: false))) }
}

/// Sahte konum: gerçek izin penceresi ve GPS olmadan her durum denenebilir.
@MainActor
final class DemoKonum: KonumServisi {
    nonisolated static let subede = Koordinat(enlem: 40.9900, boylam: 29.0250)
    nonisolated static let uzakta = Koordinat(enlem: 41.0369, boylam: 28.9850)

    private(set) var izin: KonumIzni
    var izinYaniti: KonumIzni
    var sonuc: Result<Koordinat, KonumHatasi>
    private(set) var sorulan = 0

    init(izin: KonumIzni = .sorulmadi, izinYaniti: KonumIzni = .verildi, sonuc: Result<Koordinat, KonumHatasi> = .success(DemoKonum.subede)) {
        self.izin = izin
        self.izinYaniti = izinYaniti
        self.sonuc = sonuc
    }

    func izinIste() async -> KonumIzni {
        sorulan += 1
        await Task.yield()
        izin = izinYaniti
        return izin
    }

    func konum(_ amac: KonumAmaci) async throws -> Koordinat {
        await Task.yield()
        return try sonuc.get()
    }
}
#endif
