import XCTest
@testable import QRServis

/// Gerçek URLSession, sahte sunucu (`URLProtocol`): istek ağa çıkmaz.
final class WpGondericiTests: XCTestCase {
    private final class SahteSunucu: URLProtocol {
        static var yanit: (kod: Int, govde: String) = (200, "")
        static var hata: URLError.Code?
        static var istekler: [URLRequest] = []

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
        override func stopLoading() {}
        override func startLoading() {
            Self.istekler.append(request)
            if let h = Self.hata { client?.urlProtocol(self, didFailWithError: URLError(h)); return }
            let y = HTTPURLResponse(url: request.url!, statusCode: Self.yanit.kod, httpVersion: "HTTP/1.1", headerFields: nil)!
            client?.urlProtocol(self, didReceive: y, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: Data(Self.yanit.govde.utf8))
            client?.urlProtocolDidFinishLoading(self)
        }
    }

    private let adres = YonetimSitesi.uc(nil, "create-user")
    private func gonderici() -> WpGonderici {
        SahteSunucu.istekler = []
        SahteSunucu.hata = nil
        let y = URLSessionConfiguration.ephemeral
        y.protocolClasses = [SahteSunucu.self]
        return WpGonderici(yapilandirma: y)
    }

    func testJsonGonderirVeYanitiDoner() async throws {
        let g = gonderici()
        SahteSunucu.yanit = (201, #"{"success":true}"#)
        let y = try await g.gonder(adres, Data("{}".utf8))
        XCTAssertEqual(y.kod, 201)
        XCTAssertEqual(String(decoding: y.govde, as: UTF8.self), #"{"success":true}"#)
        XCTAssertEqual(SahteSunucu.istekler.count, 1)
        XCTAssertEqual(SahteSunucu.istekler.first?.httpMethod, "POST")
        XCTAssertEqual(SahteSunucu.istekler.first?.url, adres)
        XCTAssertEqual(SahteSunucu.istekler.first?.value(forHTTPHeaderField: "Content-Type"), "application/json; charset=UTF-8")
    }

    func testYonlendirmeIzlenmez() {
        let oturum = URLSession(configuration: .ephemeral)
        let y = HTTPURLResponse(url: adres, statusCode: 307, httpVersion: "HTTP/1.1", headerFields: nil)!
        var izin: URLRequest?? = .none
        gonderici().urlSession(oturum, task: oturum.dataTask(with: adres), willPerformHTTPRedirection: y,
                               newRequest: URLRequest(url: URL(string: "https://baska.example/")!)) { izin = .some($0) }
        XCTAssertEqual(izin, .some(nil), "şifre başka adrese taşınmaz")
        oturum.invalidateAndCancel()
    }

    func testHatalarAyrilir() async {
        for (kod, beklenen) in [(URLError.Code.notConnectedToInternet, PersonelEkleme.GonderimHatasi.internetYok), (.cannotConnectToHost, .baglanamadi),
                                (.timedOut, .yanitsiz), (.networkConnectionLost, .yanitsiz)] {
            let g = gonderici()
            SahteSunucu.hata = kod
            do { _ = try await g.gonder(adres, Data()); XCTFail("hata bekleniyordu") } catch { XCTAssertEqual(error as? PersonelEkleme.GonderimHatasi, beklenen) }
        }
    }
}
