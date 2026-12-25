import XCTest
@testable import QRServis

/// Admin kuralları: gizli anahtar, şube denetimi, süzgeç, arama, yazma paketleri.
final class YonetimTests: XCTestCase {
    private let admin = Profil(uid: "a1", rol: .admin, subeId: "", ad: "Deniz", kullaniciAdi: "admin")
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)

    private func kisi(_ id: String, _ ad: String = "", _ rol: Rol? = .garson, aktif: Bool = true, kullanici: String = "", sube: String = "s1") -> Kullanici {
        Kullanici(id: id, ad: ad, kullaniciAdi: kullanici.isEmpty ? id : kullanici, rol: rol, subeId: sube, aktif: aktif)
    }

    private func alanlar(_ y: YonetimYazimi?) -> (yol: String, alanlar: [String: Any])? {
        guard let i = y?.islemler.first else { return nil }
        switch i {
        case .ekle(let yol, let a), .guncelle(let yol, let a): return (yol, a)
        case .sil(let yol): return (yol, [:])
        }
    }

    // MARK: Anahtar

    func testAnahtarHicbirYazdirmaBicimindeGorunmez() {
        let s = SubeKaydi(id: "s1", bilgi: Sube(ad: "Merkez"), anahtar: GizliAnahtar(deger: "COK-GIZLI"))
        var dokum = ""
        dump(s, to: &dokum)
        let y = YonetimYazimi.anahtarYenile(s, yapan: admin)
        for m in ["\(s)", String(reflecting: s), dokum, "\(s.anahtar)", String(describing: Optional(s.anahtar)), s.kartAltYazisi(personel: 1), s.konumEtiketi] {
            XCTAssertFalse(m.contains("COK-GIZLI"), m)
        }
        let yeni = (alanlar(y)?.alanlar["apiKey"] as? GizliAnahtar)?.deger ?? ""
        XCTAssertEqual(yeni.count, 32)
        XCTAssertFalse("\(y)".contains(yeni))
        XCTAssertEqual([y.baslik, y.ayrinti], ["API Anahtarı Yenilendi", "API anahtarı yönetici tarafından yenilendi."])
    }

    func testAnahtarUretimi() {
        let a = (0..<200).map { _ in GizliAnahtar.uret().deger }
        XCTAssertEqual(Set(a).count, 200)
        XCTAssertTrue(a.allSatisfy { $0.count == 32 && $0.allSatisfy(GizliAnahtar.alfabe.contains) })
        XCTAssertEqual(Set(a.joined()).count, 62, "bütün harf ve rakamlar kullanılır")
    }

    // MARK: Şube

    func testBelgedenSube() {
        let s = SubeKaydi(id: "s1", veri: ["ad": "Merkez", "slug": "merkez", "apiKey": "k", "lat": 41.0, "lng": 29.0, "address": "Moda Cd.", "createdAt": t0])
        XCTAssertEqual([s.bilgi.ad, s.slug, s.anahtar.deger, s.bilgi.adres], ["Merkez", "merkez", "k", "Moda Cd."])
        XCTAssertTrue(s.aktif, "alan yoksa aktif")
        XCTAssertFalse(s.konumEksik)
        let yeni = SubeKaydi(id: "s2", veri: ["ad": "Yeni", "locationCheckEnabled": true, "aktif": false])
        XCTAssertFalse(yeni.aktif)
        XCTAssertTrue(yeni.konumEksik)
        XCTAssertEqual(yeni.konumEtiketi, "Konum girilmemiş")
        XCTAssertFalse(SubeKaydi(id: "s3", veri: ["locationCheckEnabled": false]).konumEksik)
        XCTAssertEqual(SubeKaydi.sirala([yeni, s]).map(\.id), ["s1", "s2"], "tarihi olmayan şube gizlenmez, sona iner")
    }

    func testSlugVeCakisma() {
        XCTAssertEqual(SubeFormu.slug("  İzmir Alsancak "), "izmir-alsancak")
        XCTAssertEqual(SubeFormu.slug("İ").unicodeScalars.count, 1)
        let subeler = [SubeKaydi(id: "s1", bilgi: Sube(ad: "Işık"), slug: "isik"), SubeKaydi(id: "s2", bilgi: Sube(ad: "Moda"), slug: "moda")]
        XCTAssertEqual(SubeFormu.cakisma(ad: "Yeni", slug: "MODA", subeler), "Bu slug (moda) ile bir şube zaten mevcut. Lütfen farklı bir slug belirleyin.")
        XCTAssertEqual(SubeFormu.cakisma(ad: " IŞIK ", slug: "yeni", subeler), "Bu isimde (IŞIK) bir şube zaten mevcut. Lütfen farklı bir isim belirleyin.")
        XCTAssertNil(SubeFormu.cakisma(ad: "Moda", slug: "moda", haric: "s2", subeler), "kendi adını koruyarak kaydedebilir")
        XCTAssertNotNil(SubeFormu.cakisma(ad: "Moda", slug: "isik", haric: "s2", subeler), "düzenlemede de başka şubenin slug'ı alınamaz")
        XCTAssertNotNil(SubeFormu.bosHatasi(ad: "a", slug: "  "))
    }

    func testSubeYazimlari() {
        let s = SubeKaydi(id: "s1", bilgi: Sube(ad: "Merkez"), slug: "merkez")
        let ekle = YonetimYazimi.subeEkle(ad: " Yeni ", slug: "Yeni Yer", yapan: admin)
        let (yol, a) = alanlar(ekle)!
        XCTAssertEqual(yol, "branches/\(ekle.subeId)")
        XCTAssertEqual(ekle.subeId.count, 20)
        XCTAssertEqual(Set(a.keys), ["ad", "slug", "apiKey", "locationCheckEnabled", "aktif", "createdAt"])
        XCTAssertEqual([a["ad"], a["slug"]] as? [String], ["Yeni", "yeni-yer"])
        XCTAssertEqual(ekle.ayrinti, "Şube: Yeni (yeni-yer)")
        XCTAssertEqual(alanlar(.subeDuzenle(s, ad: "A", slug: "B", yapan: admin))?.alanlar as? [String: String], ["ad": "A", "slug": "b"])
        XCTAssertEqual(alanlar(.subeAktif(s, false, yapan: admin))?.alanlar as? [String: Bool], ["aktif": false])
        XCTAssertEqual(alanlar(.konumKontrolu(s, true, yapan: admin))?.alanlar as? [String: Bool], ["locationCheckEnabled": true])
        let sil = YonetimYazimi.subeSil(s, kullanici: 3, yapan: admin)
        XCTAssertEqual(sil.ayrinti, "Şube: Merkez (merkez). Kalan kullanıcı kaydı: 3.")
        XCTAssertEqual(sil.yazimSayisi, 2)
    }

    // MARK: Kullanıcı

    func testKendisiVeBaskaAdminDegistirilemez() {
        let hedefler = [kisi("a1", "", .admin), kisi("a2", "", .admin), kisi("a1", "", .garson)]
        for k in hedefler {
            XCTAssertNil(YonetimYazimi.kullaniciAktif(k, false, yapan: admin))
            XCTAssertNil(YonetimYazimi.kullaniciSil(k, yapan: admin))
            XCTAssertNil(YonetimYazimi.kullaniciDuzenle(k, ad: "x", rol: .garson, yapan: admin))
        }
        XCTAssertTrue(YonetimYazimi.topluPasif(hedefler, subeId: "s1", yapan: admin).isEmpty)
        var mudur = admin
        mudur.rol = .mudur
        XCTAssertNil(YonetimYazimi.kullaniciSil(kisi("g1"), yapan: mudur))
    }

    func testKullaniciDuzenleme() {
        let asci = kisi("m1", "Burak", .mutfak)
        let ad = YonetimYazimi.kullaniciDuzenle(asci, ad: " Burak Ş ", rol: .mutfak, yapan: admin)
        XCTAssertEqual(alanlar(ad)?.alanlar as? [String: String], ["ad": "Burak Ş"], "rol seçilmediyse yazılmaz")
        let rol = YonetimYazimi.kullaniciDuzenle(asci, ad: "Burak", rol: .mudur, yapan: admin)
        XCTAssertEqual(alanlar(rol)?.alanlar as? [String: String], ["ad": "Burak", "rol": "mudur"])
        XCTAssertEqual(rol?.ayrinti, "Kullanıcı: Burak (m1), Rol: Mutfak → Müdür")
        XCTAssertNil(YonetimYazimi.kullaniciDuzenle(asci, ad: "Burak", rol: .admin, yapan: admin), "admin yapılamaz")
        XCTAssertNil(YonetimYazimi.kullaniciDuzenle(asci, ad: "Burak", rol: .bar, yapan: admin))
    }

    func testTopluPasifParcalari() {
        let hepsi = (0..<900).map { kisi("u\($0)") } + [kisi("a2", "", .admin), kisi("p", aktif: false)]
        let hedefler = TopluPasif.hedefler(hepsi, secili: Set(hepsi.map(\.id) + ["silinmis"]), yapan: admin)
        XCTAssertEqual(hedefler.count, 900)
        let p = YonetimYazimi.topluPasif(hedefler, subeId: "s1", yapan: admin)
        XCTAssertEqual(p.map(\.yazimSayisi), [400, 400, 103], "denetim kaydı dahil en çok 400")
        XCTAssertEqual(Set(p.flatMap(\.islemler).compactMap { i -> String? in if case .guncelle(let y, _) = i { return y } else { return nil } }).count, 900)
        XCTAssertTrue(YonetimYazimi.topluPasif([], subeId: "s1", yapan: admin).isEmpty)
        XCTAssertEqual(TopluPasif.Sonuc(alinan: 399, alinamayan: 1, neden: "Erişim izniniz yok").metin,
                       "399 kullanıcı pasife alındı, 1 kullanıcı alınamadı (Erişim izniniz yok) ve hâlâ aktif.")
        XCTAssertEqual(TopluPasif.Sonuc(alinan: 2).metin, "2 kullanıcı pasife alındı.")
        XCTAssertEqual(TopluPasif.Sonuc(alinamayan: 2, neden: "x").metin, "2 kullanıcı alınamadı (x) ve hâlâ aktif.")
    }

    func testSuzgecVeArama() {
        let k = [kisi("1", "Ayşe Yılmaz"), kisi("2", "Işıl Çağ", kullanici: "isil"), kisi("3", "Selin", .mudur, aktif: false), kisi("4", "Ali", nil)]
        XCTAssertEqual(KullaniciSuzgeci.cipler(k).map(\.etiket), ["Tümü (4)", "Müdürler (1)", "Garsonlar (2)", "Aktif (3)", "Pasif (1)"], "boş rol çipi gizli")
        XCTAssertEqual(KullaniciSuzgeci.cipler([]).map(\.etiket), ["Tümü (0)", "Aktif (0)", "Pasif (0)"])
        func ara(_ s: String) -> [String] { KullaniciArama.suz(k, s).map(\.id) }
        XCTAssertEqual(ara("ayse YIL"), ["1"])
        XCTAssertEqual(ara("IŞIL cag"), ["2"])
        XCTAssertEqual(ara("@isil"), ["2"])
        XCTAssertEqual(ara(" @ "), ["1", "2", "3", "4"])
        XCTAssertEqual(ara("ayşe selin"), [])
        XCTAssertEqual(Kullanici.sirala(k).map(\.id), ["3", "1", "2", "4"])
        XCTAssertEqual(k[3].rolEtiketi, "Geçersiz rol")
        XCTAssertNil(Kullanici(id: "x", veri: ["rol": "patron"]).rol)
    }

    // MARK: Duyuru

    func testAdminDuyuruAlanlari() {
        let d = YeniDuyuru(gonderen: admin.subesinde(YeniDuyuru.herkes), subeAd: "Tüm Şubeler", hedef: nil, baslik: "B", metin: "M")
        XCTAssertEqual([d.alanlar["branchId"], d.alanlar["targetType"], d.alanlar["senderRole"], d.alanlar["branchName"]] as? [String], ["all", "all_staff", "admin", "Tüm Şubeler"])
        XCTAssertEqual(d.denetimMetni, "Başlık: B | Hedef: all_staff (Tüm Şubeler)")
        let s = YeniDuyuru(gonderen: admin.subesinde("s1"), subeAd: "Merkez", hedef: nil, baslik: "B", metin: "M")
        XCTAssertEqual([s.alanlar["branchId"], s.alanlar["targetType"], s.alanlar["targetBranchId"]] as? [String], ["s1", "branch", "s1"])
        let k = YeniDuyuru(gonderen: admin.subesinde("s1"), subeAd: "Merkez", hedef: EkipUyesi(id: "g1", ad: "Ali"), baslik: "B", metin: "M")
        XCTAssertEqual([k.alanlar["targetType"], k.alanlar["targetUserUid"]] as? [String], ["user", "g1"])
    }

    func testDuyuruKitlesiVeEtiketi() {
        let k = [kisi("g1"), kisi("m1", "", .mudur), kisi("a2", "", .admin), kisi("g2", sube: "s2")]
        let herkese = Duyuru(id: "1", subeId: "all", gonderenRol: "admin", hedefTipi: "all_staff")
        let subeye = Duyuru(id: "2", subeId: "s1", gonderenRol: "admin", hedefTipi: "branch")
        let mudurden = Duyuru(id: "3", subeId: "s1", gonderenUid: "m1", hedefTipi: "branch")
        XCTAssertEqual(herkese.kitle(k).map(\.id), ["g1", "m1", "g2"])
        XCTAssertEqual(subeye.kitle(k).map(\.id), ["g1", "m1"])
        XCTAssertEqual(mudurden.kitle(k).map(\.id), ["g1"])
        XCTAssertEqual([herkese, subeye, mudurden].map { $0.subede("s2") }, [true, false, false])
        let subeler = [SubeKaydi(id: "s1", bilgi: Sube(ad: "Merkez"))]
        XCTAssertEqual([herkese, subeye, Duyuru(id: "4", subeId: "yok", hedefTipi: "branch"), Duyuru(id: "5", subeId: "s1", hedefTipi: "user", hedefAd: "Ali")].map { $0.hedefEtiketi(subeler) },
                       ["Tüm Şubeler", "Şube: Merkez", "Şube: Silinmiş şube", "Personel: Ali"])
    }
}
