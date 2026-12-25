import FirebaseFirestore
import Foundation

/// Sorgular `firestore.indexes.json`'daki mevcut indekslerle çalışır; yazmalar `firestore.rules`'un müdüre açtığı alanlarla sınırlıdır.
extension FirebaseArkaUc {
    func cagriGecmisi(subeId: String, bas: Date, son: Date?, devam: Any?) async throws -> GecmisSayfasi {
        var s = db.collection("calls")
            .whereField("branchId", isEqualTo: subeId)
            .whereField("durum", in: CagriDurumu.kapananlar)
            .whereField("createdAt", isGreaterThanOrEqualTo: Timestamp(date: bas))
        if let son { s = s.whereField("createdAt", isLessThan: Timestamp(date: son)) }
        s = s.order(by: "createdAt", descending: true).limit(to: GecmisSayfasi.boyut)
        if let belge = devam as? DocumentSnapshot { s = s.start(afterDocument: belge) }
        let sorgu = s
        return try await yaz {
            let b = try await sorgu.getDocuments(source: .server).documents
            return GecmisSayfasi(cagrilar: b.map { Cagri(id: $0.documentID, veri: Self.duzVeri($0)) },
                                 devam: b.count < GecmisSayfasi.boyut ? nil : b.last)
        }
    }

    // MARK: Ekip

    func ekibiDinle(subeId: String, _ degisti: @escaping @MainActor (Result<Anlik<[EkipUyesi]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let sorgu = db.collection("users").whereField("branchId", isEqualTo: subeId).whereField("rol", in: EkipUyesi.roller.map(\.rawValue))
        return dinle(sorgu, degisti) { a in
            Anlik(deger: a.documents.compactMap { EkipUyesi(id: $0.documentID, veri: Self.duzVeri($0)) }, onbellekten: a.metadata.isFromCache)
        }
    }

    func acikVardiyalariDinle(subeId: String, _ degisti: @escaping @MainActor (Result<Anlik<[Vardiya]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let sorgu = db.collection("shifts").whereField("branchId", isEqualTo: subeId).whereField("durum", isEqualTo: "acik")
        return dinle(sorgu, degisti) { a in
            Anlik(deger: a.documents.map { Vardiya(id: $0.documentID, veri: Self.duzVeri($0)) }, onbellekten: a.metadata.isFromCache)
        }
    }

    /// Yalnız eşitlik süzgeci: garsonUid + branchId + baslangic yeni bir bileşik indeks isterdi. Dönem süzgeci cihazda uygulanır.
    func kisininVardiyalari(uid: String, subeId: String) async throws -> [Vardiya] {
        let sorgu = db.collection("shifts").whereField("garsonUid", isEqualTo: uid).whereField("branchId", isEqualTo: subeId)
        return try await yaz { try await sorgu.getDocuments(source: .server).documents.map { Vardiya(id: $0.documentID, veri: Self.duzVeri($0)) } }
    }

    func molalariOku(_ vardiyaIdleri: [String]) async throws -> [String: [Mola]] {
        try await yaz {
            try await withThrowingTaskGroup(of: (String, [Mola]).self) { grup in
                for id in vardiyaIdleri { grup.addTask { (id, try await self.molalar(id)) } }
                return try await grup.reduce(into: [:]) { $0[$1.0] = $1.1 }
            }
        }
    }

    /// `molalar` boşsa eski veri `breaks` alt koleksiyonundadır.
    private func molalar(_ vardiyaId: String) async throws -> [Mola] {
        let v = db.collection("shifts").document(vardiyaId)
        for ad in ["molalar", "breaks"] {
            let b = try await v.collection(ad).getDocuments(source: .server).documents
            if !b.isEmpty {
                return b.map { Mola(id: $0.documentID, veri: Self.duzVeri($0)) }.sorted { ($0.baslangic ?? .distantPast) < ($1.baslangic ?? .distantPast) }
            }
        }
        return []
    }

    func vardiyayiKapat(_ v: Vardiya, bitis: Date?, uid: String, ad: String) async throws {
        let belge = db.collection("shifts").document(v.id)
        try await yaz {
            let molalar = try await belge.collection("molalar").getDocuments(source: .server).documents
            let toplu = self.db.batch()
            for b in molalar {
                let m = Mola(id: b.documentID, veri: Self.duzVeri(b))
                guard m.bitis == nil else { continue }
                // Vardiyanın bitişinden sonra başlamış mola kendi başlangıcında kapanır (kural: bitis >= baslangic).
                // Ham damga kullanılır: Date'e çevirip geri yazmak mikrosaniye kaybettirip kuralı düşürebilir.
                var son: Any = FieldValue.serverTimestamp()
                if let bitis {
                    let t = Timestamp(date: bitis)
                    let ham = b.get("baslangic") as? Timestamp
                    son = ham.map { $0.compare(t) == .orderedDescending ? $0 : t } ?? t
                }
                var alanlar: [String: Any] = ["bitis": son, "endAt": son]
                if let sure = m.baslangic.flatMap({ VardiyaZamani.ayrintiliSure(max(0, (bitis ?? Date()).timeIntervalSince($0))) }) {
                    alanlar["sure"] = sure
                    alanlar["süre"] = sure
                }
                toplu.updateData(alanlar, forDocument: b.reference)
            }
            let son: Any = bitis.map { Timestamp(date: $0) } ?? FieldValue.serverTimestamp()
            toplu.updateData([
                "bitis": son, "endAt": son, "durum": "kapali", "molada": false, "molaBaslangic": NSNull(),
                "kapatanUid": uid, "kapatanAd": ad, "duzeltildi": true,
            ], forDocument: belge)
            try await toplu.commit()
        }
    }

    func personeliSil(uid: String) async throws { try await yaz { try await self.db.collection("users").document(uid).delete() } }

    // MARK: Gün Sonu Raporu

    func gununCagrilari(subeId: String, bas: Date, son: Date) async throws -> [Cagri] {
        let sorgu = aralik("calls", "createdAt", subeId, bas, son).limit(to: GunRaporu.cagriSiniri)
        return try await yaz { try await sorgu.getDocuments(source: .server).documents.map { Cagri(id: $0.documentID, veri: Self.duzVeri($0)) } }
    }

    func vardiyalariOku(subeId: String, bas: Date, son: Date) async throws -> [Vardiya] {
        let sorgu = aralik("shifts", "baslangic", subeId, bas, son)
        return try await yaz { try await sorgu.getDocuments(source: .server).documents.map { Vardiya(id: $0.documentID, veri: Self.duzVeri($0)) } }
    }

    private func aralik(_ koleksiyon: String, _ alan: String, _ subeId: String, _ bas: Date, _ son: Date) -> Query {
        db.collection(koleksiyon).whereField("branchId", isEqualTo: subeId)
            .whereField(alan, isGreaterThanOrEqualTo: Timestamp(date: bas)).whereField(alan, isLessThan: Timestamp(date: son)).order(by: alan)
    }

    // MARK: Duyurular

    func gonderilenleriDinle(uid: String, _ degisti: @escaping @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        let sorgu = db.collection("announcements").whereField("senderUid", isEqualTo: uid).whereField("active", isEqualTo: true)
        return dinle(sorgu, degisti) { a in
            Anlik(deger: a.documents.map { Duyuru(id: $0.documentID, veri: Self.duzVeri($0)) }
                .sorted { ($0.olusturma ?? .distantPast) > ($1.olusturma ?? .distantPast) }, onbellekten: a.metadata.isFromCache)
        }
    }

    func duyuruGonder(_ d: YeniDuyuru) async throws {
        let toplu = db.batch()
        toplu.setData(d.alanlar.merging(["createdAt": FieldValue.serverTimestamp()]) { a, _ in a }, forDocument: db.collection("announcements").document())
        denetimYaz(toplu, d.gonderen, "Duyuru Gönderildi", d.denetimMetni)
        try await yaz { try await toplu.commit() }
    }

    func duyuruyuDuzenle(id: String, baslik: String, metin: String) async throws {
        try await yaz { try await self.db.collection("announcements").document(id).updateData(["title": baslik, "message": metin]) }
    }

    func duyuruyuPasiflestir(id: String) async throws {
        try await yaz { try await self.db.collection("announcements").document(id).updateData(["active": false]) }
    }

    /// İşlemle aynı toplu yazmada: kayıtsız değişiklik olmaz.
    private func denetimYaz(_ toplu: WriteBatch, _ p: Profil, _ islem: String, _ ayrinti: String) {
        toplu.setData([
            "branchId": p.subeId, "actorUid": p.uid, "actorName": p.ad.isEmpty ? (p.kullaniciAdi.isEmpty ? "Yönetici" : p.kullaniciAdi) : p.ad,
            "action": islem, "details": ayrinti, "createdAt": FieldValue.serverTimestamp(),
        ], forDocument: db.collection("audit_logs").document())
    }

    // MARK: Şube Konumu

    func subeKonumunuKaydet(_ k: Koordinat, yaricap: Int, adresiSil: Bool, kaydeden: Profil) async throws {
        var alanlar: [String: Any] = ["lat": k.enlem, "lng": k.boylam, "radius": Double(yaricap), "locationCheckEnabled": true]
        if adresiSil { alanlar["address"] = FieldValue.delete() }
        let toplu = db.batch()
        toplu.updateData(alanlar, forDocument: db.collection("branches").document(kaydeden.subeId))
        denetimYaz(toplu, kaydeden, "Şube Konumu Güncellendi", "Konum: \(k.enlem), \(k.boylam), Yarıçap: \(yaricap) m")
        try await yaz { try await toplu.commit() }
    }

    // MARK: Garson ekleme

    func oturumAnahtari() async -> String? { try? await auth.currentUser?.getIDToken() }

    func subeKaydi(subeId: String) async throws -> Sube {
        try await yaz {
            guard let veri = try await self.db.collection("branches").document(subeId).getDocument(source: .server).data() else { throw VeriHatasi.bulunamadi }
            return Sube(veri: veri)
        }
    }

    func yonetimSitesi() async -> String? {
        try? await db.collection("config").document("app").getDocument().get("adminSiteUrl") as? String
    }

    func wpGonder(_ adres: URL, _ govde: Data) async throws -> PersonelEkleme.Yanit {
        guard let g = wpGonderici else { throw PersonelEkleme.GonderimHatasi.baglanamadi }
        return try await g.gonder(adres, govde)
    }
}
