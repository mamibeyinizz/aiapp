import SwiftUI

/// Hesabımı Sil (App Store 5.1.1(v)): ne silinir, ne kalır, şifreyle onay. Admin'e gösterilmez.
/// Alttan açılan pencere değil alt sayfadır: belge silinince kök ekran değişir ve sayfa onunla birlikte kapanır.
struct HesapSilmeEkrani: View {
    static let baslik = "Hesabımı Sil"

    var vardiyaAcik: Bool
    @EnvironmentObject private var oturum: OturumModel
    @State private var sifre = ""
    @State private var hata: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                bolum("Silinecekler", ["Giriş hesabınız (kullanıcı adı ve şifre)", "Adınız, kullanıcı adınız, rolünüz ve şube kaydınız"], ikon: "trash")
                bolum("İşletmede kalacaklar", ["Geçmiş vardiya, mola, çağrı ve duyuru kayıtları. Bu kayıtlarda adınız görünmeye devam eder."], ikon: "archivebox")
                Text("Bu işlem geri alınamaz. Yeniden çalışmak için yöneticinizin size yeni hesap açması gerekir.")
                    .yazi(.bodyMedium)
                    .accessibilityIdentifier("silme_uyarisi")
                Link(destination: Baglantilar.gizlilik) {
                    Text(Baglantilar.gizlilikEtiketi).yazi(.labelLarge, Renk.altinAcik).frame(minHeight: 48)
                }
                if vardiyaAcik { engel } else { onay }
            }
            .padding(16)
            .okunurGenislik()
        }
        .scrollDismissesKeyboard(.interactively)
        .altSayfa(Self.baslik)
        .navigationBarBackButtonHidden(oturum.silmeSuruyor)
    }

    private var engel: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(OturumModel.vardiyaAcik).yazi(.titleMedium, Renk.kirmiziMetin)
            Text("Vardiyam sekmesinden vardiyayı bitirip bu sayfaya dönün.").yazi(.bodyMedium, Renk.metinIkincil)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .kart()
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("silme_engeli")
    }

    private var onay: some View {
        VStack(alignment: .leading, spacing: 14) {
            FormAlani(baslik: "Onaylamak için şifreniz", metin: $sifre, kimlik: "delete_account_password", gizli: true, ham: true)
                .disabled(oturum.silmeSuruyor)
            if let hata { Text(hata).yazi(.bodyMedium, Renk.kirmiziMetin).accessibilityIdentifier("delete_account_error") }
            Button(oturum.silmeSuruyor ? "Siliniyor…" : "Hesabımı Kalıcı Olarak Sil") { Task { await sil() } }
                .buttonStyle(DolguDugme(zemin: Renk.kirmizi, metin: Renk.metin))
                .disabled(oturum.silmeSuruyor)
                .accessibilityIdentifier("delete_account_confirm")
        }
    }

    private func bolum(_ baslik: String, _ satirlar: [String], ikon: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(baslik).yazi(.titleMedium).accessibilityAddTraits(.isHeader)
            ForEach(satirlar, id: \.self) { s in
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Image(systemName: ikon).font(.system(size: 14)).foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
                    Text(s).yazi(.bodyMedium, Renk.metinIkincil)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .kart()
    }

    private func sil() async {
        hata = nil
        hata = await oturum.hesabiSil(sifre: sifre)
        guard let hata else { return }
        sifre = ""
        UIAccessibility.post(notification: .announcement, argument: hata)
    }
}

/// Garson, mutfak, bar, komi: sayfa açıkken vardiya bitirilirse form kendiliğinden gelir.
struct PersonelHesapSilme: View {
    @ObservedObject var vardiya: VardiyaModel

    var body: some View { HesapSilmeEkrani(vardiyaAcik: vardiya.acikVardiya != nil) }
}

/// Kullanıcı kaydı silindi, giriş hesabı siliniyor ya da silinemedi. Ana ekran kapalı olduğu için hiçbir dinleyici hata gösteremez.
struct SilmeYarimEkrani: View {
    @EnvironmentObject private var oturum: OturumModel

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                if oturum.silmeSuruyor {
                    ProgressView().tint(Renk.altin).accessibilityHidden(true)
                    Text("Hesabınız siliniyor…").yazi(.titleMedium)
                } else {
                    Image(systemName: "exclamationmark.triangle.fill").font(.system(size: 40)).foregroundColor(Renk.kirmiziMetin).accessibilityHidden(true)
                    Text("Silme tamamlanmadı").yazi(.titleMedium).accessibilityAddTraits(.isHeader)
                    Text(aciklama).yazi(.bodyMedium, Renk.metinIkincil).accessibilityIdentifier("delete_account_pending")
                    Button("Yeniden dene") { Task { await oturum.silmeyiTamamla() } }
                        .buttonStyle(DolguDugme())
                        .accessibilityIdentifier("delete_account_retry")
                    Button("Daha sonra") { oturum.cikisYap() }
                        .buttonStyle(CerceveDugme(renk: Renk.metinIkincil, kenar: .clear))
                        .accessibilityHint("Çıkış yapar. Aynı hesapla yeniden girince silme buradan sürer.")
                }
            }
            .multilineTextAlignment(.center)
            .padding(24)
            .padding(.top, 96)
            .okunurGenislik()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Renk.zemin.ignoresSafeArea())
        .task(id: oturum.silmeHatasi) {
            if let h = oturum.silmeHatasi { UIAccessibility.post(notification: .announcement, argument: "Silme tamamlanmadı. \(h)") }
        }
    }

    private var aciklama: String {
        [oturum.silmeHatasi, "Kullanıcı kaydınız silindi, giriş hesabınız henüz silinmedi. \"Daha sonra\"yı seçerseniz aynı kullanıcı adı ve şifreyle girince buradan devam edersiniz."]
            .compactMap { $0 }.joined(separator: " ")
    }
}
