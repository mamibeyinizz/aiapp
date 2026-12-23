import SwiftUI

/// Android ana kart: yüzey rengi, 1 pt kenar, 16 köşe.
struct KartStili: ViewModifier {
    var kenar = Renk.kenar
    var kalinlik: CGFloat = 1
    var kose: CGFloat = 16

    func body(content: Content) -> some View {
        content
            .background(Renk.yuzey)
            .clipShape(RoundedRectangle(cornerRadius: kose))
            .overlay(RoundedRectangle(cornerRadius: kose).strokeBorder(kenar, lineWidth: kalinlik))
    }
}

extension View {
    func kart(kenar: Color = Renk.kenar, kalinlik: CGFloat = 1, kose: CGFloat = 16) -> some View {
        modifier(KartStili(kenar: kenar, kalinlik: kalinlik, kose: kose))
    }
}

/// Dolgulu düğme; en az 48 pt yükseklik.
struct DolguDugme: ButtonStyle {
    var zemin = Renk.altin
    var metin = Renk.zemin
    @Environment(\.isEnabled) private var etkin

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .yazi(.labelLarge, metin)
            .padding(.horizontal, 16)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(zemin.opacity(configuration.isPressed ? 0.8 : 1))
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .opacity(etkin ? 1 : 0.5)
            .contentShape(Rectangle())
    }
}

struct CerceveDugme: ButtonStyle {
    var renk = Renk.kirmiziMetin
    var kenar = Renk.kirmizi.opacity(0.45)

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .yazi(.labelLarge, renk)
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
            .frame(minHeight: 48)
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(kenar))
            .opacity(configuration.isPressed ? 0.7 : 1)
            .contentShape(Rectangle())
    }
}

struct BosDurum: View {
    var ikon: String
    var baslik: String
    var aciklama: String?

    var body: some View {
        VStack(spacing: 4) {
            Image(systemName: ikon)
                .font(.system(size: 48))
                .foregroundColor(Renk.metinIkincil.opacity(0.5))
                .padding(.bottom, 8)
                .accessibilityHidden(true)
            Text(baslik).yazi(.titleMedium)
            if let aciklama { Text(aciklama).yazi(.bodyMedium, Renk.metinIkincil) }
        }
        .multilineTextAlignment(.center)
        .padding(24)
        .frame(maxWidth: 480)
        .accessibilityElement(children: .combine)
    }
}

/// Dinleyici hatası şeridi (ekranın üstünde).
struct HataSeridi: View {
    var hata: VeriHatasi
    var tekrarDene: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Text(hata.seritMesaji).yazi(.bodyMedium).frame(maxWidth: .infinity, alignment: .leading)
            if hata.tekrarDenenebilir {
                Button(action: tekrarDene) {
                    Text("Tekrar dene").yazi(.bodySmall).padding(.horizontal, 14).frame(minHeight: 44)
                        .background(Renk.yuzeyIkincil).clipShape(Capsule())
                }
            }
        }
        .padding(14)
        .kart()
        .padding(12)
        .accessibilityIdentifier("listener_error_banner")
    }
}

/// Kısa süreli alt bildirim (Android Toast karşılığı).
struct BildirimKatmani: ViewModifier {
    @Binding var metin: String?

    func body(content: Content) -> some View {
        content.overlay(alignment: .bottom) {
            if let m = metin {
                Text(m).yazi(.bodyMedium).multilineTextAlignment(.center)
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .background(Renk.yuzeyIkincil).clipShape(RoundedRectangle(cornerRadius: 12))
                    .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Renk.kenar))
                    .padding(16)
                    .transition(.opacity)
                    .accessibilityIdentifier("bildirim")
                    .task(id: m) {
                        UIAccessibility.post(notification: .announcement, argument: m)
                        try? await Task.sleep(nanoseconds: 3_500_000_000)
                        if !Task.isCancelled { withAnimation { metin = nil } }
                    }
            }
        }
    }
}

extension View {
    func bildirim(_ metin: Binding<String?>) -> some View { modifier(BildirimKatmani(metin: metin)) }
}
