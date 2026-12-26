import XCTest
@testable import QRServis

/// shared/test-vectors/isletme-kodu.json: Kotlin ve TS testlerinin okuduğu dosyanın aynısı.
final class IsletmeKoduTests: XCTestCase {
    private func vektorler() throws -> [String: Any] {
        let v = try JSONSerialization.jsonObject(with: DepoDosyasi.oku("shared/test-vectors/isletme-kodu.json"))
        return try XCTUnwrap(v as? [String: Any])
    }

    func testEpostaVektorleri() throws {
        let liste = try XCTUnwrap(vektorler()["eposta"] as? [[String: Any]])
        XCTAssertGreaterThan(liste.count, 5)
        for v in liste {
            let ad = v["kullaniciAdi"] as? String ?? ""
            let sonuc = try? IsletmeKodu.eposta(kullaniciAdi: ad, kod: v["kod"] as? String)
            XCTAssertEqual(sonuc, v["beklenen"] as? String, "\(v)")
        }
    }

    func testKodGecerliligi() throws {
        let v = try vektorler()
        for k in try XCTUnwrap(v["kodGecerli"] as? [String]) { XCTAssertTrue(IsletmeKodu.gecerli(k), k) }
        for k in try XCTUnwrap(v["kodGecersiz"] as? [String]) { XCTAssertFalse(IsletmeKodu.gecerli(k), k) }
        XCTAssertEqual(IsletmeKodu.ayrilmis, Set(try XCTUnwrap(v["ayrilmis"] as? [String])))
        for k in IsletmeKodu.ayrilmis where k.count >= 3 { XCTAssertEqual(IsletmeKodu.dogrula(k), .ayrilmis) }
    }

    func testAyristirVeGosterim() throws {
        let v = try vektorler()
        for x in try XCTUnwrap(v["ayristir"] as? [[String: Any]]) {
            let beklenen = IsletmeKodu.Ayrisim(kullaniciAdi: x["kullaniciAdi"] as! String, kod: x["kod"] as? String)
            XCTAssertEqual(IsletmeKodu.ayristir(x["girdi"] as! String), beklenen, "\(x)")
        }
        for x in try XCTUnwrap(v["gosterim"] as? [[String: Any]]) {
            XCTAssertEqual(IsletmeKodu.gosterim(kullaniciAdi: x["kullaniciAdi"] as! String, kod: x["kod"] as? String), x["beklenen"] as? String)
        }
    }
}

@MainActor
final class GirisPlaniTests: XCTestCase {
    private func plan(_ ad: String, _ kod: String = "") throws -> GirisPlani.Plan {
        try GirisPlani.olustur(kullaniciAdi: ad, kod: kod).get()
    }

    private func calistir(_ p: GirisPlani.Plan, _ yanit: @escaping (String) -> GirisHatasi?) async -> (hata: GirisHatasi?, denenen: [String]) {
        var denenen: [String] = []
        do {
            _ = try await GirisPlani.yurut(p) { e in
                denenen.append(e)
                if let h = yanit(e) { throw h }
                return "uid"
            }
            return (nil, denenen)
        } catch { return (error as? GirisHatasi, denenen) }
    }

    func testKodsuzTekDeneme() async throws {
        let p = try plan("Mehmet")
        XCTAssertEqual(p.epostalar, ["mehmet@qrservis.local"])
        let (hata, denenen) = await calistir(p) { _ in .kimlik }
        XCTAssertEqual(denenen.count, 1)
        XCTAssertEqual(GirisPlani.hataMesaji(p, try XCTUnwrap(hata)), "Kullanıcı adı veya şifre hatalı")
    }

    func testKodluOnceYeniSonraEski() async throws {
        let p = try plan("mehmet", " KafeAdi ")
        XCTAssertEqual(p.epostalar, ["mehmet+kafeadi@qrservis.local", "mehmet@qrservis.local"])
        let (hata, denenen) = await calistir(p) { $0.contains("+") ? .kimlik : nil }
        XCTAssertNil(hata)
        XCTAssertEqual(denenen.count, 2)
        let ilk = await calistir(p) { _ in nil }
        XCTAssertEqual(ilk.denenen.count, 1)
    }

    func testKullaniciAdindakiKodOnceliklidir() throws {
        XCTAssertEqual(try plan("mehmet@kafeadi", "baska").epostalar.first, "mehmet+kafeadi@qrservis.local")
        XCTAssertEqual(try plan("mehmet @kafeadi").epostalar.first, "mehmet+kafeadi@qrservis.local")
    }

    func testKimlikHatasindaEnCokIkiIstekVeGenelMesaj() async throws {
        let p = try plan("mehmet", "kafeadi")
        let (hata, denenen) = await calistir(p) { _ in .kimlik }
        XCTAssertEqual(denenen.count, GirisPlani.maxDeneme)
        XCTAssertEqual(GirisPlani.hataMesaji(p, try XCTUnwrap(hata)), GirisPlani.genelHata)
    }

    func testAgVeDevreDisiHatasindaYedekDenenmez() async throws {
        let p = try plan("mehmet", "kafeadi")
        for h in [GirisHatasi.ag, .devreDisi, .cokDeneme] {
            let (hata, denenen) = await calistir(p) { _ in h }
            XCTAssertEqual(denenen.count, 1)
            XCTAssertEqual(GirisPlani.hataMesaji(p, try XCTUnwrap(hata)), h.mesaj)
        }
    }

    func testGecersizGirdiIstekYapmaz() {
        for (ad, kod) in [("mehmet", "-x"), ("mehmet@admin", ""), ("@kafeadi", ""), ("meh+met", "kafeadi"), ("", "")] {
            XCTAssertThrowsError(try plan(ad, kod), "\(ad) \(kod)")
        }
        XCTAssertEqual(try plan("meh+met").epostalar, ["meh+met@qrservis.local"])
    }

    func testAuthHataKodlari() {
        XCTAssertEqual(GirisHatasi(authKodu: 17009), .kimlik)
        XCTAssertEqual(GirisHatasi(authKodu: 17004), .kimlik)
        XCTAssertEqual(GirisHatasi(authKodu: 17011), .kimlik)
        XCTAssertEqual(GirisHatasi(authKodu: 17020), .ag)
        XCTAssertEqual(GirisHatasi(authKodu: 17010), .cokDeneme)
        XCTAssertEqual(GirisHatasi(authKodu: 17005), .devreDisi)
        for kod in [17014, 17017, 17021] { XCTAssertEqual(GirisHatasi(authKodu: kod), .oturumGecersiz) }
        XCTAssertEqual(GirisHatasi(authKodu: 99999), .diger)
    }
}
