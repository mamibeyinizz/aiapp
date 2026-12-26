import Foundation

/// Giriş/çıkış ve oturumdaki kullanıcı (Android `AppViewModel` login / checkCurrentUser / logout).
@MainActor
final class OturumModel: ObservableObject {
    enum Durum: Equatable {
        case cikis
        case acik(Profil)
        /// Kullanıcı belgesi silindi, giriş hesabı henüz duruyor (`silmeyiTamamla`). Bu durumda hiçbir ekran veri dinlemez.
        case silmeYarim(uid: String)
    }

    @Published private(set) var durum: Durum = .cikis
    @Published private(set) var girisSuruyor = false
    @Published private(set) var girisHatasi: String?
    /// Giriş ekranında bir kez gösterilen bilgi ("Hesabınız silindi.").
    @Published private(set) var girisBilgisi: String?
    @Published private(set) var silmeSuruyor = false
    /// Yalnız `silmeYarim` ekranında gösterilir.
    @Published private(set) var silmeHatasi: String?

    let arkaUc: ArkaUc
    private let depo: UserDefaults
    private static let anahtar = "oturum.profil"
    /// Belgesi silinmeye başlanan hesap: uygulama kapansa ya da çıkış yapılsa da silme bu uid için tamamlanabilir.
    private static let silinenAnahtari = "hesap.silinen"

    static let kayitYok = "Kullanıcı kaydı bulunamadı."
    static let rolGecersiz = "Hesabınıza geçerli bir rol atanmamış. Lütfen yöneticinize başvurun."
    static let vardiyaAcik = "Önce vardiyanızı bitirin."
    /// Belgenin silinip silinmediği bilinmiyor; yeniden denemek iki durumda da doğru sonucu verir.
    static let baglantiKoptu = "Bağlantı koptu, silme tamamlanmamış olabilir. İnternet gelince yeniden deneyin."
    static let silindi = "Hesabınız silindi."
    static let silmeIcinGiris = "Hesabınızın silinmesi tamamlanmadı. Tamamlamak için aynı kullanıcı adı ve şifreyle yeniden giriş yapın."

    init(arkaUc: ArkaUc, depo: UserDefaults = .standard) {
        self.arkaUc = arkaUc
        self.depo = depo
        #if DEBUG
        if let p = (arkaUc as? DemoArkaUc)?.hazirProfil { ac(p) }
        #endif
        if let uid = arkaUc.oturumUid {
            if let p = kayitliProfil(), p.uid == uid {
                durum = .acik(p)
                Task { await profiliYenile() }
            } else if depo.string(forKey: Self.silinenAnahtari) == uid {
                durum = .silmeYarim(uid: uid)
            } else {
                // iOS anahtar zinciri uygulama silinse de kalır: yerel kaydı olmayan eski oturum kapatılır.
                arkaUc.cikisYap()
            }
        }
        arkaUc.oturumDususunuDinle { [weak self] in self?.oturumDustu() }
    }

    func girisYap(kullaniciAdi: String, sifre: String, isletmeKodu: String = "") async {
        guard !girisSuruyor else { return }
        girisBilgisi = nil
        let bos = kullaniciAdi.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || sifre.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        if bos { girisHatasi = GirisPlani.bosHata; return }
        let plan: GirisPlani.Plan
        switch GirisPlani.olustur(kullaniciAdi: kullaniciAdi, kod: OzellikBayraklari.ISLETME_KODU_ENABLED ? isletmeKodu : "") {
        case .success(let p): plan = p
        case .failure(let h): girisHatasi = h.mesaj; return
        }

        girisSuruyor = true
        girisHatasi = nil
        defer { girisSuruyor = false }
        do {
            let uid = try await GirisPlani.yurut(plan) { try await self.arkaUc.girisYap(eposta: $0, sifre: sifre) }
            await girisSonrasi(uid)
        } catch {
            girisHatasi = GirisPlani.hataMesaji(plan, error)
        }
    }

    private func girisSonrasi(_ uid: String) async {
        do {
            switch try await arkaUc.kullaniciKaydi(uid: uid) {
            case .gecerli(let p):
                silmeIsaretiniKaldir(uid)  // silme başlamadan düşmüş; hesap yerinde
                ac(p)
            case .yok where depo.string(forKey: Self.silinenAnahtari) == uid: yarimBirak(uid)
            case .yok: girisiReddet(Self.kayitYok)
            case .gecersizRol: girisiReddet(Self.rolGecersiz)
            }
        } catch {
            girisiReddet(VeriHatasi.donustur(error).islemMesaji(Self.kayitYok))
        }
    }

    private func girisiReddet(_ mesaj: String) {
        arkaUc.cikisYap()
        girisHatasi = mesaj
    }

    /// Kayıtlı oturumla açılışta kullanıcı belgesini tazeler; silinmiş/geçersiz hesap çıkışa düşer, ağ hatası oturumu bozmaz.
    func profiliYenile() async {
        guard case .acik(let p) = durum, let kayit = try? await arkaUc.kullaniciKaydi(uid: p.uid) else { return }
        guard case .acik(let simdiki) = durum, simdiki.uid == p.uid else { return }
        switch kayit {
        case .gecerli(let yeni): ac(yeni)
        case .yok where depo.string(forKey: Self.silinenAnahtari) == p.uid: yarimBirak(p.uid)
        default: cikisYap()
        }
    }

    // MARK: Hesabımı Sil

    /// Sıra: vardiya → şifre → `users/{uid}` → giriş hesabı → yerel veri. Ters sırada belge silinemez (kural kendi oturumunu ister).
    /// Dönen metin silme başlamadan düşen adımın hatasıdır; belge silindikten sonrası `silmeYarim` ekranında sürer.
    func hesabiSil(sifre: String) async -> String? {
        guard case .acik(let p) = durum, p.rol != .admin, !silmeSuruyor else { return nil }
        if sifre.isEmpty { return "Şifrenizi girin." }
        silmeSuruyor = true
        defer { silmeSuruyor = false }
        do {
            // Müdürün vardiyası yok. Pasif hesap vardiyasını okuyamaz ve bitiremez; bu, silmesini engellemez.
            if p.rol != .mudur, try await acikVardiyaVar(p.uid) { return Self.vardiyaAcik }
            try await arkaUc.sifreyiDogrula(sifre)
        } catch { return Self.silinmediMesaji(error) }

        guard case .acik(let simdiki) = durum, simdiki.uid == p.uid, simdiki.rol != .admin else { return nil }
        depo.set(p.uid, forKey: Self.silinenAnahtari)
        do { try await arkaUc.kullaniciBelgesiniSil(uid: p.uid) } catch {
            // Yanıt kaybolmuş olabilir: belge gerçekten gittiyse geri dönülecek hesap kalmamıştır, silme sürer.
            guard (try? await arkaUc.kullaniciKaydi(uid: p.uid)) == .yok else {
                return error as? VeriHatasi == .ag ? Self.baglantiKoptu : Self.silinmediMesaji(error)
            }
        }
        yarimBirak(p.uid)
        await girisHesabiniSil(p.uid)
        return nil
    }

    /// "Yeniden dene".
    func silmeyiTamamla() async {
        guard case .silmeYarim(let uid) = durum, !silmeSuruyor else { return }
        silmeSuruyor = true
        defer { silmeSuruyor = false }
        await girisHesabiniSil(uid)
    }

    private func acikVardiyaVar(_ uid: String) async throws -> Bool {
        do { return try await arkaUc.acikVardiyaVar(uid: uid) } catch VeriHatasi.izin { return false }
    }

    private func yarimBirak(_ uid: String) {
        depo.removeObject(forKey: Self.anahtar)
        silmeHatasi = nil
        durum = .silmeYarim(uid: uid)
    }

    private func girisHesabiniSil(_ uid: String) async {
        silmeHatasi = nil
        do { try await arkaUc.girisHesabiniSil(uid: uid) } catch {
            switch error as? GirisHatasi {
            case .oturumGecersiz:
                // Yeni giriş hem oturumu tazeler hem yarım silmeyi yeniden açar (girisSonrasi).
                cikisYap()
                girisHatasi = Self.silmeIcinGiris
            case .ag: silmeHatasi = "İnternet bağlantısı yok ya da zayıf."
            default: silmeHatasi = "Sunucu isteği kabul etmedi."
            }
            return
        }
        arkaUc.yerelVeriyiSil()
        silmeIsaretiniKaldir(uid)
        depo.removeObject(forKey: CagrilarModel.gizlemeAnahtari)
        kapat()
        girisBilgisi = Self.silindi
    }

    private func silmeIsaretiniKaldir(_ uid: String) {
        if depo.string(forKey: Self.silinenAnahtari) == uid { depo.removeObject(forKey: Self.silinenAnahtari) }
    }

    private static func silinmediMesaji(_ hata: Error) -> String {
        let neden: String
        switch (hata as? GirisHatasi, hata as? VeriHatasi) {
        case (.kimlik, _): neden = "Şifre hatalı."
        case (.ag, _), (_, .ag): neden = "İnternet bağlantısı yok ya da zayıf."
        case (.cokDeneme, _): neden = "Çok fazla deneme yapıldı, biraz bekleyin."
        case (.oturumGecersiz, _): neden = "Oturumunuzun süresi doldu. Çıkış yapıp yeniden girin."
        case (_, .izin): neden = "Sunucu silmeye izin vermedi."
        default: neden = "İşlem tamamlanamadı."
        }
        return neden + " Hiçbir şey silinmedi."
    }

    /// `users.fcmToken` alanına DOKUNMAZ: alan tek değerlidir ve Android'in bildirim anahtarını taşır.
    func cikisYap() {
        kapat()
        arkaUc.cikisYap()
    }

    private func oturumDustu() {
        guard case .acik(let p) = durum, arkaUc.oturumUid != p.uid else { return }
        kapat()
    }

    private func ac(_ p: Profil) {
        depo.set(["uid": p.uid, "rol": p.rol.rawValue, "subeId": p.subeId, "ad": p.ad, "kullaniciAdi": p.kullaniciAdi], forKey: Self.anahtar)
        if durum != .acik(p) { durum = .acik(p) }
    }

    private func kapat() {
        depo.removeObject(forKey: Self.anahtar)
        girisHatasi = nil
        durum = .cikis
    }

    private func kayitliProfil() -> Profil? {
        guard let k = depo.dictionary(forKey: Self.anahtar) as? [String: String],
              let uid = k["uid"], let rol = k["rol"].flatMap(Rol.init(rawValue:)) else { return nil }
        return Profil(uid: uid, rol: rol, subeId: k["subeId"] ?? "", ad: k["ad"] ?? "", kullaniciAdi: k["kullaniciAdi"] ?? "")
    }
}
