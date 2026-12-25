import FirebaseFirestore
import Foundation

/// Sorgular tek alanlıdır (yeni indeks istemez) ve `firestore.rules`'un admin'e açtığı okumalardır.
extension FirebaseArkaUc {
    /// Sıralama cihazda: `order(by: "createdAt")` tarihi olmayan şubeyi listeden düşürürdü.
    func subeleriDinle(_ degisti: @escaping @MainActor (Result<Anlik<[SubeKaydi]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        dinle(db.collection("branches"), degisti) { Self.anlik($0) { SubeKaydi.sirala($0.map { SubeKaydi(id: $0.documentID, veri: Self.duzVeri($0)) }) } }
    }

    func kullanicilariDinle(_ degisti: @escaping @MainActor (Result<Anlik<[Kullanici]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        dinle(db.collection("users"), degisti) { Self.anlik($0) { Kullanici.sirala($0.map { Kullanici(id: $0.documentID, veri: Self.duzVeri($0)) }) } }
    }

    func butunDuyurulariDinle(_ degisti: @escaping @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void) -> DinlemeyiBitir {
        dinle(db.collection("announcements").whereField("active", isEqualTo: true), degisti) {
            Self.anlik($0) { $0.map { Duyuru(id: $0.documentID, veri: Self.duzVeri($0)) }.sorted { ($0.olusturma ?? .distantPast) > ($1.olusturma ?? .distantPast) } }
        }
    }

    nonisolated private static func anlik<T>(_ a: QuerySnapshot, _ cevir: ([QueryDocumentSnapshot]) -> [T]) -> Anlik<[T]> {
        Anlik(deger: cevir(a.documents), onbellekten: a.metadata.isFromCache, yazmaBekliyor: a.metadata.hasPendingWrites)
    }

    func subeleriOku() async throws -> [SubeKaydi] {
        try await yaz { try await self.db.collection("branches").getDocuments(source: .server).documents.map { SubeKaydi(id: $0.documentID, veri: Self.duzVeri($0)) } }
    }

    func yonetimYaz(_ y: YonetimYazimi) async throws {
        let toplu = db.batch()
        for i in y.islemler {
            switch i {
            case .ekle(let yol, let a): toplu.setData(Self.sunucuDegerleri(a), forDocument: db.document(yol))
            case .guncelle(let yol, let a): toplu.updateData(Self.sunucuDegerleri(a), forDocument: db.document(yol))
            case .sil(let yol): toplu.deleteDocument(db.document(yol))
            }
        }
        denetimYaz(toplu, y.yapan.subesinde(y.subeId), y.baslik, y.ayrinti)
        try await yaz { try await toplu.commit() }
    }

    nonisolated private static func sunucuDegerleri(_ a: [String: Any]) -> [String: Any] {
        a.mapValues { ($0 as? GizliAnahtar)?.deger ?? ($0 is YonetimYazimi.Damga ? FieldValue.serverTimestamp() : $0) }
    }
}
