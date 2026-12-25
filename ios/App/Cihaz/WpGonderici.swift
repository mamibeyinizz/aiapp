import Foundation

/// Yönetim sitesine JSON gönderir. Önbellek, çerez ve yönlendirme yok: şifre ve oturum anahtarı başka adrese taşınamaz.
final class WpGonderici: NSObject, URLSessionTaskDelegate {
    private let oturum: URLSession

    init(yapilandirma: URLSessionConfiguration = .ephemeral) {
        yapilandirma.timeoutIntervalForRequest = 15
        yapilandirma.urlCache = nil
        yapilandirma.httpShouldSetCookies = false
        oturum = URLSession(configuration: yapilandirma)
    }

    func gonder(_ adres: URL, _ govde: Data) async throws -> PersonelEkleme.Yanit {
        var r = URLRequest(url: adres)
        r.httpMethod = "POST"
        r.httpBody = govde
        r.setValue("application/json; charset=UTF-8", forHTTPHeaderField: "Content-Type")
        r.setValue("application/json", forHTTPHeaderField: "Accept")
        do {
            let (veri, yanit) = try await oturum.data(for: r, delegate: self)
            return .init(kod: (yanit as? HTTPURLResponse)?.statusCode ?? 0, govde: veri)
        } catch {
            switch (error as? URLError)?.code {
            case .notConnectedToInternet?, .dataNotAllowed?, .internationalRoamingOff?: throw PersonelEkleme.GonderimHatasi.internetYok
            case .cannotConnectToHost?, .cannotFindHost?, .dnsLookupFailed?: throw PersonelEkleme.GonderimHatasi.baglanamadi
            default: throw PersonelEkleme.GonderimHatasi.yanitsiz
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}
