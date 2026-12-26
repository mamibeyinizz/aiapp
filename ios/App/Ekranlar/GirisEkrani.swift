import SwiftUI

struct GirisEkrani: View {
    private enum Alan { case kullanici, sifre }

    @EnvironmentObject private var oturum: OturumModel
    @Environment(\.accessibilityReduceMotion) private var azHareket
    @Environment(\.scenePhase) private var faz
    @State private var kullaniciAdi = ""
    @State private var sifre = ""
    @State private var sifreGorunur = false
    @FocusState private var odak: Alan?

    private var hareketli: Bool { !azHareket && faz == .active }

    var body: some View {
        GeometryReader { g in
            ScrollView {
                VStack(spacing: 0) {
                    form.frame(maxWidth: 360)
                    altBilgi.padding(.top, 24)
                }
                .padding(.horizontal, 28)
                .padding(.vertical, 16)
                .frame(maxWidth: .infinity, minHeight: g.size.height)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .background(GirisZemini(hareketli: hareketli).onTapGesture { odak = nil })
    }

    private var form: some View {
        VStack(spacing: 0) {
            ParlayanBaslik(metin: "Operasyon Yönetimi", hareketli: hareketli)
                .accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier("app_title")
            AltinAyrac().padding(.vertical, 12)
            Text("Yönetim · Servis · Operasyon").yazi(.bodyMedium, Renk.metinIkincil).multilineTextAlignment(.center)

            GirisAlani(etiket: "Kullanıcı Adı", ikon: "person.fill", odakta: odak == .kullanici, dolu: !kullaniciAdi.isEmpty) {
                TextField("", text: $kullaniciAdi)
                    .textContentType(.username)
                    .keyboardType(.asciiCapable)
                    .submitLabel(.next)
                    .focused($odak, equals: .kullanici)
                    .onSubmit { odak = .sifre }
                    .accessibilityLabel("Kullanıcı Adı")
                    .accessibilityIdentifier("username_input")
                    .onChange(of: kullaniciAdi) { yeni in
                        let temiz = IsletmeKodu.normalize(yeni)
                        if temiz != yeni { kullaniciAdi = temiz }
                    }
            }
            .onTapGesture { odak = .kullanici }
            .padding(.top, 24)

            GirisAlani(etiket: "Şifre", ikon: "lock.fill", odakta: odak == .sifre, dolu: !sifre.isEmpty) {
                Group {
                    if sifreGorunur { TextField("", text: $sifre) } else { SecureField("", text: $sifre) }
                }
                .textContentType(.password)
                .submitLabel(.go)
                .focused($odak, equals: .sifre)
                .onSubmit(girisYap)
                .accessibilityLabel("Şifre")
                .accessibilityIdentifier("password_input")
                Button { sifreGorunur.toggle() } label: {
                    Image(systemName: sifreGorunur ? "eye" : "eye.slash")
                        .foregroundColor(odak == .sifre ? Renk.altin : Renk.metinIkincil)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel(sifreGorunur ? "Şifreyi gizle" : "Şifreyi göster")
            }
            .onTapGesture { odak = .sifre }
            .padding(.top, 14)

            girisDugmesi.padding(.top, 22)

            if let bilgi = oturum.girisBilgisi {
                Text(bilgi).yazi(.bodyMedium, Renk.metin).multilineTextAlignment(.center)
                    .padding(.top, 10)
                    .accessibilityIdentifier("login_info_text")
                    .task(id: bilgi) { UIAccessibility.post(notification: .announcement, argument: bilgi) }
            }

            if let hata = oturum.girisHatasi {
                Text(hata).yazi(.bodyMedium, Renk.kirmiziMetin).multilineTextAlignment(.center)
                    .padding(.top, 10)
                    .accessibilityIdentifier("login_error_text")
                    .task(id: hata) { UIAccessibility.post(notification: .announcement, argument: hata) }
            }
        }
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
    }

    private var girisDugmesi: some View {
        Button(action: girisYap) {
            Group {
                if oturum.girisSuruyor {
                    ProgressView().tint(Renk.altin).accessibilityLabel("Giriş yapılıyor, lütfen bekleyin")
                } else {
                    Text("Giriş Yap").yazi(.titleMedium)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(Renk.yuzey.opacity(oturum.girisSuruyor ? 0.5 : 1))
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Renk.altin.opacity(azHareket ? 0.85 : 0.35), lineWidth: 1.2))
            .overlay(YilanKenarlik(hareketli: hareketli))
        }
        .disabled(oturum.girisSuruyor)
        .accessibilityIdentifier("login_button")
    }

    private var altBilgi: some View {
        VStack(spacing: 0) {
            Link(destination: Baglantilar.gizlilik) {
                Text(Baglantilar.gizlilikEtiketi).yazi(.labelSmall, Renk.metinIkincil).frame(minHeight: 48)
            }
            .accessibilityIdentifier("login_privacy_link")
            Text("QRMENUOFFICIAL").yazi(.labelSmall, Renk.metinIkincil.opacity(0.85))
        }
    }

    private func girisYap() {
        odak = nil
        Task { await oturum.girisYap(kullaniciAdi: kullaniciAdi, sifre: sifre) }
    }
}

/// Material "outlined" alan görünümü: ikon, içeride küçülen etiket, 12 köşe.
private struct GirisAlani<Icerik: View>: View {
    var etiket: String
    var ikon: String
    var odakta: Bool
    var dolu: Bool
    @ViewBuilder var icerik: Icerik

    var body: some View {
        let yukarida = odakta || dolu
        HStack(spacing: 12) {
            Image(systemName: ikon)
                .foregroundColor(odakta ? Renk.altin : Renk.metinIkincil)
                .frame(width: 24)
                .accessibilityHidden(true)
            ZStack(alignment: .leading) {
                Text(etiket)
                    .yazi(yukarida ? .bodySmall : .bodyLarge, odakta ? Renk.altinAcik : Renk.metinIkincil)
                    .offset(y: yukarida ? -12 : 0)
                    .accessibilityHidden(true)
                HStack(spacing: 0) { icerik }
                    .font(Yazi.bodyLarge.font)
                    .foregroundColor(Renk.metin)
                    .tint(Renk.altin)
                    .offset(y: yukarida ? 8 : 0)
            }
        }
        .padding(.leading, 14)
        .padding(.trailing, 6)
        .frame(minHeight: 58)
        .background(odakta ? Renk.yuzeyIkincil.opacity(0.5) : Renk.yuzey.opacity(0.4))
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(odakta ? Renk.altin : Renk.girdiKenari, lineWidth: odakta ? 2 : 1))
        .contentShape(Rectangle())
        .animation(.easeOut(duration: 0.15), value: yukarida)
    }
}
