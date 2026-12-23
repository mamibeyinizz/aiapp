import SwiftUI

/// Giriş ekranı süslemeleri (Android `LoginScreen.kt`): orman zemini + altın zerreler, ayraç, yılan kenarlık, başlık parıltısı.
/// "Hareketi Azalt" açıkken ya da uygulama arka plandayken hareket durur.
struct GirisZemini: View {
    var hareketli: Bool

    private struct Zerre { let x, y, hiz, r, alfa, faz: Double }
    private static let zerreler: [Zerre] = [
        (0.08, 0.05, 0.8, 2.8, 0.26, 0.1), (0.16, 0.42, 1.1, 3.0, 0.24, 0.8), (0.22, 0.85, 0.7, 2.4, 0.18, 2.1),
        (0.32, 0.15, 0.9, 1.8, 0.10, 1.4), (0.41, 0.65, 0.8, 1.6, 0.08, 3.2), (0.48, 0.28, 1.0, 1.8, 0.09, 0.5),
        (0.55, 0.90, 0.6, 1.8, 0.10, 1.9), (0.62, 0.48, 0.9, 1.6, 0.08, 2.7), (0.68, 0.10, 0.8, 1.8, 0.11, 0.3),
        (0.78, 0.75, 1.1, 2.8, 0.24, 1.1), (0.85, 0.35, 0.8, 3.0, 0.26, 2.4), (0.92, 0.58, 1.0, 2.6, 0.24, 0.9),
        (0.12, 0.72, 0.9, 3.2, 0.27, 1.7), (0.36, 0.93, 1.0, 2.0, 0.12, 2.9), (0.58, 0.08, 0.8, 2.2, 0.14, 0.6),
        (0.66, 0.82, 1.1, 2.4, 0.18, 1.2), (0.76, 0.22, 0.7, 3.0, 0.26, 2.3), (0.88, 0.02, 0.9, 2.6, 0.22, 3.0),
    ].map { Zerre(x: $0.0, y: $0.1, hiz: $0.2, r: $0.3, alfa: $0.4, faz: $0.5) }

    var body: some View {
        ZStack {
            Renk.zemin
            GeometryReader { g in
                RadialGradient(colors: [Renk.yuzey.opacity(0.5), Renk.zemin, Renk.koyuZemin.opacity(0.85)],
                               center: UnitPoint(x: 0.5, y: 0.45), startRadius: 0, endRadius: hypot(g.size.width, g.size.height) * 0.8)
            }
            TimelineView(.animation(minimumInterval: 1 / 30, paused: !hareketli)) { t in
                Canvas { c, boyut in
                    let ilerleme = (t.date.timeIntervalSinceReferenceDate / 20).truncatingRemainder(dividingBy: 1)
                    for z in Self.zerreler {
                        let y = (z.y + ilerleme * z.hiz).truncatingRemainder(dividingBy: 1) * (boyut.height + 120) - 60
                        let x = z.x * boyut.width + sin(ilerleme * 2 * .pi + z.faz) * 12
                        c.fill(Path(ellipseIn: CGRect(x: x - z.r, y: y - z.r, width: z.r * 2, height: z.r * 2)),
                               with: .color(Renk.altin.opacity(z.alfa * 0.65)))
                    }
                }
            }
        }
        .ignoresSafeArea()
        .accessibilityHidden(true)
    }
}

struct AltinAyrac: View {
    var body: some View {
        HStack(spacing: 8) {
            LinearGradient(colors: [.clear, Renk.altin, Renk.altinAcik], startPoint: .leading, endPoint: .trailing).frame(height: 1.2)
            Rectangle().fill(Renk.altinAcik).frame(width: 5.7, height: 5.7).rotationEffect(.degrees(45))
            LinearGradient(colors: [Renk.altinAcik, Renk.altin, .clear], startPoint: .leading, endPoint: .trailing).frame(height: 1.2)
        }
        .frame(width: 200, height: 10)
        .accessibilityHidden(true)
    }
}

/// Düğme kenarında dolaşan altın ışık: başı parlak, kuyruğu söner (3,6 sn'de bir tur).
struct YilanKenarlik: View {
    var hareketli: Bool
    private let katman = 14
    private let uzunluk = 0.28

    var body: some View {
        if hareketli {
            TimelineView(.animation(minimumInterval: 1 / 30)) { t in
                Canvas { c, boyut in
                    let yol = Path(roundedRect: CGRect(origin: .zero, size: boyut).insetBy(dx: 1.1, dy: 1.1), cornerRadius: 10.9)
                    let kuyruk = (t.date.timeIntervalSinceReferenceDate / 3.6).truncatingRemainder(dividingBy: 1)
                    let bas = kuyruk + uzunluk
                    let stil = StrokeStyle(lineWidth: 2.2, lineCap: .round)
                    let renk = GraphicsContext.Shading.color(Renk.altinAcik.opacity(0.2))
                    for i in 0..<katman {
                        let k = kuyruk + uzunluk * Double(i) / Double(katman)
                        if k < 1 { c.stroke(yol.trimmedPath(from: k, to: min(bas, 1)), with: renk, style: stil) }
                        if bas > 1 { c.stroke(yol.trimmedPath(from: max(k - 1, 0), to: bas - 1), with: renk, style: stil) }
                    }
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }
}

/// Başlıktan 6 sn'de bir geçen altın ışık.
struct ParlayanBaslik: View {
    var metin: String
    var hareketli: Bool

    var body: some View {
        let yazi = Text(metin).font(Yazi.headlineMedium.font)
        yazi
            .foregroundColor(Renk.metin)
            .overlay {
                if hareketli {
                    TimelineView(.animation(minimumInterval: 1 / 30)) { t in
                        let an = t.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 6) / 2.4
                        let x = -0.4 + 1.8 * min(an, 1)
                        LinearGradient(colors: [.clear, Renk.altinAcik.opacity(0.85), .clear],
                                       startPoint: UnitPoint(x: x - 0.4, y: 0), endPoint: UnitPoint(x: x + 0.4, y: 0))
                    }
                    .mask(yazi)
                    .accessibilityHidden(true)
                }
            }
            .multilineTextAlignment(.center)
    }
}
