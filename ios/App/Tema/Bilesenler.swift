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
    var kenar = Color.clear
    @Environment(\.isEnabled) private var etkin

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .yazi(.labelLarge, metin)
            .padding(.horizontal, 16)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(zemin.opacity(configuration.isPressed ? 0.8 : 1))
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(kenar))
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

/// Tek seferlik yüklemenin hatası: metin + "Tekrar dene" (çevrimdışı dahil; bu ekranlar kendiliğinden yenilenmez).
struct YuklenemediDurumu: View {
    var hata: VeriHatasi
    var varsayilan: String
    var tekrarDene: () async -> Void

    var body: some View {
        VStack(spacing: 4) {
            BosDurum(ikon: hata == .ag ? "wifi.slash" : "exclamationmark.triangle", baslik: hata.yuklemeMesaji(varsayilan))
            Button("Tekrar dene") { Task { await tekrarDene() } }
                .buttonStyle(CerceveDugme(renk: Renk.altinAcik, kenar: Renk.altin.opacity(0.5)))
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("yukleme_hatasi")
    }
}

/// Dar ekranda tek, iPad'de 2–3 sütunlu kart ızgarası.
struct KartIzgarasi<Icerik: View>: View {
    /// Tek kart yarım genişlikte kalmasın, satırın iki kenarına da yaslansın.
    var tekSutun = false
    @ViewBuilder var icerik: Icerik

    var body: some View {
        LazyVGrid(columns: [GridItem(tekSutun ? .flexible() : .adaptive(minimum: 280), spacing: 12, alignment: .top)], spacing: 10) { icerik }
            .padding(.horizontal, 16)
            .padding(.bottom, 16)
            .izgaraGenisligi()
    }
}

/// Bugün / Bu Hafta / Bu Ay / Tarih Seç. Son düğme her dokunuşta tarih penceresini açar.
struct DonemSecici: View {
    var donem: Donem
    var kimlik: String
    var sec: (Donem) -> Void
    @State private var tarihSeciliyor = false

    var body: some View {
        SuzgecSatiri(secenekler: donem.etiketler(), secili: Binding(get: { donem.sira }, set: { i in
            if i == 3 { tarihSeciliyor = true } else { sec([Donem.bugun, .hafta, .ay][i]) }
        }), kimlik: kimlik)
        .sheet(isPresented: $tarihSeciliyor) { TarihAraligiSayfasi(donem: donem, sec: sec) }
    }
}

private struct TarihAraligiSayfasi: View {
    var sec: (Donem) -> Void
    @State private var bas: Date
    @State private var son: Date
    @Environment(\.dismiss) private var kapat

    init(donem: Donem, sec: @escaping (Donem) -> Void) {
        self.sec = sec
        var a = Date(), b = Date()
        if case .ozel(let x, let y) = donem { (a, b) = (x, y) }
        _bas = State(wrappedValue: a)
        _son = State(wrappedValue: b)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Tarih Aralığı Seçin").yazi(.titleMedium).accessibilityAddTraits(.isHeader)
                DatePicker(selection: $bas, in: ...Date(), displayedComponents: [.date]) { Text("Başlangıç Tarihi").yazi(.bodyLarge) }
                    .frame(minHeight: 48)
                DatePicker(selection: $son, in: ...Date(), displayedComponents: [.date]) { Text("Bitiş Tarihi").yazi(.bodyLarge) }
                    .frame(minHeight: 48)
                HStack(spacing: 8) {
                    Button("Vazgeç") { kapat() }.buttonStyle(CerceveDugme(renk: Renk.metinIkincil, kenar: .clear))
                    Button("Uygula") {
                        sec(.ozel(min(bas, son), max(bas, son)))
                        kapat()
                    }
                    .buttonStyle(DolguDugme())
                    .accessibilityIdentifier("tarih_uygula")
                }
            }
            .padding(20)
        }
        .environment(\.locale, Locale(identifier: "tr_TR"))
        .background(Renk.yuzey.ignoresSafeArea())
        .presentationDetents([.medium])
        .preferredColorScheme(.dark)
    }
}

/// Etiketli metin alanı; `gizli` ise göster/gizle düğmesi vardır.
struct FormAlani: View {
    var baslik: String
    @Binding var metin: String
    var kimlik: String
    var ipucu: String?
    var gizli = false
    var satir = 1
    var klavye = UIKeyboardType.default
    /// Kullanıcı adı ve şifre: otomatik büyük harf ve düzeltme kapalı.
    var ham = false
    @State private var gorunur = false
    @FocusState private var odakta: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(baslik).yazi(.bodyMedium, Renk.metinIkincil).accessibilityHidden(true)
            HStack(spacing: 4) {
                alan
                    .yazi(.bodyLarge)
                    .focused($odakta)
                    .keyboardType(klavye)
                    .textInputAutocapitalization(ham ? .never : .sentences)
                    .autocorrectionDisabled(ham)
                    .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                    .accessibilityLabel(baslik)
                    .accessibilityHint(ipucu ?? "")
                    .accessibilityIdentifier(kimlik)
                if gizli {
                    Button { gorunur.toggle() } label: {
                        Image(systemName: gorunur ? "eye.slash" : "eye").foregroundColor(Renk.metinIkincil).frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .accessibilityLabel(gorunur ? "Şifreyi gizle" : "Şifreyi göster")
                }
            }
            .padding(.horizontal, 14)
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(odakta ? Renk.metin : Renk.metinIkincil))
            if let ipucu { Text(ipucu).yazi(.bodySmall, Renk.metinIkincil).accessibilityHidden(true) }
        }
    }

    @ViewBuilder private var alan: some View {
        if gizli && !gorunur {
            SecureField("", text: $metin, prompt: nil).textContentType(.oneTimeCode)  // iOS güçlü şifre önerisi alanı kaplamasın
        } else if satir > 1 {
            TextField("", text: $metin, prompt: nil, axis: .vertical).lineLimit(satir...8).padding(.vertical, 12)
        } else {
            TextField("", text: $metin, prompt: nil)
        }
    }
}

/// Form pencerelerinin ortak iskeleti: başlık + içerik, yükseklik içerik kadar. Sığmazsa (klavye, büyük yazı) kaydırılır.
struct Pencere<Icerik: View>: View {
    var baslik: String
    @ViewBuilder var icerik: Icerik
    @State private var yukseklik: CGFloat = 0

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(baslik).yazi(.titleMedium).accessibilityAddTraits(.isHeader)
                icerik
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
            .okunurGenislik()
            .background(GeometryReader { g in
                Color.clear.onAppear { yukseklik = g.size.height }.onChange(of: g.size.height) { yukseklik = $0 }
            })
        }
        .frame(idealHeight: yukseklik > 0 ? yukseklik : nil)
        .background(Renk.yuzey.ignoresSafeArea())
        .presentationDetents([yukseklik > 0 ? .height(yukseklik.rounded(.up)) : .medium])
        .modifier(IcerigeGoreYukseklik())
        .preferredColorScheme(.dark)
        .environment(\.locale, Locale(identifier: "tr_TR"))
    }
}

/// iPad'in ortadaki penceresi `presentationDetents`e uymaz; yüksekliği iOS 18'den beri buradan ayarlanır.
private struct IcerigeGoreYukseklik: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) { content.presentationSizing(.form.fitted(horizontal: false, vertical: true)) } else { content }
    }
}

/// Alttan açılan form: başlık, içerik, hata, Vazgeç + onay düğmesi. Onay işi nil dönerse (oldu) sayfa kapanır.
struct FormSayfasi<Icerik: View>: View {
    var baslik: String
    var onay: String
    var surerken: String
    var kimlik: String
    var yikici = false
    /// Onay penceresinden önceki yerel denetim; hata metni döner.
    var denetim: () -> String? = { nil }
    /// Doluysa işlemden önce sorulur.
    var soru: (baslik: String, metin: String, evet: String)?
    /// Hata metni döner; nil: oldu.
    var islem: () async -> String?
    @ViewBuilder var icerik: Icerik
    @State private var hata: String?
    @State private var suruyor = false
    @State private var soruluyor = false
    @Environment(\.dismiss) private var kapat

    var body: some View {
        Pencere(baslik: baslik) {
            icerik.disabled(suruyor)
            if let hata { Text(hata).yazi(.bodyMedium, Renk.kirmiziMetin).accessibilityIdentifier("form_hatasi") }
            // Büyük yazıda yan yana sığmayan düğmeler alt alta iner.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { vazgecDugmesi; onayDugmesi }
                VStack(spacing: 8) { onayDugmesi; vazgecDugmesi }
            }
        }
        .interactiveDismissDisabled(suruyor)
        .alert(soru?.baslik ?? "", isPresented: $soruluyor) {
            Button("Geri", role: .cancel) {}
            Button(soru?.evet ?? "") { Task { await gonder() } }
        } message: { Text(soru?.metin ?? "") }
    }

    private var vazgecDugmesi: some View {
        Button("Vazgeç") { kapat() }
            .buttonStyle(CerceveDugme(renk: Renk.metinIkincil, kenar: .clear))
            .disabled(suruyor)
    }

    private var onayDugmesi: some View {
        Button(suruyor ? surerken : onay, action: dokunuldu)
            .buttonStyle(DolguDugme(zemin: yikici ? Renk.kirmizi : Renk.altin, metin: yikici ? Renk.metin : Renk.zemin))
            .disabled(suruyor)
            .accessibilityIdentifier(kimlik)
    }

    private func dokunuldu() {
        hata = denetim()
        if hata != nil { return }
        if soru != nil { soruluyor = true } else { Task { await gonder() } }
    }

    private func gonder() async {
        guard !suruyor else { return }
        suruyor = true
        hata = await islem()
        suruyor = false
        if let hata { UIAccessibility.post(notification: .announcement, argument: hata) } else { kapat() }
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
                        // Uzun uyarı okunacak kadar kalır (şube dışı mesajı ~7 sn).
                        try? await Task.sleep(nanoseconds: UInt64(max(3.5, Double(m.count) * 0.08) * 1_000_000_000))
                        if !Task.isCancelled { withAnimation { metin = nil } }
                    }
            }
        }
    }
}

extension View {
    func bildirim(_ metin: Binding<String?>) -> some View { modifier(BildirimKatmani(metin: metin)) }
}

/// Android `FilterTabButton` satırı: seçili düğme altın çerçeve + ✓.
struct SuzgecSatiri: View {
    var secenekler: [String]
    @Binding var secili: Int
    var kimlik: String

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(secenekler.enumerated()), id: \.offset) { i, ad in
                    let s = i == secili
                    Button { secili = i } label: {
                        HStack(spacing: 6) {
                            if s { Image(systemName: "checkmark").font(.system(size: 13, weight: .bold)).foregroundColor(Renk.altinAcik) }
                            Text(ad).yazi(.labelLarge, s ? Renk.metin : Renk.metinIkincil).lineLimit(1)
                        }
                        .padding(.horizontal, 12)
                        .frame(minHeight: 48)
                        .background(s ? Renk.yuzeyIkincil : Renk.yuzey)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(s ? Renk.altin : Renk.kenar, lineWidth: s ? 2 : 1))
                    }
                    .accessibilityAddTraits(s ? .isSelected : [])
                    .accessibilityIdentifier("\(kimlik)_\(i)")
                }
            }
            .padding(.horizontal, 16)
        }
        .padding(.vertical, 12)
    }
}

/// Küçük bilgi etiketi (çip).
struct Cip: View {
    var metin: String
    var renk = Renk.metinIkincil
    var zemin = Renk.yuzeyIkincil
    var kenar = Renk.kenar

    var body: some View {
        Text(metin).yazi(.labelMedium, renk)
            .padding(.horizontal, 8).padding(.vertical, 3)
            .background(zemin)
            .clipShape(RoundedRectangle(cornerRadius: 6))
            .overlay(RoundedRectangle(cornerRadius: 6).strokeBorder(kenar))
    }
}

/// Sağ alttaki yuvarlak köşeli + düğmesi.
struct ArtiDugmesi: View {
    var etiket: String
    var kimlik: String
    var ac: () -> Void

    var body: some View {
        Button(action: ac) {
            Image(systemName: "plus").font(.system(size: 22, weight: .semibold)).foregroundColor(Renk.zemin)
                .frame(width: 56, height: 56).background(Renk.altin).clipShape(RoundedRectangle(cornerRadius: 16))
        }
        .padding(16)
        .accessibilityLabel(etiket)
        .accessibilityIdentifier(kimlik)
    }
}

/// Yuvarlak zeminde satır simgesi.
struct SatirIkonu: View {
    static let boyut: CGFloat = 40
    var ad: String
    var renk = Renk.metin

    var body: some View {
        Image(systemName: ad).font(.system(size: 17)).foregroundColor(renk)
            .frame(width: Self.boyut, height: Self.boyut)
            .background(Renk.yuzeyIkincil)
            .clipShape(Circle())
            .accessibilityHidden(true)
    }
}

/// iOS 26 çubuk öğelerine cam düğme zemini verir; başlıkta kapatılır. Dallanma görünüm düzeyindedir:
/// `toolbar` içinde `if #available` iOS 17.5 ister.
private struct SolBaslik: ViewModifier {
    var baslik: String

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.toolbar {
                ToolbarItem(placement: .navigationBarLeading) { metin }.sharedBackgroundVisibility(.hidden)
                ToolbarItem(placement: .principal) { bosluk }.sharedBackgroundVisibility(.hidden)
            }
        } else {
            content.toolbar {
                ToolbarItem(placement: .navigationBarLeading) { metin }
                ToolbarItem(placement: .principal) { bosluk }
            }
        }
    }

    private var metin: some View {
        Text(baslik).font(Font(Yazi.titleMedium.uiFont(enCok: 24) as CTFont)).foregroundColor(Renk.metin)
            .lineLimit(1)
            .fixedSize()
            .accessibilityAddTraits(.isHeader)
            .accessibilityIdentifier("sol_baslik")
    }

    /// Ortadaki sistem başlığının yerini tutar; yoksa başlık iki kez görünürdü. `accessibilityHidden`e rağmen iOS bu 1×1 öğeye
    /// çubuğun başlığını etiket olarak veriyor: başlığı adıyla arayan test bunu bulur, `sol_baslik` ile aranmalı.
    private var bosluk: some View { Color.clear.frame(width: 1, height: 1).accessibilityHidden(true) }
}

extension View {
    /// Sekme içinden açılan alt sayfa.
    func altSayfa(_ baslik: String) -> some View {
        frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Renk.zemin.ignoresSafeArea())
            .navigationTitle(baslik)
            .navigationBarTitleDisplayMode(.inline)
    }

    /// Müdür ve admin sekme köklerinin başlığı: her ekranda solda durur. Sistem sığan başlığı ortalıyor, sığmayanı sola alıyor.
    func solBaslik(_ baslik: String) -> some View {
        navigationTitle(baslik)  // geri düğmesinin adı ve çubuğun kimliği; çizimi SolBaslik yapar
            .navigationBarTitleDisplayMode(.inline)
            .modifier(SolBaslik(baslik: baslik))
    }

    /// Geniş ekranda (iPad) içerik ortada ve okunur genişlikte.
    func okunurGenislik() -> some View {
        frame(maxWidth: 720).frame(maxWidth: .infinity)
    }

    /// Kart ızgarası ve onunla hizalı satırlar.
    func izgaraGenisligi() -> some View {
        frame(maxWidth: 1080).frame(maxWidth: .infinity)
    }
}
