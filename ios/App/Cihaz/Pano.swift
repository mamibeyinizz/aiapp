import UIKit
import UniformTypeIdentifiers

enum Pano {
    static let gizliSuresi: TimeInterval = 60

    /// Yalnız bu cihazda kalır (Evrensel Pano'ya çıkmaz) ve süresi dolunca sistem siler.
    @MainActor static func gizliKopyala(_ metin: String) {
        UIPasteboard.general.setItems([[UTType.plainText.identifier: metin]],
                                      options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(gizliSuresi)])
    }
}
