import SwiftUI

/// Android `Color.kt` ile aynı değerler ve adlar (TemaEsitligiTests iki dosyayı karşılaştırır). Uygulama her zaman koyu temadadır.
enum Renk {
    static let hex: [String: UInt32] = [
        "BrandDeepForest": 0x0D2B22, "BrandSecondaryForest": 0x173226, "BrandGreenHover": 0x1E3D2F,
        "BrandGold": 0xC9A84C, "BrandGoldLight": 0xE8C766, "BrandOffWhite": 0xF4F1E8, "BrandDarkBg": 0x080908,
        "BrandTextMuted": 0xA8BCA1, "BrandInputBorderUnfocused": 0x2A4237, "BrandBorderSubtle": 0x243D32,
        "StatusGreen": 0x349B64, "StatusRed": 0xB84A4A, "StatusAmber": 0xC8923C,
        "StatusGreenText": 0x4FBF80, "StatusRedText": 0xE57F7F,
    ]

    static let zemin = renk("BrandDeepForest")
    static let yuzey = renk("BrandSecondaryForest")
    static let yuzeyIkincil = renk("BrandGreenHover")
    static let altin = renk("BrandGold")
    static let altinAcik = renk("BrandGoldLight")
    static let metin = renk("BrandOffWhite")
    static let metinIkincil = renk("BrandTextMuted")
    static let koyuZemin = renk("BrandDarkBg")
    static let girdiKenari = renk("BrandInputBorderUnfocused")
    static let kenar = renk("BrandBorderSubtle")
    static let yesil = renk("StatusGreen")
    static let kirmizi = renk("StatusRed")
    static let kehribar = renk("StatusAmber")
    static let yesilMetin = renk("StatusGreenText")
    static let kirmiziMetin = renk("StatusRedText")

    static func uiRenk(_ ad: String) -> UIColor {
        let h = hex[ad]!
        return UIColor(red: CGFloat(h >> 16 & 0xFF) / 255, green: CGFloat(h >> 8 & 0xFF) / 255, blue: CGFloat(h & 0xFF) / 255, alpha: 1)
    }

    private static func renk(_ ad: String) -> Color { Color(uiColor: uiRenk(ad)) }
}

/// Android `Type.kt` rolleri (Inter 400/600/700). Boyutlar Dynamic Type ile ölçeklenir.
enum Yazi: String, CaseIterable {
    case headlineMedium, headlineSmall, titleLarge, titleMedium, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall

    struct Olcu: Equatable {
        var boyut: CGFloat
        var satir: CGFloat
        var agirlik: String
        var aralik: CGFloat = 0
        var esRakam = false
    }

    var olcu: Olcu {
        switch self {
        case .headlineMedium: return Olcu(boyut: 28, satir: 35, agirlik: "Bold")
        case .headlineSmall: return Olcu(boyut: 24, satir: 30, agirlik: "Bold")
        case .titleLarge: return Olcu(boyut: 20, satir: 28, agirlik: "SemiBold", esRakam: true)
        case .titleMedium: return Olcu(boyut: 17, satir: 24, agirlik: "SemiBold")
        case .bodyLarge: return Olcu(boyut: 16, satir: 24, agirlik: "Regular")
        case .bodyMedium: return Olcu(boyut: 14, satir: 20, agirlik: "Regular")
        case .bodySmall: return Olcu(boyut: 12, satir: 16, agirlik: "Regular")
        case .labelLarge: return Olcu(boyut: 15, satir: 20, agirlik: "SemiBold")
        case .labelMedium: return Olcu(boyut: 13, satir: 17, agirlik: "SemiBold", esRakam: true)
        case .labelSmall: return Olcu(boyut: 11, satir: 16, agirlik: "Regular", aralik: 1.5)
        }
    }

    private var olcekStili: (Font.TextStyle, UIFont.TextStyle) {
        switch self {
        case .headlineMedium: return (.title, .title1)
        case .headlineSmall: return (.title2, .title2)
        case .titleLarge: return (.title3, .title3)
        case .titleMedium: return (.headline, .headline)
        case .bodyLarge: return (.body, .body)
        case .bodyMedium, .labelLarge: return (.subheadline, .subheadline)
        case .bodySmall, .labelMedium: return (.footnote, .footnote)
        case .labelSmall: return (.caption2, .caption2)
        }
    }

    var postScriptAdi: String { "Inter-\(olcu.agirlik)" }

    var font: Font {
        let f = Font.custom(postScriptAdi, size: olcu.boyut, relativeTo: olcekStili.0)
        return olcu.esRakam ? f.monospacedDigit() : f
    }

    /// `enCok`: gezinme/sekme çubuğu gibi yüksekliği sabit yerlerde ölçek sınırı.
    func uiFont(enCok: CGFloat = .greatestFiniteMagnitude) -> UIFont {
        let f = UIFont(name: postScriptAdi, size: olcu.boyut) ?? .systemFont(ofSize: olcu.boyut)
        return UIFontMetrics(forTextStyle: olcekStili.1).scaledFont(for: f, maximumPointSize: min(enCok, 200))
    }
}

extension View {
    /// Yazı rolü + renk. Inter'in doğal satır yüksekliği ~1,21; aradaki fark satır aralığı olarak eklenir.
    func yazi(_ y: Yazi, _ renk: Color = Renk.metin) -> some View {
        font(y.font)
            .tracking(y.olcu.aralik)
            .lineSpacing(max(0, y.olcu.satir - y.olcu.boyut * 1.21))
            .foregroundColor(renk)
    }
}

enum Gorunum {
    /// Sistem çubukları tema renk ve yazı tipiyle.
    static func uygula() {
        let nav = UINavigationBarAppearance()
        nav.configureWithOpaqueBackground()
        nav.backgroundColor = Renk.uiRenk("BrandDeepForest")
        nav.shadowColor = .clear
        let metin = Renk.uiRenk("BrandOffWhite")
        nav.largeTitleTextAttributes = [.font: Yazi.headlineMedium.uiFont(enCok: 40), .foregroundColor: metin]
        nav.titleTextAttributes = [.font: Yazi.titleMedium.uiFont(enCok: 24), .foregroundColor: metin]
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().scrollEdgeAppearance = nav
        UINavigationBar.appearance().compactAppearance = nav

        let tab = UITabBarAppearance()
        tab.configureWithOpaqueBackground()
        tab.backgroundColor = Renk.uiRenk("BrandSecondaryForest")
        let etiket = UIFont(name: Yazi.labelMedium.postScriptAdi, size: 11) ?? .systemFont(ofSize: 11)
        for oge in [tab.stackedLayoutAppearance, tab.inlineLayoutAppearance, tab.compactInlineLayoutAppearance] {
            oge.normal.iconColor = Renk.uiRenk("BrandTextMuted")
            oge.normal.titleTextAttributes = [.font: etiket, .foregroundColor: Renk.uiRenk("BrandTextMuted")]
            oge.selected.iconColor = Renk.uiRenk("BrandGoldLight")
            oge.selected.titleTextAttributes = [.font: etiket, .foregroundColor: Renk.uiRenk("BrandGoldLight")]
        }
        UITabBar.appearance().standardAppearance = tab
        UITabBar.appearance().scrollEdgeAppearance = tab
    }
}
