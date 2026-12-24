import Foundation

/// Bildirim sesleri: Android `SoundSettingsManager.SOUND_OPTIONS` ile aynı kimlik, ad ve sıra.
/// iOS sistem zil seslerini uygulamalara açmaz; `dosya` uygulamanın kendi ürettiği sestir (ios/ci/sesler.py).
enum Ses: String, CaseIterable, Identifiable {
    case zil = "sys_ringtone", can = "sys_can", ding = "sys_ding", klasik = "sys_klasik", alarm = "sys_alarm", sessiz = "silent"

    var id: String { rawValue }

    var ad: String {
        switch self {
        case .zil: return "Zil"
        case .can: return "Çan"
        case .ding: return "Ding"
        case .klasik: return "Klasik Bildirim"
        case .alarm: return "Alarm"
        case .sessiz: return "Sessiz"
        }
    }

    var dosya: String? {
        switch self {
        case .zil: return "ses_zil"
        case .can: return "ses_can"
        case .ding: return "ses_ding"
        case .klasik: return "ses_klasik"
        case .alarm: return "ses_alarm"
        case .sessiz: return nil
        }
    }
}

enum CagriTipi: String, CaseIterable {
    case garson, hesap, siparis

    /// Bilinmeyen tip garson sesini kullanır (Android ile aynı).
    init(tip: String) { self = CagriTipi(rawValue: tip) ?? .garson }

    var varsayilanSes: Ses {
        switch self {
        case .garson: return .zil
        case .hesap: return .can
        case .siparis: return .ding
        }
    }
}

/// Cihazda saklanan ses tercihleri; anahtarlar Android `qr_servis_settings` ile aynı. Çıkışta silinmez.
@MainActor
final class SesAyarlari: ObservableObject {
    static let varsayilanDuzey = 80

    @Published private(set) var sesler: [CagriTipi: Ses]
    /// 0–100.
    @Published var duzey: Int { didSet { depo.set(duzey, forKey: "volume") } }
    @Published var titresim: Bool { didSet { depo.set(titresim, forKey: "vibration") } }
    @Published var sessizdeCal: Bool { didSet { depo.set(sessizdeCal, forKey: "play_in_silent_mode") } }
    private let depo: UserDefaults

    init(depo: UserDefaults = .standard) {
        self.depo = depo
        sesler = Dictionary(uniqueKeysWithValues: CagriTipi.allCases.map { t in
            (t, depo.string(forKey: "sound_\(t.rawValue)").flatMap(Ses.init(rawValue:)) ?? t.varsayilanSes)
        })
        duzey = min(100, max(0, depo.object(forKey: "volume") as? Int ?? Self.varsayilanDuzey))
        titresim = depo.object(forKey: "vibration") as? Bool ?? true
        sessizdeCal = depo.object(forKey: "play_in_silent_mode") as? Bool ?? true
    }

    func ses(_ t: CagriTipi) -> Ses { sesler[t] ?? t.varsayilanSes }

    func sec(_ s: Ses, _ t: CagriTipi) {
        sesler[t] = s
        depo.set(s.rawValue, forKey: "sound_\(t.rawValue)")
    }
}

/// Çalan sesin sahibi: çağrı bitince yalnız çağrı sesi susar, ayarlardaki önizleme kesilmez.
enum SesTuru { case cagri, onizleme }

@MainActor
protocol SesCalar: AnyObject {
    /// Önceki sesi keser; en çok `CagriUyarisi.enUzunCalma` saniye çalar.
    func cal(_ ses: Ses, duzey: Int, sessizdeCal: Bool, tur: SesTuru)
    /// `yalniz` verilirse yalnız o türdeki ses durur.
    func dur(yalniz: SesTuru?)
    func titret()
}

/// Ayarlara göre ses + titreşim.
@MainActor
final class Uyarilar {
    let ayarlar: SesAyarlari
    private let calar: SesCalar

    init(calar: SesCalar, ayarlar: SesAyarlari) {
        self.calar = calar
        self.ayarlar = ayarlar
    }

    func uyar(tip: String, tur: SesTuru = .cagri) {
        dinlet(ayarlar.ses(CagriTipi(tip: tip)), tur: tur)
        if ayarlar.titresim { calar.titret() }
    }

    func dinlet(_ s: Ses, tur: SesTuru = .onizleme) {
        guard s != .sessiz, ayarlar.duzey > 0 else { return }
        calar.cal(s, duzey: ayarlar.duzey, sessizdeCal: ayarlar.sessizdeCal, tur: tur)
    }

    func titret() { calar.titret() }
    func cagriSesiniDurdur() { calar.dur(yalniz: .cagri) }
    func hepsiniDurdur() { calar.dur(yalniz: nil) }
}
