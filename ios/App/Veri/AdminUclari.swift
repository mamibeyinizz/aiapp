import Foundation

/// Admin ekranlarının veri kaynağı. Bütün değişiklikler tek kapıdan (`yonetimYaz`), denetim kaydıyla geçer.
/// Duyuru gönderme ve şube konumu müdürle ortak uçlardır; onlar da kaydı aynı toplu yazmada tutar.
@MainActor
protocol AdminUclari: AnyObject {
    func subeleriDinle(_ degisti: @escaping @MainActor (Result<Anlik<[SubeKaydi]>, VeriHatasi>) -> Void) -> DinlemeyiBitir
    /// Bütün şubelerin bütün kullanıcıları, adminler dahil.
    func kullanicilariDinle(_ degisti: @escaping @MainActor (Result<Anlik<[Kullanici]>, VeriHatasi>) -> Void) -> DinlemeyiBitir
    /// Kimin gönderdiğine bakmadan etkin duyurular, en yeni üstte.
    func butunDuyurulariDinle(_ degisti: @escaping @MainActor (Result<Anlik<[Duyuru]>, VeriHatasi>) -> Void) -> DinlemeyiBitir
    /// Ad ve slug çakışması için sunucudan güncel liste.
    func subeleriOku() async throws -> [SubeKaydi]
    func yonetimYaz(_ y: YonetimYazimi) async throws
}
