import AudioToolbox
import AVFoundation

/// Uygulama açıkken çağrı sesi ve titreşim. Ses oturumu kendi kuyruğunda açılır: `setActive` ana iş parçacığını bekletebilir.
@MainActor
final class SesMotoru: SesCalar {
    private let calici = Calici()

    func cal(_ ses: Ses, duzey: Int, sessizdeCal: Bool, tur: SesTuru) {
        guard let ad = ses.dosya, let adres = Bundle.main.url(forResource: ad, withExtension: "wav") else { return }
        calici.cal(adres, siddet: Float(min(100, max(0, duzey))) / 100, sessizdeCal: sessizdeCal, tur: tur)
    }

    func dur(yalniz: SesTuru?) { calici.dur(yalniz: yalniz) }

    /// iPhone'un standart kısa titreşimi (~0,4 sn). iPad'de titreşim donanımı yoktur, etkisizdir.
    func titret() { AudioServicesPlaySystemSound(kSystemSoundID_Vibrate) }
}

/// Bütün durum `kuyruk` üzerinde okunur ve yazılır.
private final class Calici: @unchecked Sendable {
    private let kuyruk = DispatchQueue(label: "qrservis.ses")
    private var oynatici: AVAudioPlayer?
    private var tur: SesTuru?
    private var otomatikDur: DispatchWorkItem?

    func cal(_ adres: URL, siddet: Float, sessizdeCal: Bool, tur yeni: SesTuru) {
        kuyruk.async { [self] in
            durdur()
            // .playback sessiz anahtarını aşar, .ambient ona uyar. Garsonun müziği kesilmez; .playback'te kısa süre kısılır.
            let oturum = AVAudioSession.sharedInstance()
            do {
                if sessizdeCal { try oturum.setCategory(.playback, mode: .default, options: [.duckOthers]) } else { try oturum.setCategory(.ambient) }
                try oturum.setActive(true)
                let o = try AVAudioPlayer(contentsOf: adres)
                o.volume = siddet
                guard o.play() else { return }
                oynatici = o
                tur = yeni
            } catch { return }  // ses çalınamazsa çağrı yine ekranda ve titreşimle belli olur
            let is_ = DispatchWorkItem { [weak self] in self?.durdur() }
            otomatikDur = is_
            kuyruk.asyncAfter(deadline: .now() + CagriUyarisi.enUzunCalma, execute: is_)
        }
    }

    func dur(yalniz: SesTuru?) {
        kuyruk.async { [self] in
            if yalniz == nil || yalniz == tur { durdur() }
        }
    }

    private func durdur() {
        otomatikDur?.cancel()
        otomatikDur = nil
        guard let o = oynatici else { return }
        o.stop()
        oynatici = nil
        tur = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
