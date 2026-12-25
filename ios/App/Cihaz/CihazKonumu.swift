import CoreLocation

/// Tek seferlik konum. Vardiyada koordinat cihazdan çıkmaz; müdür yalnız Kaydet'e basarsa şubenin konumu olarak yazılır.
@MainActor
final class CihazKonumu: NSObject, KonumServisi, CLLocationManagerDelegate {
    private let yonetici = CLLocationManager()
    private var izinBekleyen: CheckedContinuation<Void, Never>?
    private var konumBekleyen: CheckedContinuation<Koordinat, Error>?

    override init() {
        super.init()
        yonetici.delegate = self
        yonetici.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
    }

    /// Konum Servisleri telefonun tamamında kapalıysa iOS bunu da "reddedildi" bildirir.
    var izin: KonumIzni {
        switch yonetici.authorizationStatus {
        case .notDetermined: return .sorulmadi
        case .authorizedWhenInUse, .authorizedAlways: return .verildi
        default: return .reddedildi
        }
    }

    func izinIste() async -> KonumIzni {
        guard izin == .sorulmadi, izinBekleyen == nil else { return izin }
        await withCheckedContinuation { (d: CheckedContinuation<Void, Never>) in
            izinBekleyen = d
            yonetici.requestWhenInUseAuthorization()
        }
        return izin
    }

    func konum(_ amac: KonumAmaci) async throws -> Koordinat {
        guard izin == .verildi else { throw KonumHatasi.izinYok }
        if yonetici.accuracyAuthorization == .reducedAccuracy {
            try? await yonetici.requestTemporaryFullAccuracyAuthorization(withPurposeKey: amac.rawValue)
            guard yonetici.accuracyAuthorization == .fullAccuracy else { throw KonumHatasi.yaklasik }
        }
        guard konumBekleyen == nil else { throw KonumHatasi.alinamadi }
        return try await withCheckedThrowingContinuation { (d: CheckedContinuation<Koordinat, Error>) in
            konumBekleyen = d
            yonetici.requestLocation()
        }
    }

    // Yönetici ana iş parçacığında kurulduğu için geri çağrılar da orada gelir.

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        MainActor.assumeIsolated {
            guard izin != .sorulmadi else { return }
            izinBekleyen?.resume()
            izinBekleyen = nil
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let k = locations.last?.coordinate else { return }
        let yer = Koordinat(enlem: k.latitude, boylam: k.longitude)
        MainActor.assumeIsolated {
            konumBekleyen?.resume(returning: yer)
            konumBekleyen = nil
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        let izinYok = (error as? CLError)?.code == .denied
        MainActor.assumeIsolated {
            konumBekleyen?.resume(throwing: izinYok ? KonumHatasi.izinYok : KonumHatasi.alinamadi)
            konumBekleyen = nil
        }
    }
}
