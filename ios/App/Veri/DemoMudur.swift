#if DEBUG
import Foundation

/// Sahte sunucunun müdür ekranları kısmı.
extension DemoArkaUc {
    func cagriGecmisi(subeId: String, bas: Date, son: Date?, devam: Any?) async throws -> GecmisSayfasi {
        gecmisIstekleri += 1
        try await okumaAdimi()
        let hepsi = cagrilar.filter { c in
            guard CagriDurumu.kapandi(c.durum), let an = c.olusturma else { return false }
            return an >= bas && son.map { an < $0 } ?? true
        }.sorted { $0.olusturma! > $1.olusturma! }
        let ilk = devam as? Int ?? 0, sonraki = min(ilk + GecmisSayfasi.boyut, hepsi.count)
        return GecmisSayfasi(cagrilar: Array(hepsi[ilk..<sonraki]), devam: sonraki - ilk < GecmisSayfasi.boyut ? nil : sonraki)
    }

    // MARK: Ekip

    static func ornekEkip(_ t: Date) -> [EkipUyesi] {
        [
            EkipUyesi(id: "garson", ad: "Ayşe Yılmaz", kullaniciAdi: "garson", olusturma: t.addingTimeInterval(-90 * 86_400)),
            EkipUyesi(id: "can", ad: "Can Öztürk", kullaniciAdi: "can", olusturma: t.addingTimeInterval(-80 * 86_400)),
            EkipUyesi(id: "burak", ad: "Burak Şahin", kullaniciAdi: "burak", rol: .mutfak, olusturma: t.addingTimeInterval(-70 * 86_400)),
            EkipUyesi(id: "zeynep", ad: "Zeynep Ak", kullaniciAdi: "zeynep", rol: .komi, olusturma: t.addingTimeInterval(-60 * 86_400)),
            EkipUyesi(id: "mehmet", ad: "Mehmet Kaya", kullaniciAdi: "mehmet", aktif: false, olusturma: t.addingTimeInterval(-50 * 86_400)),
        ]
    }

    static func ornekVardiyalar(_ t: Date) -> [KisiKaydi] {
        func once(_ dk: Double) -> Date { t.addingTimeInterval(-dk * 60) }
        func kapali(_ id: String, _ uid: String, _ ad: String, _ bas: Double, _ son: Double) -> Vardiya {
            Vardiya(id: id, baslangic: once(bas), bitis: once(son), acik: false, garsonUid: uid, garsonAd: ad)
        }
        return [
            KisiKaydi(vardiya: Vardiya(id: "v1", baslangic: once(192), garsonUid: "garson", garsonAd: "Ayşe Yılmaz"), molalar: ornekMolalar(t).reversed()),
            // Unutulmuş: 14 saattir açık.
            KisiKaydi(vardiya: Vardiya(id: "vc", baslangic: once(14 * 60), garsonUid: "can", garsonAd: "Can Öztürk", konumDogrulandi: true)),
            KisiKaydi(vardiya: Vardiya(id: "vb", baslangic: once(130), molada: true, molaBaslangic: once(12), garsonUid: "burak", garsonAd: "Burak Şahin", konumDogrulandi: false),
                      molalar: [Mola(id: "mb", baslangic: once(12))]),
            KisiKaydi(vardiya: kapali("vg1", "garson", "Ayşe Yılmaz", 1440 + 500, 1440 + 20),
                      molalar: [Mola(id: "mg1", baslangic: once(1440 + 300), bitis: once(1440 + 270))]),
            KisiKaydi(vardiya: kapali("vg2", "garson", "Ayşe Yılmaz", 2880 + 480, 2880)),
        ]
    }

    /// Örnek vardiyalar yalnız "demo-sube"dedir.
    var demoAcikVardiyalar: [Vardiya] { ekipSubesi == "demo-sube" ? ekipVardiyalari.map(\.vardiya).filter { $0.acik && $0.bitis == nil } : [] }

    func ekibiDinle(subeId: String, _ degisti: @escaping @MainActor (Result<Anlik<[EkipUyesi]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        (ekipSubesi, ekipDinleyen) = (subeId, degisti)
        ekipYayinla()
        return { [weak self] in self?.ekipDinleyen = nil }
    }

    func acikVardiyalariDinle(subeId: String, _ degisti: @escaping @MainActor (Result<Anlik<[Vardiya]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        (ekipSubesi, vardiyalarDinleyen) = (subeId, degisti)
        degisti(.success(Anlik(deger: demoAcikVardiyalar, onbellekten: demoOnbellekten)))
        return { [weak self] in self?.vardiyalarDinleyen = nil }
    }

    func kisininVardiyalari(uid: String, subeId: String) async throws -> [Vardiya] {
        try await okumaAdimi()
        return ekipVardiyalari.map(\.vardiya).filter { $0.garsonUid == uid }
    }

    func molalariOku(_ vardiyaIdleri: [String]) async throws -> [String: [Mola]] {
        try await okumaAdimi()
        return Dictionary(uniqueKeysWithValues: vardiyaIdleri.map { id in (id, ekipVardiyalari.first { $0.id == id }?.molalar ?? []) })
    }

    func vardiyayiKapat(_ v: Vardiya, bitis: Date?, uid: String, ad: String) async throws {
        try await yazmaAdimi()
        guard let i = ekipVardiyalari.firstIndex(where: { $0.id == v.id && $0.vardiya.acik }) else { throw VeriHatasi.izin }
        let son = bitis ?? Date()
        var k = ekipVardiyalari[i]
        k.vardiya.bitis = son
        k.vardiya.acik = false
        k.vardiya.molada = false
        k.vardiya.molaBaslangic = nil
        k.vardiya.duzeltildi = true
        k.molalar = k.molalar.map { $0.bitis == nil ? Mola(id: $0.id, baslangic: $0.baslangic, bitis: max(son, $0.baslangic ?? son)) : $0 }
        ekipVardiyalari[i] = k
    }

    func personeliSil(uid: String) async throws {
        try await yazmaAdimi()
        ekip.removeAll { $0.id == uid }
    }

    func gununCagrilari(subeId: String, bas: Date, son: Date) async throws -> [Cagri] {
        try await okumaAdimi()
        return cagrilar.filter { $0.olusturma.map { $0 >= bas && $0 < son } ?? false }
    }

    func vardiyalariOku(subeId: String, bas: Date, son: Date) async throws -> [Vardiya] {
        try await okumaAdimi()
        return ekipVardiyalari.map(\.vardiya).filter { $0.baslangic.map { $0 >= bas && $0 < son } ?? false }.sorted { $0.baslangic! < $1.baslangic! }
    }

    func gonderilenleriDinle(uid: String, _ degisti: @escaping @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        gonderilenDinleyen = (uid, degisti)
        gonderilenleriYayinla()
        return { [weak self] in self?.gonderilenDinleyen = nil }
    }

    func gonderilenleriYayinla() {
        guard let d = gonderilenDinleyen else { return }
        d.degisti(.success(Anlik(deger: duyurular.filter { $0.gonderenUid == d.uid }, onbellekten: demoOnbellekten)))
    }

    func duyuruGonder(_ d: YeniDuyuru) async throws {
        try await yazmaAdimi()
        duyurular.insert(Duyuru(id: "d-yeni\(duyurular.count)", veri: d.alanlar.merging(["createdAt": Date()]) { a, _ in a }), at: 0)
    }

    func duyuruyuDuzenle(id: String, baslik: String, metin: String) async throws {
        try await yazmaAdimi()
        guard let i = duyurular.firstIndex(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
        duyurular[i].baslik = baslik
        duyurular[i].metin = metin
    }

    func duyuruyuPasiflestir(id: String) async throws {
        try await yazmaAdimi()
        duyurular.removeAll { $0.id == id }
    }

    func oturumAnahtari() async -> String? { "demo-anahtar" }

    func subeKaydi(subeId: String) async throws -> Sube {
        try await okumaAdimi()
        guard let s = subeKayitlari.first(where: { $0.id == subeId }) else { throw VeriHatasi.bulunamadi }
        return s.bilgi
    }

    func subeKonumunuKaydet(_ k: Koordinat, yaricap: Int, adresiSil: Bool, kaydeden: Profil) async throws {
        try await yazmaAdimi()
        guard let i = subeKayitlari.firstIndex(where: { $0.id == kaydeden.subeId }) else { throw VeriHatasi.bulunamadi }
        subeKayitlari[i].bilgi.konum = k
        subeKayitlari[i].bilgi.yaricap = Double(yaricap)
        subeKayitlari[i].bilgi.konumKontrolu = true
        if adresiSil { subeKayitlari[i].bilgi.adres = "" }
    }

    func yonetimSitesi() async -> String? { demoYonetimSitesi }

    func wpGonder(_ adres: URL, _ govde: Data) async throws -> PersonelEkleme.Yanit {
        let istek = (try? JSONSerialization.jsonObject(with: govde)) as? [String: String] ?? [:]
        if let y = wpYaniti { return try await y(adres, istek) }
        await Task.yield()
        let ad = istek["kullaniciAdi"] ?? istek["kodluKullaniciAdi"] ?? ""
        if tumKullanicilar.contains(where: { $0.kullaniciAdi == ad }) {
            return .init(kod: 409, govde: Data(#"{"success":false,"msg":"Bu kullanıcı adı zaten kullanılıyor"}"#.utf8))
        }
        kullaniciEkle(Kullanici(id: "yeni-\(ad)", ad: istek["ad"] ?? "", kullaniciAdi: ad, rol: Rol(rawValue: istek["rol"] ?? ""),
                                subeId: istek["branchId"] ?? "demo-sube", olusturma: Date()))
        return .init(kod: 200, govde: Data(#"{"success":true}"#.utf8))
    }
}
#endif
