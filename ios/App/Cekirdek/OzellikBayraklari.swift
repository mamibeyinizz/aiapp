import Foundation

/// Android `FeatureFlags.kt` karşılığı. iOS'ta da hepsi KAPALI; Android tarafında açılmadan burada açılmaz
/// (BayrakEsitligiTests iki dosyayı karşılaştırır).
enum OzellikBayraklari {
    static let USE_CLOUD_USER_CREATE = false
    static let ORDERS_ENABLED = false
    static let SITE_PAIRING_ENABLED = false
    static let ISLETME_KODU_ENABLED = false
    static let ONBOARDING_WIZARD_ENABLED = false
    static let USER_ADMIN_V2_ENABLED = false
    static let BRANCH_DELETE_V2_ENABLED = false

    static let hepsi: [String: Bool] = [
        "USE_CLOUD_USER_CREATE": USE_CLOUD_USER_CREATE,
        "ORDERS_ENABLED": ORDERS_ENABLED,
        "SITE_PAIRING_ENABLED": SITE_PAIRING_ENABLED,
        "ISLETME_KODU_ENABLED": ISLETME_KODU_ENABLED,
        "ONBOARDING_WIZARD_ENABLED": ONBOARDING_WIZARD_ENABLED,
        "USER_ADMIN_V2_ENABLED": USER_ADMIN_V2_ENABLED,
        "BRANCH_DELETE_V2_ENABLED": BRANCH_DELETE_V2_ENABLED,
    ]
}
