#if DEBUG
import Foundation

/// Sahte sunucunun admin ekranları kısmı. API anahtarları uydurmadır.
extension DemoArkaUc {
    static func ornekSubeler(_ t: Date) -> [SubeKaydi] {
        [
            SubeKaydi(id: "demo-sube", bilgi: Sube(ad: "Kadıköy", konum: DemoKonum.subede), slug: "kadikoy", olusturma: t.addingTimeInterval(-100 * 86_400),
                      anahtar: GizliAnahtar(deger: "DEMO0000SAHTE0000ANAHTAR00000001")),
            // Yeni açılmış şube: kontrol açık, koordinat yok.
            SubeKaydi(id: "moda", bilgi: Sube(ad: "Moda"), slug: "moda", olusturma: t.addingTimeInterval(-2 * 86_400),
                      anahtar: GizliAnahtar(deger: "DEMO0000SAHTE0000ANAHTAR00000002")),
            SubeKaydi(id: "pendik", bilgi: Sube(ad: "Pendik", konumKontrolu: false), slug: "pendik", aktif: false, olusturma: t.addingTimeInterval(-300 * 86_400),
                      anahtar: GizliAnahtar(deger: "DEMO0000SAHTE0000ANAHTAR00000003")),
        ]
    }

    static func ornekDigerKullanicilar(_ t: Date) -> [Kullanici] {
        [
            Kullanici(id: "admin", ad: "Deniz Arslan", kullaniciAdi: "admin", rol: .admin),
            Kullanici(id: "mudur", ad: "Selin Demir", kullaniciAdi: "mudur", rol: .mudur, subeId: "demo-sube", olusturma: t.addingTimeInterval(-95 * 86_400)),
            Kullanici(id: "elif", ad: "Elif Şen", kullaniciAdi: "elif", rol: .garson, subeId: "moda", olusturma: t.addingTimeInterval(-86_400)),
        ]
    }

    var tumKullanicilar: [Kullanici] {
        ekip.map { Kullanici(id: $0.id, ad: $0.ad, kullaniciAdi: $0.kullaniciAdi, isletmeKodu: $0.isletmeKodu, rol: $0.rol, subeId: "demo-sube", aktif: $0.aktif, olusturma: $0.olusturma) }
            + digerKullanicilar
    }

    func ekipYayinla() {
        kullaniciDinleyen?(.success(Anlik(deger: Kullanici.sirala(tumKullanicilar), onbellekten: demoOnbellekten)))
        let uyeler = ekipSubesi == "demo-sube" ? ekip
            : digerKullanicilar.filter { k in k.subeId == ekipSubesi && k.rol.map(EkipUyesi.roller.contains) == true }.map(\.uye)
        ekipDinleyen?(.success(Anlik(deger: uyeler, onbellekten: demoOnbellekten)))
    }

    func kullaniciEkle(_ k: Kullanici) {
        if k.subeId == "demo-sube", let r = k.rol, EkipUyesi.roller.contains(r) { ekip.append(k.uye) } else { digerKullanicilar.append(k) }
    }

    func subeleriDinle(_ degisti: @escaping @MainActor (Result<Anlik<[SubeKaydi]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        subeDinleyen = degisti
        degisti(.success(Anlik(deger: SubeKaydi.sirala(subeKayitlari), onbellekten: demoOnbellekten)))
        return { [weak self] in self?.subeDinleyen = nil }
    }

    func kullanicilariDinle(_ degisti: @escaping @MainActor (Result<Anlik<[Kullanici]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        kullaniciDinleyen = degisti
        degisti(.success(Anlik(deger: Kullanici.sirala(tumKullanicilar), onbellekten: demoOnbellekten)))
        return { [weak self] in self?.kullaniciDinleyen = nil }
    }

    func butunDuyurulariDinle(_ degisti: @escaping @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        butunDuyuruDinleyen = degisti
        butunDuyurulariYayinla()
        return { [weak self] in self?.butunDuyuruDinleyen = nil }
    }

    func butunDuyurulariYayinla() { butunDuyuruDinleyen?(.success(Anlik(deger: duyurular, onbellekten: demoOnbellekten))) }

    func subeleriOku() async throws -> [SubeKaydi] {
        try await okumaAdimi()
        return subeKayitlari
    }

    func yonetimYaz(_ y: YonetimYazimi) async throws {
        try await yazmaAdimi()
        if let h = yonetimYazmaHatasi?(y) { throw h }
        yonetimYazimlari.append(y)
        for i in y.islemler {
            switch i {
            case .ekle(let yol, let a):
                guard yol.hasPrefix("branches/") else { throw VeriHatasi.izin }
                var s = SubeKaydi(id: kimlik(yol), olusturma: Date())
                uygula(a, &s)
                subeKayitlari.append(s)
            case .guncelle(let yol, let a): try guncelle(yol, a)
            case .sil(let yol):
                let id = kimlik(yol)
                if yol.hasPrefix("branches/") { subeKayitlari.removeAll { $0.id == id } }
                if yol.hasPrefix("announcements/") { duyurular.removeAll { $0.id == id } }
                if yol.hasPrefix("users/") { ekip.removeAll { $0.id == id }; digerKullanicilar.removeAll { $0.id == id } }
            }
        }
    }

    private func kimlik(_ yol: String) -> String { yol.components(separatedBy: "/")[1] }

    private func uygula(_ a: [String: Any], _ s: inout SubeKaydi) {
        if let v = a["ad"] as? String { s.bilgi.ad = v }
        if let v = a["slug"] as? String { s.slug = v }
        if let v = a["aktif"] as? Bool { s.aktif = v }
        if let v = a["locationCheckEnabled"] as? Bool { s.bilgi.konumKontrolu = v }
        if let v = a["apiKey"] as? GizliAnahtar { s.anahtar = v }
    }

    private func guncelle(_ yol: String, _ a: [String: Any]) throws {
        let id = kimlik(yol)
        if yol.hasPrefix("branches/") {
            guard let i = subeKayitlari.firstIndex(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
            uygula(a, &subeKayitlari[i])
        } else if yol.hasPrefix("users/") {
            guard var k = tumKullanicilar.first(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
            if let v = a["ad"] as? String { k.ad = v }
            if let v = a["aktif"] as? Bool { k.aktif = v }
            if let v = a["rol"] as? String { k.rol = Rol(rawValue: v) }
            if let i = ekip.firstIndex(where: { $0.id == id }), k.rol.map(EkipUyesi.roller.contains) == true {
                ekip[i] = k.uye
            } else if let i = digerKullanicilar.firstIndex(where: { $0.id == id }) {
                digerKullanicilar[i] = k
            } else {
                ekip.removeAll { $0.id == id }
                kullaniciEkle(k)
            }
        } else {
            guard let i = duyurular.firstIndex(where: { $0.id == id }) else { throw VeriHatasi.bulunamadi }
            if a["active"] as? Bool == false { duyurular.remove(at: i); return }
            if let v = a["title"] as? String { duyurular[i].baslik = v }
            if let v = a["message"] as? String { duyurular[i].metin = v }
        }
    }
}
#endif
