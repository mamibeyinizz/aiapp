import Foundation

/// Giriş/çıkış ve oturumdaki kullanıcı (Android `AppViewModel` login / checkCurrentUser / logout).
@MainActor
final class OturumModel: ObservableObject {
    enum Durum: Equatable {
        case cikis
        case acik(Profil)
    }

    @Published private(set) var durum: Durum = .cikis
    @Published private(set) var girisSuruyor = false
    @Published private(set) var girisHatasi: String?

    let arkaUc: ArkaUc
    private let depo: UserDefaults
    private static let anahtar = "oturum.profil"

    static let kayitYok = "Kullanıcı kaydı bulunamadı."
    static let rolGecersiz = "Hesabınıza geçerli bir rol atanmamış. Lütfen yöneticinize başvurun."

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
            } else {
                // iOS anahtar zinciri uygulama silinse de kalır: yerel kaydı olmayan eski oturum kapatılır.
                arkaUc.cikisYap()
            }
        }
        arkaUc.oturumDususunuDinle { [weak self] in self?.oturumDustu() }
    }

    func girisYap(kullaniciAdi: String, sifre: String, isletmeKodu: String = "") async {
        guard !girisSuruyor else { return }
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
            case .gecerli(let p): ac(p)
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
        if case .gecerli(let yeni) = kayit { ac(yeni) } else { cikisYap() }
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
