import FirebaseAuth
import FirebaseCore
import FirebaseFirestore
import Foundation

@MainActor
final class FirebaseArkaUc: ArkaUc {
    private let auth: Auth
    private let db: Firestore
    private let sahteYapilandirma: Bool
    private var authDinleyici: AuthStateDidChangeListenerHandle?

    /// `emulator`: yalnız testlerde; her zaman sahte yapılandırma kullanılır, canlı projeye bağlanamaz.
    init(emulator: Bool = false) {
        let (secenekler, sahte) = Self.yapilandirma(yalnizSahte: emulator)
        if FirebaseApp.app() == nil { FirebaseApp.configure(options: secenekler) }
        auth = Auth.auth()
        db = Firestore.firestore()
        sahteYapilandirma = sahte && !emulator
        if emulator {
            auth.useEmulator(withHost: "localhost", port: 9099)
            let ayar = db.settings
            ayar.host = "localhost:8088"
            ayar.isSSLEnabled = false
            ayar.cacheSettings = MemoryCacheSettings()
            db.settings = ayar
        }
    }

    /// Gerçek `GoogleService-Info.plist` eklenmişse o, yoksa depodaki sahte dosya.
    private static func yapilandirma(yalnizSahte: Bool) -> (FirebaseOptions, sahte: Bool) {
        if !yalnizSahte, let yol = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist"),
           let s = FirebaseOptions(contentsOfFile: yol) { return (s, false) }
        guard let yol = Bundle.main.path(forResource: "GoogleService-Info-Sahte", ofType: "plist"),
              let s = FirebaseOptions(contentsOfFile: yol) else { fatalError("Firebase yapılandırma dosyası pakette yok") }
        return (s, true)
    }

    // MARK: Oturum

    var oturumUid: String? { auth.currentUser?.uid }

    func girisYap(eposta: String, sifre: String) async throws -> String {
        if sahteYapilandirma { throw GirisHatasi.yapilandirmaYok }
        do {
            return try await auth.signIn(withEmail: eposta, password: sifre).user.uid
        } catch {
            throw GirisHatasi(authKodu: (error as NSError).code)
        }
    }

    func cikisYap() { try? auth.signOut() }

    func oturumDususunuDinle(_ dustu: @escaping @MainActor () -> Void) {
        if let eski = authDinleyici { auth.removeStateDidChangeListener(eski) }
        authDinleyici = auth.addStateDidChangeListener { _, kullanici in
            guard kullanici == nil else { return }
            Task { @MainActor in dustu() }
        }
    }

    func kullaniciKaydi(uid: String) async throws -> KullaniciKaydi {
        do {
            let belge = try await db.collection("users").document(uid).getDocument()
            return KullaniciKaydi(uid: uid, veri: belge.data())
        } catch { throw Self.hata(error) }
    }

    // MARK: Dinleyiciler

    func cagrilariDinle(subeId: String, baslangic: Date, _ degisti: @escaping @MainActor (Result<CagriAnlik, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let sorgu = db.collection("calls")
            .whereField("branchId", isEqualTo: subeId)
            .whereField("createdAt", isGreaterThanOrEqualTo: Timestamp(date: baslangic))
        return dinle(sorgu, degisti) { anlik in
            let cagrilar = anlik.documents
                .map { Cagri(id: $0.documentID, veri: Self.duzVeri($0.data())) }
                .sorted { ($0.olusturma ?? .distantFuture) > ($1.olusturma ?? .distantFuture) }
            return CagriAnlik(cagrilar: cagrilar, onbellekten: anlik.metadata.isFromCache)
        }
    }

    func acikVardiyayiDinle(uid: String, _ degisti: @escaping @MainActor (Result<Vardiya?, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let sorgu = db.collection("shifts").whereField("garsonUid", isEqualTo: uid).whereField("durum", isEqualTo: "acik")
        return dinle(sorgu, degisti) { anlik in
            if let b = anlik.documents.first { return .some(Vardiya(id: b.documentID, veri: Self.duzVeri(b.data()))) }
            // Çevrimdışı boş önbellek "vardiya kapalı" demek değildir: sunucu yanıtı beklenir.
            return anlik.metadata.isFromCache ? nil : .some(nil)
        }
    }

    func konumKontrolunuDinle(subeId: String, _ degisti: @escaping @MainActor (Bool) -> Void) -> DinlemeyiBitir {
        let kayit = db.collection("branches").document(subeId).addSnapshotListener { belge, _ in
            guard let belge, belge.exists else { return }
            let acik = BelgeOku.mantiksal(belge.get("locationCheckEnabled")) ?? true
            MainActor.assumeIsolated { degisti(acik) }
        }
        return { kayit.remove() }
    }

    /// `cevir` nil dönerse o anlık görüntü atlanır. Firestore geri çağrıları ana kuyrukta gelir.
    private func dinle<T>(_ sorgu: Query, _ degisti: @escaping @MainActor (Result<T, VeriHatasi>) -> Void,
                          cevir: @escaping (QuerySnapshot) -> T?) -> DinlemeyiBitir {
        let kayit = sorgu.addSnapshotListener(includeMetadataChanges: true) { anlik, hata in
            let sonuc: Result<T, VeriHatasi>
            if let hata { sonuc = .failure(Self.hata(hata)) }
            else if let anlik, let deger = cevir(anlik) { sonuc = .success(deger) }
            else { return }
            MainActor.assumeIsolated { degisti(sonuc) }
        }
        return { kayit.remove() }
    }

    // MARK: Yazma (firestore.rules: yalnız 'bekliyor' durumundan, yalnız bu alanlar, sunucu saati)

    func cagriyiOnayla(id: String, uid: String, ad: String) async throws {
        try await guncelle(id, [
            "durum": CagriDurumu.onaylandi,
            "onaylayanUid": uid,
            "onaylayanAd": ad,
            "onaylandiAt": FieldValue.serverTimestamp(),
        ])
    }

    func siparisiIptalEt(id: String, neden: String, uid: String, ad: String) async throws {
        try await guncelle(id, [
            "durum": CagriDurumu.iptal,
            "iptalNedeni": neden,
            "iptalEdenUid": uid,
            "iptalEdenAd": ad.isEmpty ? "Personel" : ad,
            "iptalAt": FieldValue.serverTimestamp(),
        ])
    }

    private func guncelle(_ id: String, _ alanlar: [String: Any]) async throws {
        do { try await db.collection("calls").document(id).updateData(alanlar) } catch { throw Self.hata(error) }
    }

    // MARK: Dönüşüm

    nonisolated private static func hata(_ e: Error) -> VeriHatasi {
        let ns = e as NSError
        return ns.domain == FirestoreErrorDomain ? VeriHatasi(firestoreKodu: ns.code) : .diger
    }

    /// Timestamp → Date; model katmanı Firebase türü görmez.
    nonisolated private static func duzVeri(_ veri: [String: Any]) -> [String: Any] {
        veri.mapValues { ($0 as? Timestamp)?.dateValue() ?? $0 }
    }
}
