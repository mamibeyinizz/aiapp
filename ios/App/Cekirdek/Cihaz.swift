import Foundation

/// Ekranların cihazdan kullandığı hizmetler; testte sahteleriyle değişir.
@MainActor
final class Cihaz {
    let konum: KonumServisi
    let uyarilar: Uyarilar

    init(konum: KonumServisi, ses: SesCalar, ayarlar: SesAyarlari) {
        self.konum = konum
        uyarilar = Uyarilar(calar: ses, ayarlar: ayarlar)
    }

    func cagriUyaricisi() -> CagriUyarici {
        CagriUyarici(cal: { [uyarilar] in uyarilar.uyar(tip: $0) }, bekleyenKalmadi: { [uyarilar] in uyarilar.cagriSesiniDurdur() })
    }
}
