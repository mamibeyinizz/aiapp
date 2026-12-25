import Foundation

/// Bir ekranın dinleyici hataları ve çevrimdışı uyarısı; en önemlisi şeritte gösterilir.
/// Firestore çevrimdışıyken hata vermez, eski veriyi gösterir: sunucuyla eşitlenemeyen durum birkaç saniye sürerse "Bağlantı yok" çıkar.
@MainActor
final class SeritDurumu {
    var degisti: (VeriHatasi?) -> Void = { _ in }
    private let gecikme: UInt64
    private var hatalar: [String: VeriHatasi] = [:]
    private var onbellekte: Set<String> = []
    private var zamanlayici: Task<Void, Never>?
    private var son: VeriHatasi?
    private static let baglanti = "baglanti"

    init(gecikme: TimeInterval) { self.gecikme = UInt64(gecikme * 1_000_000_000) }

    func hata(_ kaynak: String, _ h: VeriHatasi?) {
        hatalar[kaynak] = h
        let yeni = VeriHatasi.enOnemli(hatalar.values)
        if yeni != son { son = yeni; degisti(yeni) }
    }

    /// Başarılı anlık görüntü: `onbellekten` ise sunucu henüz yanıtlamadı.
    func geldi(_ kaynak: String, onbellekten: Bool) {
        hata(kaynak, nil)
        if onbellekten { onbellekte.insert(kaynak) } else { onbellekte.remove(kaynak) }
        if onbellekte.isEmpty {
            zamanlayici?.cancel()
            zamanlayici = nil
            hata(Self.baglanti, nil)
        } else if zamanlayici == nil {
            zamanlayici = Task { [weak self, gecikme] in
                try? await Task.sleep(nanoseconds: gecikme)
                if !Task.isCancelled { self?.hata(Self.baglanti, .ag) }
            }
        }
    }

    func durdur() {
        zamanlayici?.cancel()
        zamanlayici = nil
        onbellekte = []
    }

    /// Hata veren dinleyicilerin adları; şerit temizlenir.
    func sifirla() -> [String] {
        let adlar = Array(hatalar.keys)
        durdur()
        hatalar = [:]
        if son != nil { son = nil; degisti(nil) }
        return adlar
    }
}
