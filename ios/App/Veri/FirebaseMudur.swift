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
}
