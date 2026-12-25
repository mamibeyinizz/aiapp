import Foundation

/// Kişinin vardiyası ve molaları: Vardiyam sekmesi, Çağrılar'daki vardiya kartı ve çıkış uyarısı (garson, mutfak, bar, komi).
@MainActor
final class VardiyaModel: ObservableObject {
    enum Durum: Equatable {
        case bilinmiyor
        case kapali
        case acik(Vardiya)
    }

    @Published private(set) var durum: Durum = .bilinmiyor
    @Published private(set) var molalar: [Mola] = []
    @Published private(set) var sube: Sube?
    @Published private(set) var serit: VeriHatasi?
    /// Yazma sürüyor: düğmeler kapalı.
    @Published private(set) var mesgul = false
    @Published var konumSorusu: KonumSorusu?
    @Published var bildirim: String?

    nonisolated static let subeDisinda = "İşyerinde olmadığınız için vardiya başlatılamıyor. Restorana geldiğinizde tekrar deneyin."
    nonisolated static let konumAlinamadi = "Gerçek cihaz GPS konumu alınamadı, lütfen açık bir alanda tekrar deneyin."

    private let arkaUc: ArkaUc
    private let konum: KonumServisi
    private let profil: Profil
    private let saat: () -> Date
    private let mesgulSiniri: TimeInterval
    /// İzin penceresi ve GPS yanıtı dahil.
    private let konumSiniri: TimeInterval = 60
    private var bitirenler: [String: DinlemeyiBitir] = [:]
    private var dinlenenMola: String?
    private var hatalar: [String: VeriHatasi] = [:]
    private var islemNo = 0

    /// `mesgulSiniri`: çevrimdışı yazma yanıt vermeden bekler; düğmeler bu kadar saniye sonra yine de açılır (Android: 8 sn).
    init(arkaUc: ArkaUc, konum: KonumServisi, profil: Profil, mesgulSiniri: TimeInterval = 8, saat: @escaping () -> Date = Date.init) {
        self.arkaUc = arkaUc
        self.konum = konum
        self.profil = profil
        self.mesgulSiniri = mesgulSiniri
        self.saat = saat
    }

    var acikVardiya: Vardiya? {
        if case .acik(let v) = durum { return v }
        return nil
    }

    /// Vardiya açık ve molada değil: çağrı sesi yalnız bu durumda çalar.
    var calisiyor: Bool { acikVardiya.map { !$0.molada } ?? false }

    // MARK: Dinleme

    func baslat() {
        if bitirenler["vardiya"] == nil {
            bitirenler["vardiya"] = arkaUc.acikVardiyayiDinle(uid: profil.uid) { [weak self] sonuc in
                guard let self else { return }
                switch sonuc {
                case .success(let v):
                    hataBildir("vardiya", nil)
                    let yeni = v.map(Durum.acik) ?? .kapali
                    if durum != yeni {
                        durum = yeni
                        mesgulBitir()  // yazma cihazda uygulandı; çevrimdışıyken sunucu yanıtı beklenmez
                    }
                    molalariIzle(v)
                case .failure(let h): hataBildir("vardiya", h)
                }
            }
        }
        if bitirenler["sube"] == nil, !profil.subeId.isEmpty {
            bitirenler["sube"] = arkaUc.subeyiDinle(subeId: profil.subeId) { [weak self] s in
                if self?.sube != s { self?.sube = s }
            }
        }
    }

    func durdur() {
        bitirenler.values.forEach { $0() }
        bitirenler = [:]
        dinlenenMola = nil
    }

    func tekrarDene() {
        durdur()
        hatalar = [:]
        serit = nil
        baslat()
    }

    /// Mola okuma kuralı vardiya belgesine bakar: vardiya sunucuya yazılmadan dinlenirse kalıcı "izin yok" alınır.
    private func molalariIzle(_ v: Vardiya?) {
        guard dinlenenMola != v?.id else { return }
        bitirenler.removeValue(forKey: "molalar")?()
        dinlenenMola = nil
        if !molalar.isEmpty { molalar = [] }
        guard let v, v.yazildi else { return }
        let vardiyaId = v.id
        dinlenenMola = vardiyaId
        bitirenler["molalar"] = arkaUc.molalariDinle(vardiyaId: vardiyaId) { [weak self] sonuc in
            guard let self else { return }
            switch sonuc {
            case .success(let m):
                hataBildir("molalar", nil)
                if molalar != m { molalar = m }
            case .failure(let h): hataBildir("molalar", h)
            }
        }
    }

    private func hataBildir(_ kaynak: String, _ hata: VeriHatasi?) {
        hatalar[kaynak] = hata
        let yeni = VeriHatasi.enOnemli(hatalar.values)
        if serit != yeni { serit = yeni }
    }

    // MARK: Vardiya başlatma

    /// "Vardiyayı Başlat". Konum izni yoksa önce pencere açılır; kontrol kapalıysa konum hiç sorulmaz.
    func vardiyayiBaslat() async {
        await islem(sinir: konumSiniri) {
            guard let sube = try await self.guncelSube() else { return }
            guard sube.konumKontrolu, let hedef = sube.konum else {
                try await self.vardiyayiYaz(nil, sube.konumKontrolu ? "Vardiya başlatıldı. Şube konumu ayarlanmamış." : "Vardiya başlatıldı")
                return
            }
            switch self.konum.izin {
            case .sorulmadi: self.konumSorusu = .aciklama
            case .reddedildi: self.konumSorusu = .izinKapali
            case .verildi: try await self.dogrulaVeYaz(hedef, sube.yaricap)
            }
        }
    }

    /// Açıklama penceresinde "Devam": sistem izin penceresi, sonra vardiya. Ret vardiyayı engellemez (App Store 5.1.2(i)).
    func izinIsteVeBaslat() async {
        await islem(sinir: konumSiniri) {
            guard let sube = try await self.guncelSube() else { return }
            guard let hedef = sube.konum, await self.konum.izinIste() == .verildi else { return try await self.konumsuzYaz() }
            try await self.dogrulaVeYaz(hedef, sube.yaricap)
        }
    }

    /// İzni kapalı olan kişinin bilerek seçtiği "Konumsuz Başlat".
    func konumsuzBaslat() async {
        await islem { try await self.konumsuzYaz() }
    }

    private func guncelSube() async throws -> Sube? {
        if acikVardiya != nil { bildirim = "Zaten açık bir vardiyanız var."; return nil }
        if profil.subeId.isEmpty { bildirim = "Şube bilgisi bulunamadı."; return nil }
        let s: Sube?
        do { s = try await arkaUc.subeyiOku(subeId: profil.subeId) } catch {
            bildirim = VeriHatasi.donustur(error).islemMesaji("Şube verisi okunamadı.")
            return nil
        }
        if s == nil { bildirim = "Şube bulunamadı." }
        return s
    }

    private func dogrulaVeYaz(_ hedef: Koordinat, _ yaricap: Double) async throws {
        let yer: Koordinat
        do { yer = try await konum.konum(.vardiya) } catch KonumHatasi.alinamadi {
            bildirim = Self.konumAlinamadi
            return
        } catch {
            return try await konumsuzYaz()  // izin yok ya da yalnız yaklaşık konum veriliyor
        }
        guard yer.uzaklik(hedef) <= yaricap else { bildirim = Self.subeDisinda; return }
        try await vardiyayiYaz(true, "Vardiya başlatıldı")
    }

    private func konumsuzYaz() async throws {
        try await vardiyayiYaz(false, "Vardiya başlatıldı. Konum doğrulanmadı.")
    }

    private func vardiyayiYaz(_ konumDogrulandi: Bool?, _ mesaj: String) async throws {
        guard acikVardiya == nil else { return }
        do {
            try await arkaUc.vardiyaBaslat(uid: profil.uid, ad: profil.ad.isEmpty ? profil.kullaniciAdi : profil.ad,
                                           subeId: profil.subeId, konumDogrulandi: konumDogrulandi)
            bildirim = mesaj
        } catch { throw IslemHatasi(hata: error, varsayilan: "Vardiya başlatılamadı.") }
    }

    // MARK: Mola ve bitirme

    /// 30 saniyeden kısa mola bitirilmeden önce sorulur.
    var kisaMola: Bool { VardiyaZamani.bitirmeOnayiGerekir(acikVardiya?.molaBaslangic, simdi: saat()) && acikVardiya?.molada == true }

    func molaDegistir() async {
        await islem {
            guard let v = self.acikVardiya else { self.bildirim = "Açık vardiya bulunamadı"; return }
            do {
                if v.molada { try await self.arkaUc.moladanDon(vardiyaId: v.id) } else { try await self.arkaUc.molayaCik(vardiyaId: v.id) }
                self.bildirim = v.molada ? "Moladan dönüldü" : "Molaya çıkıldı"
            } catch { throw IslemHatasi(hata: error, varsayilan: v.molada ? "Moladan dönülemedi." : "Molaya çıkılamadı.") }
        }
    }

    func vardiyayiBitir() async {
        await islem {
            do {
                try await self.arkaUc.vardiyayiBitir(uid: self.profil.uid)
                self.bildirim = "Vardiya sonlandırıldı"
            } catch { throw IslemHatasi(hata: error, varsayilan: "Vardiya bitirilemedi.") }
        }
    }

    private struct IslemHatasi: Error {
        var hata: Error
        var varsayilan: String
    }

    private func mesgulBitir() {
        islemNo += 1
        if mesgul { mesgul = false }
    }

    /// Çift dokunma koruması: işlem sürerken ikincisi yok sayılır.
    private func islem(sinir: TimeInterval? = nil, _ is_: () async throws -> Void) async {
        guard !mesgul else { return }
        mesgul = true
        islemNo += 1
        let no = islemNo
        let birak = Task { [weak self, sure = sinir ?? mesgulSiniri] in
            try? await Task.sleep(nanoseconds: UInt64(sure * 1_000_000_000))
            if !Task.isCancelled, self?.islemNo == no { self?.mesgulBitir() }
        }
        do { try await is_() } catch let h as IslemHatasi {
            bildirim = VeriHatasi.donustur(h.hata).islemMesaji(h.varsayilan)
        } catch { bildirim = VeriHatasi.donustur(error).islemMesaji("İşlem tamamlanamadı.") }
        birak.cancel()
        if islemNo == no { mesgulBitir() }
    }
}
