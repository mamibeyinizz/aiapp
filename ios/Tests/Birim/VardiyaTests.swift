import XCTest
@testable import QRServis

final class VardiyaZamaniTests: XCTestCase {
    private var takvim: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "Europe/Istanbul")!
        return c
    }()

    private func an(_ ay: Int, _ gun: Int, _ sa: Int, _ dk: Int, _ sn: Int = 0) -> Date {
        takvim.date(from: DateComponents(year: 2026, month: ay, day: gun, hour: sa, minute: dk, second: sn))!
    }

    func testGecenSureVeBaslangic() {
        let t = an(5, 2, 21, 0)
        XCTAssertEqual(VardiyaZamani.gecenSure(t.addingTimeInterval(-59), simdi: t), .sure("1 dk'dan kısa"))
        XCTAssertEqual(VardiyaZamani.gecenSure(t.addingTimeInterval(-(21 * 3600 + 23 * 60)), simdi: t), .sure("21 sa 23 dk"))
        XCTAssertEqual(VardiyaZamani.gecenSure(t.addingTimeInterval(-30 * 3600 - 1), simdi: t), .cokUzun)
        XCTAssertEqual(VardiyaZamani.gecenSure(nil, simdi: t), .okunamadi)
        XCTAssertEqual(VardiyaZamani.gecenSure(t.addingTimeInterval(5), simdi: t), .okunamadi)
        XCTAssertEqual(GoreliZaman.vardiyaBaslangici(an(5, 2, 9, 5), simdi: t, takvim: takvim), "09:05")
        XCTAssertEqual(GoreliZaman.vardiyaBaslangici(an(5, 1, 23, 59), simdi: t, takvim: takvim), "dün 23:59")
        XCTAssertEqual(GoreliZaman.vardiyaBaslangici(an(4, 30, 8, 0), simdi: t, takvim: takvim), "30.04 08:00")
    }

    func testAyrintiliSure() {
        let beklenen: [(Double, String?)] = [
            (0, "0 saniye"), (37, "37 saniye"), (60, "1 dakika"), (157, "2 dakika 37 saniye"), (3600, "1 saat"), (3605, "1 saat 5 saniye"),
            (4357, "1 saat 12 dakika 37 saniye"), (30 * 3600, "30 saat"), (30 * 3600 + 1, nil), (-1, nil),
        ]
        for (s, m) in beklenen { XCTAssertEqual(VardiyaZamani.ayrintiliSure(s), m, "\(s)") }
    }

    func testMolaSatirlariVeSayisi() {
        let b = an(5, 2, 12, 0)
        func satir(_ m: Mola, _ simdi: Date) -> String {
            let s = VardiyaZamani.molaSatiri(m, simdi: simdi, takvim: takvim)
            return s.metin + (s.uyari ? " !" : "")
        }
        XCTAssertEqual(satir(Mola(id: "1", baslangic: b, bitis: b.addingTimeInterval(900)), b), "12:00 – 12:15 (15 dakika)")
        XCTAssertEqual(satir(Mola(id: "1", baslangic: b, bitis: b.addingTimeInterval(59)), b), "12:00 – 12:00 (1 dk'dan kısa)")
        XCTAssertEqual(satir(Mola(id: "1", baslangic: b, bitis: b.addingTimeInterval(3600)), b), "12:00 – 13:00 (1 saat)", "biten uzun mola uyarı almaz")
        XCTAssertEqual(satir(Mola(id: "1", baslangic: b), b.addingTimeInterval(1799)), "12:00 – Devam ediyor (29 dakika 59 saniye)")
        XCTAssertEqual(satir(Mola(id: "1", baslangic: b), b.addingTimeInterval(1800)), "12:00 – Devam ediyor (30 dakika) · uzun mola !")
        XCTAssertEqual(satir(Mola(id: "1"), b), "Başlangıç okunamadı")

        func biten(_ sn: Double) -> Mola { Mola(id: "\(sn)", baslangic: b, bitis: b.addingTimeInterval(sn)) }
        XCTAssertEqual(VardiyaZamani.molaSayisi([]), "mola yok")
        XCTAssertEqual(VardiyaZamani.molaSayisi([biten(12)]), "1 kısa mola")
        XCTAssertEqual(VardiyaZamani.molaSayisi([biten(60), Mola(id: "s", baslangic: b)]), "2 mola")
        XCTAssertEqual(VardiyaZamani.molaSayisi([biten(900), biten(5), Mola(id: "x")]), "1 mola · 1 kısa")
    }

    func testMolaEsikleri() {
        let b = an(5, 2, 12, 0)
        XCTAssertTrue(VardiyaZamani.bitirmeOnayiGerekir(b, simdi: b.addingTimeInterval(29.9)))
        XCTAssertFalse(VardiyaZamani.bitirmeOnayiGerekir(b, simdi: b.addingTimeInterval(30)))
        XCTAssertFalse(VardiyaZamani.bitirmeOnayiGerekir(b, simdi: b.addingTimeInterval(-1)))
        XCTAssertFalse(VardiyaZamani.bitirmeOnayiGerekir(nil, simdi: b))
        XCTAssertNil(VardiyaZamani.uzunMolaEtiketi(b, simdi: b.addingTimeInterval(1799)))
        XCTAssertEqual(VardiyaZamani.uzunMolaEtiketi(b, simdi: b.addingTimeInterval(34 * 60)), "Molada · 34 dk · uzun mola")
    }

    func testMetinVeEsiklerAndroidIleAyni() throws {
        let k = try DepoDosyasi.metin("app/src/main/java/com/example/utils/ShiftDateTimeUtils.kt")
        for m in [VardiyaZamani.cokUzunMesaji, VardiyaZamani.okunamadiMesaji, VardiyaZamani.birDakikadanKisa, "SHORT_BREAK_CONFIRM_MS = 30_000L", "SHORT_BREAK_LABEL_MS = 60_000L"] {
            XCTAssertTrue(k.contains(m), m)
        }
        let ekran = try DepoDosyasi.metin("app/src/main/java/com/example/viewmodel/AppViewModel.kt")
        XCTAssertTrue(ekran.contains(VardiyaModel.subeDisinda))
    }

    func testUzaklikVeSubeOkuma() {
        XCTAssertEqual(DemoKonum.subede.uzaklik(DemoKonum.subede), 0, accuracy: 0.001)
        XCTAssertEqual(Koordinat(enlem: 41, boylam: 29).uzaklik(Koordinat(enlem: 41.001, boylam: 29)), 111.2, accuracy: 0.5)
        XCTAssertEqual(Koordinat(enlem: 41, boylam: 29).uzaklik(Koordinat(enlem: 41, boylam: 29.001)), 83.9, accuracy: 0.5)
        XCTAssertEqual(Sube(veri: ["ad": "Merkez"]), Sube(ad: "Merkez"))
        XCTAssertEqual(Sube(veri: ["ad": "M", "locationCheckEnabled": false, "lat": 41, "lng": 29.5, "radius": 80]),
                       Sube(ad: "M", konumKontrolu: false, konum: Koordinat(enlem: 41, boylam: 29.5), yaricap: 80))
        XCTAssertNil(Sube(veri: ["lat": 41.0]).konum, "tek koordinat konum sayılmaz")
    }
}

@MainActor
final class VardiyaModelTests: XCTestCase {
    private let profil = Profil(uid: "u1", rol: .garson, subeId: "s", ad: "Ayşe", kullaniciAdi: "ayse")

    private func kur(_ konum: DemoKonum? = nil, acik: Bool = false, sinir: Double = 8, profil: Profil? = nil) -> (VardiyaModel, DemoArkaUc) {
        let arka = DemoArkaUc()
        if !acik { (arka.vardiya, arka.molalar) = (nil, []) }
        let m = VardiyaModel(arkaUc: arka, konum: konum ?? DemoKonum(), profil: profil ?? self.profil, mesgulSiniri: sinir)
        m.baslat()
        return (m, arka)
    }

    func testIzinVerilirVeSubedeyseTrueYazilir() async {
        let konum = DemoKonum()
        let (m, arka) = kur(konum)
        await m.vardiyayiBaslat()
        XCTAssertEqual(m.konumSorusu, .aciklama, "sistem penceresinden önce açıklama")
        XCTAssertEqual(konum.sorulan, 0)
        XCTAssertFalse(m.mesgul)
        m.konumSorusu = nil
        await m.izinIsteVeBaslat()
        XCTAssertEqual(konum.sorulan, 1)
        XCTAssertEqual(arka.yazilanKonum, .some(true))
        XCTAssertNotNil(m.acikVardiya)
        XCTAssertTrue(m.calisiyor)
        XCTAssertEqual(m.bildirim, "Vardiya başlatıldı")
    }

    func testIzinReddedilirseVardiyaYineAcilirFalseYazilir() async {
        let (m, arka) = kur(DemoKonum(izinYaniti: .reddedildi))
        await m.vardiyayiBaslat()
        await m.izinIsteVeBaslat()
        XCTAssertNotNil(m.acikVardiya)
        XCTAssertEqual(arka.yazilanKonum, .some(false))
        XCTAssertEqual(m.bildirim, "Vardiya başlatıldı. Konum doğrulanmadı.")
    }

    func testIzinOncedenKapaliysaSorarSonraKonumsuzBaslar() async {
        let konum = DemoKonum(izin: .reddedildi)
        let (m, arka) = kur(konum)
        await m.vardiyayiBaslat()
        XCTAssertEqual(m.konumSorusu, .izinKapali)
        XCTAssertNil(m.acikVardiya, "kendiliğinden konumsuz açılmaz")
        XCTAssertEqual(arka.yazmaSayisi, 0)
        await m.konumsuzBaslat()
        XCTAssertEqual(arka.yazilanKonum, .some(false))
        XCTAssertEqual(konum.sorulan, 0)
    }

    func testIzinVarAmaSubeDisindaEngellenir() async {
        let (m, arka) = kur(DemoKonum(izin: .verildi, sonuc: .success(DemoKonum.uzakta)))
        await m.vardiyayiBaslat()
        XCTAssertNil(m.acikVardiya)
        XCTAssertEqual(arka.yazmaSayisi, 0)
        XCTAssertEqual(m.bildirim, VardiyaModel.subeDisinda)
        XCTAssertNil(m.konumSorusu, "konumsuz başlatma seçeneği sunulmaz")
    }

    func testKonumHatalari() async {
        let (m, arka) = kur(DemoKonum(izin: .verildi, sonuc: .failure(.alinamadi)))
        await m.vardiyayiBaslat()
        XCTAssertNil(m.acikVardiya, "GPS alınamadı: engellenir, tekrar denenir")
        XCTAssertEqual(m.bildirim, VardiyaModel.konumAlinamadi)
        XCTAssertEqual(arka.yazmaSayisi, 0)
        for hata in [KonumHatasi.yaklasik, .izinYok] {
            let (m, arka) = kur(DemoKonum(izin: .verildi, sonuc: .failure(hata)))
            await m.vardiyayiBaslat()
            XCTAssertNotNil(m.acikVardiya)
            XCTAssertEqual(arka.yazilanKonum, .some(false), "\(hata)")
        }
    }

    func testKontrolKapaliysaKonumSorulmazAlanYazilmaz() async {
        for (sube, mesaj) in [(Sube(konumKontrolu: false, konum: DemoKonum.subede), "Vardiya başlatıldı"),
                              (Sube(), "Vardiya başlatıldı. Şube konumu ayarlanmamış.")] {
            let konum = DemoKonum()
            let (m, arka) = kur(konum)
            arka.sube = sube
            await m.vardiyayiBaslat()
            XCTAssertNotNil(m.acikVardiya)
            XCTAssertEqual(arka.yazilanKonum, .some(nil))
            XCTAssertEqual(konum.sorulan, 0)
            XCTAssertEqual(m.bildirim, mesaj)
        }
    }

    func testAcikVardiyaVarkenIkincisiAcilmaz() async {
        let (m, arka) = kur(DemoKonum(izin: .verildi), acik: true)
        await m.vardiyayiBaslat()
        await m.konumsuzBaslat()
        XCTAssertEqual(arka.yazmaSayisi, 0)
        let (n, arka2) = kur(profil: Profil(uid: "u1", rol: .mutfak, subeId: "", ad: "", kullaniciAdi: "x"))
        await n.vardiyayiBaslat()
        XCTAssertEqual(n.bildirim, "Şube bilgisi bulunamadı.")
        XCTAssertEqual(arka2.yazmaSayisi, 0)
    }

    func testMolaVeBitirme() async {
        let (m, arka) = kur(acik: true)
        XCTAssertEqual(m.molalar.map(\.id), ["m2", "m1"])
        await m.molaDegistir()
        XCTAssertEqual(m.acikVardiya?.molada, true)
        XCTAssertFalse(m.calisiyor, "molada çağrı sesi çalmaz")
        XCTAssertTrue(m.kisaMola, "yeni başlayan mola bitirilirken onay istenir")
        XCTAssertEqual(m.molalar.count, 3)
        XCTAssertNil(m.molalar[0].bitis)
        await m.molaDegistir()
        XCTAssertEqual(m.acikVardiya?.molada, false)
        XCTAssertNotNil(m.molalar[0].bitis)
        XCTAssertEqual(m.bildirim, "Moladan dönüldü")
        await m.vardiyayiBitir()
        XCTAssertEqual(m.durum, .kapali)
        XCTAssertEqual(m.molalar, [])
        XCTAssertEqual(m.bildirim, "Vardiya sonlandırıldı")
        XCTAssertEqual(arka.yazmaSayisi, 3)
    }

    func testMolalarVardiyaSunucuyaYazilincaDinlenir() {
        let (m, arka) = kur()
        arka.molalar = [Mola(id: "x")]
        arka.vardiya = Vardiya(id: "yeni", yazildi: false)
        XCTAssertEqual(m.molalar, [], "yazılmamış vardiyanın molaları okunmaz")
        arka.vardiya = Vardiya(id: "yeni")
        XCTAssertEqual(m.molalar.map(\.id), ["x"])
        arka.vardiya = Vardiya(id: "yeni", molada: true, yazildi: false)
        XCTAssertEqual(m.molalar.map(\.id), ["x"], "bekleyen mola yazması dinlemeyi kesmez")
    }

    func testHatalarVeCiftDokunma() async {
        let (m, arka) = kur(acik: true)
        arka.yazmaHatasi = .ag
        await m.molaDegistir()
        XCTAssertEqual(m.acikVardiya?.molada, false)
        XCTAssertNotNil(m.bildirim)
        XCTAssertFalse(m.mesgul)
        arka.yazmaHatasi = nil
        async let a: Void = m.molaDegistir()
        async let b: Void = m.molaDegistir()
        _ = await (a, b)
        XCTAssertEqual(m.acikVardiya?.molada, true, "çift dokunma molayı açıp kapatmaz")
    }
}
