import Foundation

/// Android `CallAlertPolicy`: çağrı sesi + titreşim kararı (saf).
/// - Her ses en çok 3 sn. Çağrı 30 sn sonra hâlâ bekliyorsa BİR hatırlatma.
/// - İki ses arası en az 5 sn: o pencerede gelen yeni çağrı ayrı ses çalmaz, vadesi gelen hatırlatma pencere sonuna ertelenir.
enum CagriUyarisi {
    static let enUzunCalma: TimeInterval = 3
    static let enAzAra: TimeInterval = 5
    static let hatirlatma: TimeInterval = 30

    struct Bekleyen: Equatable {
        var id: String
        var tip: String
        var ilkGorulme: Date
        /// false: dinleme başlamadan önce oluşmuş çağrı; yalnız ekranda görünür, ses çıkarmaz.
        var uyarilabilir = true
    }

    struct Durum: Equatable {
        var sonSes: Date?
        /// Açılış sesi çalındı ya da başka bir sesin penceresine sayıldı.
        var acilis: Set<String> = []
        var hatirlatilan: Set<String> = []
    }

    struct Karar: Equatable {
        /// Bu sesi tetikleyen çağrılar (açılış, sonra hatırlatma). Boşsa ses yok.
        var calan: [String]
        var durum: Durum
        /// Bir sonraki değerlendirme; yoksa nil.
        var sonraki: Date?
    }

    static func karar(simdi: Date, bekleyen: [Bekleyen], durum eski: Durum) -> Karar {
        let kimlikler = Set(bekleyen.map(\.id))
        var d = Durum(sonSes: eski.sonSes, acilis: eski.acilis.intersection(kimlikler), hatirlatilan: eski.hatirlatilan.intersection(kimlikler))
        let uyarilabilir = bekleyen.filter(\.uyarilabilir)
        let yeni = uyarilabilir.filter { !d.acilis.contains($0.id) }.map(\.id)
        let vadeli = uyarilabilir.filter {
            d.acilis.contains($0.id) && !d.hatirlatilan.contains($0.id) && simdi.timeIntervalSince($0.ilkGorulme) >= hatirlatma
        }.map(\.id)

        var calan: [String] = []
        if !(yeni.isEmpty && vadeli.isEmpty) {
            if d.sonSes.map({ simdi.timeIntervalSince($0) >= enAzAra }) ?? true {
                calan = yeni + vadeli
                d.hatirlatilan.formUnion(vadeli)
                d.sonSes = simdi
            }
            d.acilis.formUnion(yeni)
        }

        let sonraki = uyarilabilir.filter { d.acilis.contains($0.id) && !d.hatirlatilan.contains($0.id) }.map { c -> Date in
            let vade = c.ilkGorulme.addingTimeInterval(hatirlatma)
            return vade > simdi ? vade : (d.sonSes ?? simdi).addingTimeInterval(enAzAra)
        }.min()
        return Karar(calan: calan, durum: d, sonraki: sonraki)
    }
}

/// Android `CallAlertCoordinator`: kararı saat ve zamanlayıcıyla yürütür.
@MainActor
final class CagriUyarici {
    struct Girdi: Equatable {
        var id: String
        var tip: String
        var uyarilabilir: Bool
    }

    /// Verilen saniye sonra işi çalıştırır; dönen kapanış iptal eder.
    typealias Zamanlayici = @MainActor (TimeInterval, @escaping @MainActor () -> Void) -> @MainActor () -> Void

    private let saat: () -> Date
    private let zamanla: Zamanlayici
    private let cal: @MainActor (_ tip: String) -> Void
    private let bekleyenKalmadi: @MainActor () -> Void
    private var girdiler: [Girdi] = []
    private var ilkGorulme: [String: Date] = [:]
    private var durum = CagriUyarisi.Durum()
    private var iptal: (@MainActor () -> Void)?
    /// Uygulama arka planda: ses çıkmaz, durum korunur. Dönüşte hâlâ bekleyen ve duyurulmamış çağrı bir kez çalar.
    var duraklat = false { didSet { if duraklat != oldValue { degerlendir() } } }

    init(saat: @escaping () -> Date = Date.init, zamanla: @escaping Zamanlayici = CagriUyarici.gorevle,
         cal: @escaping @MainActor (String) -> Void, bekleyenKalmadi: @escaping @MainActor () -> Void) {
        self.saat = saat
        self.zamanla = zamanla
        self.cal = cal
        self.bekleyenKalmadi = bekleyenKalmadi
    }

    static func gorevle(_ sure: TimeInterval, _ is_: @escaping @MainActor () -> Void) -> @MainActor () -> Void {
        let g = Task { @MainActor in
            try? await Task.sleep(nanoseconds: UInt64(max(0, sure) * 1_000_000_000))
            if !Task.isCancelled { is_() }
        }
        return { g.cancel() }
    }

    /// Bekleyen çağrıların güncel listesi (boş: hiç bekleyen yok, çalan ses susar).
    func guncelle(_ yeni: [Girdi]) {
        girdiler = yeni
        degerlendir()
    }

    private func degerlendir() {
        iptal?()
        iptal = nil
        let simdi = saat()
        guard !girdiler.isEmpty else {
            ilkGorulme = [:]
            durum = CagriUyarisi.Durum(sonSes: durum.sonSes)
            bekleyenKalmadi()
            return
        }
        if duraklat { bekleyenKalmadi(); return }
        let kimlikler = Set(girdiler.map(\.id))
        ilkGorulme = ilkGorulme.filter { kimlikler.contains($0.key) }
        for g in girdiler where g.uyarilabilir && ilkGorulme[g.id] == nil { ilkGorulme[g.id] = simdi }
        let k = CagriUyarisi.karar(simdi: simdi, bekleyen: girdiler.map {
            .init(id: $0.id, tip: $0.tip, ilkGorulme: ilkGorulme[$0.id] ?? simdi, uyarilabilir: $0.uyarilabilir)
        }, durum: durum)
        durum = k.durum
        if let ilk = k.calan.first { cal(girdiler.first { $0.id == ilk }?.tip ?? "garson") }
        if let s = k.sonraki {
            iptal = zamanla(s.timeIntervalSince(simdi)) { [weak self] in
                self?.iptal = nil
                self?.degerlendir()
            }
        }
    }
}
