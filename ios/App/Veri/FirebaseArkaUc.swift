import FirebaseAuth
import FirebaseCore
import FirebaseFirestore
import Foundation

@MainActor
final class FirebaseArkaUc: ArkaUc {
    let auth: Auth
    let db: Firestore
    private let sahteYapilandirma: Bool
    /// Emülatörde ve sahte yapılandırmada nil: gerçek siteye istek atılamaz.
    let wpGonderici: WpGonderici?
    private var authDinleyici: AuthStateDidChangeListenerHandle?

    /// `emulator`: yalnız testlerde; her zaman sahte yapılandırma kullanılır, canlı projeye bağlanamaz.
    init(emulator: Bool = false) {
        let (secenekler, sahte) = Self.yapilandirma(yalnizSahte: emulator)
        if FirebaseApp.app() == nil { FirebaseApp.configure(options: secenekler) }
        auth = Auth.auth()
        db = Firestore.firestore()
        sahteYapilandirma = sahte && !emulator
        wpGonderici = sahte || emulator ? nil : WpGonderici()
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
                .map { Cagri(id: $0.documentID, veri: Self.duzVeri($0)) }
                .sorted { ($0.olusturma ?? .distantFuture) > ($1.olusturma ?? .distantFuture) }
            return CagriAnlik(cagrilar: cagrilar, onbellekten: anlik.metadata.isFromCache)
        }
    }

    func acikVardiyayiDinle(uid: String, _ degisti: @escaping @MainActor (Result<Vardiya?, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let sorgu = db.collection("shifts").whereField("garsonUid", isEqualTo: uid).whereField("durum", isEqualTo: "acik")
        return dinle(sorgu, degisti) { anlik in
            if let b = anlik.documents.first {
                var v = Vardiya(id: b.documentID, veri: Self.duzVeri(b))
                v.yazildi = !b.metadata.hasPendingWrites
                return .some(v)
            }
            // Çevrimdışı boş önbellek "vardiya kapalı" demek değildir: sunucu yanıtı beklenir.
            return anlik.metadata.isFromCache ? nil : .some(nil)
        }
    }

    func molalariDinle(vardiyaId: String, _ degisti: @escaping @MainActor (Result<[Mola], VeriHatasi>) -> Void) -> DinlemeyiBitir {
        dinle(vardiya(vardiyaId).collection("molalar"), degisti) { anlik in
            anlik.documents.map { Mola(id: $0.documentID, veri: Self.duzVeri($0)) }
                .sorted { ($0.baslangic ?? .distantPast) > ($1.baslangic ?? .distantPast) }
        }
    }

    func subeyiDinle(subeId: String, _ degisti: @escaping @MainActor (Sube) -> Void) -> DinlemeyiBitir {
        let kayit = db.collection("branches").document(subeId).addSnapshotListener { belge, _ in
            guard let veri = belge?.data() else { return }
            let sube = Sube(veri: veri)
            MainActor.assumeIsolated { degisti(sube) }
        }
        return { kayit.remove() }
    }

    /// Kuralların kabul ettiği sorgular (Android ile aynı): şube + "all", bana gönderilen, eski alanla bana gönderilen.
    func duyurulariDinle(uid: String, subeId: String, _ degisti: @escaping @MainActor (Result<[Duyuru], VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let etkin = db.collection("announcements").whereField("active", isEqualTo: true)
        let subeler = subeId.isEmpty || subeId == "all" ? ["all"] : [subeId, "all"]
        let sorgular = [
            etkin.whereField("branchId", in: subeler),
            etkin.whereField("targetUserUid", isEqualTo: uid),
            etkin.whereField("targetUserId", isEqualTo: uid),
        ]
        var parcalar = [[Duyuru]](repeating: [], count: sorgular.count)
        let bitirenler: [DinlemeyiBitir] = sorgular.enumerated().map { i, sorgu in
            let isle: @MainActor (Result<[Duyuru], VeriHatasi>) -> Void = { sonuc in
                switch sonuc {
                case .success(let d):
                    parcalar[i] = d
                    degisti(.success(Duyuru.birlestir(parcalar, uid: uid, subeId: subeId)))
                case .failure(let h): degisti(.failure(h))
                }
            }
            return dinle(sorgu, isle) { anlik in anlik.documents.map { Duyuru(id: $0.documentID, veri: Self.duzVeri($0)) } }
        }
        return { bitirenler.forEach { $0() } }
    }

    /// `cevir` nil dönerse o anlık görüntü atlanır. Firestore geri çağrıları ana kuyrukta gelir.
    func dinle<T>(_ sorgu: Query, _ degisti: @escaping @MainActor (Result<T, VeriHatasi>) -> Void,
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

    // MARK: Yazma (firestore.rules: çağrı yalnız 'bekliyor' durumundan, yalnız bu alanlar, sunucu saati)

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
        try await yaz { try await self.db.collection("calls").document(id).updateData(alanlar) }
    }

    // MARK: Vardiya ve mola (kurallar: yalnız kendi AÇIK vardiyası, yalnız sunucu saati)

    private func vardiya(_ id: String) -> DocumentReference { db.collection("shifts").document(id) }

    func subeyiOku(subeId: String) async throws -> Sube? {
        try await yaz { try await self.db.collection("branches").document(subeId).getDocument().data().map(Sube.init(veri:)) }
    }

    func vardiyaBaslat(uid: String, ad: String, subeId: String, konumDogrulandi: Bool?) async throws {
        var alanlar: [String: Any] = [
            "branchId": subeId,
            "garsonUid": uid,
            "garsonAd": ad,
            "startAt": FieldValue.serverTimestamp(),
            "baslangic": FieldValue.serverTimestamp(),
            "endAt": NSNull(),
            "bitis": NSNull(),
            "durum": "acik",
            "molada": false,
            "molaBaslangic": NSNull(),
        ]
        if let konumDogrulandi { alanlar["konumDogrulandi"] = konumDogrulandi }
        try await yaz { try await self.db.collection("shifts").document().setData(alanlar) }
    }

    /// Vardiya durumu ve mola kaydı tek toplu yazmada: biri yazılıp diğeri kaybolamaz.
    func molayaCik(vardiyaId: String) async throws {
        let v = vardiya(vardiyaId)
        let toplu = db.batch()
        toplu.updateData(["molada": true, "molaBaslangic": FieldValue.serverTimestamp()], forDocument: v)
        toplu.setData([
            "startAt": FieldValue.serverTimestamp(),
            "baslangic": FieldValue.serverTimestamp(),
            "endAt": NSNull(),
            "bitis": NSNull(),
            "sure": NSNull(),
            "süre": NSNull(),
        ], forDocument: v.collection("molalar").document())
        try await yaz { try await toplu.commit() }
    }

    func moladanDon(vardiyaId: String) async throws {
        let v = vardiya(vardiyaId)
        let toplu = db.batch()
        toplu.updateData(["molada": false, "molaBaslangic": NSNull()], forDocument: v)
        await suranMolalariKapat(v, toplu)
        try await yaz { try await toplu.commit() }
    }

    func vardiyayiBitir(uid: String) async throws {
        try await yaz {
            let acik = try await self.db.collection("shifts")
                .whereField("garsonUid", isEqualTo: uid).whereField("durum", isEqualTo: "acik").getDocuments()
            guard !acik.isEmpty else { return }
            let toplu = self.db.batch()
            for b in acik.documents {
                if BelgeOku.mantiksal(b.get("molada")) == true { await self.suranMolalariKapat(b.reference, toplu) }
                toplu.updateData([
                    "bitis": FieldValue.serverTimestamp(),
                    "endAt": FieldValue.serverTimestamp(),
                    "durum": "kapali",
                    "molada": false,
                    "molaBaslangic": NSNull(),
                ], forDocument: b.reference)
            }
            try await toplu.commit()
        }
    }

    /// Bitişi olmayan molalara bitiş ve süre yazar. Molalar okunamazsa vardiya işlemi yine sürer (Android ile aynı).
    private func suranMolalariKapat(_ v: DocumentReference, _ toplu: WriteBatch) async {
        guard let molalar = try? await v.collection("molalar").getDocuments() else { return }
        for b in molalar.documents {
            let m = Mola(id: b.documentID, veri: Self.duzVeri(b))
            guard m.bitis == nil else { continue }
            var alanlar: [String: Any] = ["bitis": FieldValue.serverTimestamp(), "endAt": FieldValue.serverTimestamp()]
            if let sure = m.baslangic.flatMap({ VardiyaZamani.ayrintiliSure(max(0, Date().timeIntervalSince($0))) }) {
                alanlar["sure"] = sure
                alanlar["süre"] = sure
            }
            toplu.updateData(alanlar, forDocument: b.reference)
        }
    }

    // MARK: Duyuru

    func duyuruyuOkunduYap(id: String, uid: String) async throws {
        let d = db.collection("announcements").document(id)
        let toplu = db.batch()
        toplu.setData(["uid": uid, "readAt": FieldValue.serverTimestamp()], forDocument: d.collection("reads").document(uid))
        toplu.updateData(["readUids": FieldValue.arrayUnion([uid])], forDocument: d)
        try await yaz { try await toplu.commit() }
    }

    func yaz<T>(_ islem: () async throws -> T) async throws -> T {
        do { return try await islem() } catch { throw Self.hata(error) }
    }

    // MARK: Dönüşüm

    nonisolated static func hata(_ e: Error) -> VeriHatasi {
        if let h = e as? VeriHatasi { return h }
        let ns = e as NSError
        return ns.domain == FirestoreErrorDomain ? VeriHatasi(firestoreKodu: ns.code) : .diger
    }

    /// Timestamp → Date; model katmanı Firebase türü görmez. Sunucu saati henüz gelmemiş kendi yazmamız tahmini saatle okunur
    /// (yoksa yeni açılan vardiya bir an "başlangıç okunamadı" görünür).
    nonisolated static func duzVeri(_ b: QueryDocumentSnapshot) -> [String: Any] {
        b.data(with: .estimate).mapValues { ($0 as? Timestamp)?.dateValue() ?? $0 }
    }
}
