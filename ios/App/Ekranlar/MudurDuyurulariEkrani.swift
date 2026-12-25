import SwiftUI

/// Müdür duyuruları (Android `ManagerAnnouncementsScreen`): yönetimden gelenler ve kendi gönderdikleri.
/// Düzenleme ve pasifleştirme Android'de yok; `firestore.rules` gönderene yalnız başlık, metin ve aktifliği açar.
struct MudurDuyurulariEkrani: View {
    @ObservedObject var gelen: DuyurularModel
    @ObservedObject var giden: GonderilenlerModel
    @ObservedObject var ekip: EkipModel
    @State private var sekme = 0
    @State private var yeniAcik = false
    @State private var duzenlenen: Duyuru?
    @State private var okunmasi: Duyuru?
    @State private var pasiflesecek: Duyuru?

    var body: some View {
        let n = gelen.okunmamisYonetim
        VStack(spacing: 0) {
            Picker("Duyurular", selection: $sekme) {
                Text(n > 0 ? "Yönetim · \(Duyuru.rozet(n))" : "Yönetim").tag(0)
                Text("Gönderilenler (\(giden.duyurular.count))").tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .okunurGenislik()
            if sekme == 0 {
                DuyuruListesi(model: gelen, duyurular: gelen.yonetimden, bosAciklama: "Yönetimden gelen duyurular burada görünür.")
            } else {
                gonderilenler
            }
            Button { yeniAcik = true } label: { Label("Yeni Duyuru Gönder", systemImage: "paperplane.fill") }
                .buttonStyle(DolguDugme())
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .okunurGenislik()
                .accessibilityHint("Şubenizdeki personellere anlık bildirim")
                .accessibilityIdentifier("new_announcement_button")
        }
        .altSayfa("Duyurular")
        .bildirim($giden.bildirim)
        .sheet(isPresented: $yeniAcik) {
            DuyuruFormu(ekip: ekip) { h, b, m in
                let hata = await giden.gonder(hedef: h, baslik: b, metin: m)
                if hata == nil { sekme = 1 }
                return hata
            }
        }
        .sheet(item: $duzenlenen) { d in DuyuruFormu(ekip: ekip, duzenlenen: d) { _, b, m in await giden.duzenle(d, baslik: b, metin: m) } }
        .sheet(item: $okunmasi) { d in OkunmaSayfasi(baslik: d.baslik, okunma: DuyuruOkunma(d, ekip: ekip.uyeler)) }
        .alert("Duyuru pasifleştirilsin mi?", isPresented: Binding(get: { pasiflesecek != nil }, set: { if !$0 { pasiflesecek = nil } }), presenting: pasiflesecek) { d in
            Button("Vazgeç", role: .cancel) {}
            Button("Pasifleştir", role: .destructive) { Task { await giden.pasiflestir(d) } }
        } message: { d in Text("\"\(d.baslik)\" personelin ekranından kalkar ve geri alınamaz.") }
    }

    @ViewBuilder private var gonderilenler: some View {
        if let h = giden.serit { HataSeridi(hata: h, tekrarDene: giden.tekrarDene) }
        if !giden.duyurular.isEmpty {
            TimelineView(.periodic(from: .now, by: 60)) { t in
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(giden.duyurular) { d in
                            GidenDuyuruKarti(duyuru: d, hedef: d.hedefTipi == "user" ? "Personel: \(d.hedefAd.isEmpty ? "Seçili personel" : d.hedefAd)" : "Tüm Personelim",
                                             simdi: t.date, okunma: ekip.yuklendi ? DuyuruOkunma(d, ekip: ekip.uyeler) : nil,
                                             okuyanlar: { okunmasi = d }, duzenle: { duzenlenen = d }, pasiflestir: { pasiflesecek = d })
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .okunurGenislik()
                }
            }
        } else {
            Group {
                if giden.yuklendi {
                    BosDurum(ikon: "paperplane", baslik: "Henüz duyuru yok", aciklama: "Personelinize duyuru göndermek için alttaki butonu kullanın.")
                } else if giden.serit == nil {
                    ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

/// Gönderilmiş duyuru; admin ekranı da bunu kullanır (`gonderen` ve `sil` yalnız orada).
struct GidenDuyuruKarti: View {
    var duyuru: Duyuru
    var hedef: String
    var gonderen: String?
    var simdi: Date
    var okunma: DuyuruOkunma?
    var okuyanlar: () -> Void
    var duzenle: () -> Void
    var pasiflestir: () -> Void
    var sil: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            VStack(alignment: .leading, spacing: 6) {
                Cip(metin: hedef)
                Text(duyuru.baslik).yazi(.titleMedium)
                Text(duyuru.metin).yazi(.bodyMedium, Renk.metin.opacity(0.9))
                Text([gonderen, duyuru.olusturma.map { GoreliZaman.metin($0, simdi: simdi) }].compactMap { $0 }.joined(separator: " · ")).yazi(.bodySmall, Renk.metinIkincil)
            }
            .accessibilityElement(children: .combine)
            Button(action: okuyanlar) {
                HStack(spacing: 6) {
                    Image(systemName: "eye").accessibilityHidden(true)
                    Text(okunma?.etiket ?? "…").yazi(.labelLarge, Renk.altinAcik)
                    Image(systemName: "chevron.right").font(.system(size: 12, weight: .semibold)).accessibilityHidden(true)
                }
                .foregroundColor(Renk.altinAcik)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .disabled(okunma == nil)
            .accessibilityHint("Kimlerin okuduğunu gösterir")
            .accessibilityIdentifier("announcement_reads_\(duyuru.id)")
            // Büyük yazıda yan yana sığmayan düğmeler alt alta iner.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { dugmeler }
                VStack(alignment: .leading, spacing: 8) { dugmeler }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kose: 12)
    }

    @ViewBuilder private var dugmeler: some View {
        Button("Düzenle", action: duzenle).buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
            .accessibilityLabel("Düzenle, \(duyuru.baslik)")
            .accessibilityIdentifier("edit_announcement_\(duyuru.id)")
        Button("Pasifleştir", action: pasiflestir).buttonStyle(CerceveDugme())
            .accessibilityLabel("Pasifleştir, \(duyuru.baslik)")
            .accessibilityIdentifier("deactivate_announcement_\(duyuru.id)")
        if let sil {
            Button("Sil", action: sil).buttonStyle(CerceveDugme())
                .accessibilityLabel("Sil, \(duyuru.baslik)")
                .accessibilityIdentifier("delete_announcement_\(duyuru.id)")
        }
    }
}

/// Yeni duyuru ve düzenleme aynı form; düzenlemede hedef değişmez.
private struct DuyuruFormu: View {
    @ObservedObject var ekip: EkipModel
    var duzenlenen: Duyuru?
    var kaydet: (EkipUyesi?, String, String) async -> String?
    @State private var kisiye = 0
    @State private var hedefId: String?
    @State private var baslik: String
    @State private var metin: String

    init(ekip: EkipModel, duzenlenen: Duyuru? = nil, kaydet: @escaping (EkipUyesi?, String, String) async -> String?) {
        self.ekip = ekip
        self.duzenlenen = duzenlenen
        self.kaydet = kaydet
        _baslik = State(wrappedValue: duzenlenen?.baslik ?? "")
        _metin = State(wrappedValue: duzenlenen?.metin ?? "")
    }

    private var hedef: EkipUyesi? { kisiye == 1 ? ekip.uyeler.first { $0.id == hedefId } : nil }

    var body: some View {
        let yeni = duzenlenen == nil
        FormSayfasi(baslik: yeni ? "Yeni Duyuru Gönder" : "Duyuruyu Düzenle", onay: yeni ? "Duyuruyu Gönder" : "Kaydet", surerken: yeni ? "Gönderiliyor…" : "Kaydediliyor…",
                    kimlik: "announcement_submit", denetim: denetle,
                    soru: yeni ? ("Duyuru Gönderilsin mi?", "Hedef: \(hedef.map { "Personel: \($0.gorunenAd)" } ?? "Tüm Personelim")\n\(YeniDuyuru.kirp(baslik))", "Onayla ve Gönder") : nil,
                    islem: { await kaydet(hedef, baslik, metin) }) {
            VStack(alignment: .leading, spacing: 14) {
                if yeni { hedefSecimi } else { Text("Kimin okuduğu bilgisi sıfırlanmaz.").yazi(.bodySmall, Renk.metinIkincil) }
                DuyuruMetinAlanlari(baslik: $baslik, metin: $metin)
            }
        }
    }

    private func denetle() -> String? {
        if kisiye == 1, hedef == nil { return "Lütfen bir personel seçin" }
        return YeniDuyuru.hata(baslik: baslik, metin: metin)
    }

    @ViewBuilder private var hedefSecimi: some View {
        Picker("Hedef", selection: $kisiye) {
            Text("Tüm Personelim").tag(0)
            Text("Belirli Personel").tag(1)
        }
        .pickerStyle(.segmented)
        if kisiye == 1 {
            Text("Personel Seçin:").yazi(.bodyMedium, Renk.metinIkincil)
            if ekip.uyeler.isEmpty {
                Text(ekip.yuklendi ? "Bu kapsamda kayıtlı personel bulunamadı." : "Personel listesi yükleniyor…").yazi(.bodyMedium)
            }
            TekSecimListesi(secenekler: ekip.uyeler.map { ($0.id, $0.gorunenAd, $0.rol.etiket) }, secili: $hedefId)
        }
    }
}

/// Duyuru başlığı ve metni; sınırı aşan harf yazılmaz.
struct DuyuruMetinAlanlari: View {
    @Binding var baslik: String
    @Binding var metin: String

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            alan("Duyuru Başlığı", $baslik, "announcement_title_input", YeniDuyuru.baslikSiniri, satir: 1)
            alan("Duyuru Mesajı", $metin, "announcement_message_input", YeniDuyuru.metinSiniri, satir: 4)
        }
    }

    private func alan(_ ad: String, _ deger: Binding<String>, _ kimlik: String, _ sinir: Int, satir: Int) -> some View {
        FormAlani(baslik: ad, metin: deger, kimlik: kimlik, ipucu: "\(deger.wrappedValue.count)/\(sinir)", satir: satir)
            .onChange(of: deger.wrappedValue) { y in if y.count > sinir { deger.wrappedValue = String(y.prefix(sinir)) } }
    }
}

/// Duyuru hedefi: kişi ya da şube.
struct TekSecimListesi: View {
    var secenekler: [(id: String, ad: String, alt: String)]
    @Binding var secili: String?

    var body: some View {
        VStack(spacing: 0) {
            ForEach(secenekler, id: \.id) { s in
                let bu = s.id == secili
                Button { secili = s.id } label: {
                    HStack(spacing: 10) {
                        Image(systemName: bu ? "largecircle.fill.circle" : "circle").foregroundColor(bu ? Renk.altinAcik : Renk.metinIkincil).accessibilityHidden(true)
                        Text(s.ad).yazi(.bodyLarge)
                        Text(s.alt).yazi(.bodySmall, Renk.metinIkincil)
                        Spacer(minLength: 0)
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(bu ? .isSelected : [])
                .accessibilityIdentifier("target_\(s.id)")
            }
        }
    }
}

struct OkunmaSayfasi: View {
    var baslik: String
    var okunma: DuyuruOkunma
    @Environment(\.dismiss) private var kapat

    var body: some View {
        Pencere(baslik: baslik) {
            bolum("Okudu (\(okunma.okudu.count))", okunma.okudu, bos: "Henüz kimse okumadı", Renk.yesilMetin)
            bolum("Okumadı (\(okunma.okumadi.count))", okunma.okumadi, bos: "Herkes okudu", Renk.kehribar)
            Button("Kapat") { kapat() }.buttonStyle(DolguDugme()).accessibilityIdentifier("reads_close")
        }
    }

    @ViewBuilder private func bolum(_ ad: String, _ kisiler: [DuyuruOkunma.Kisi], bos: String, _ renk: Color) -> some View {
        Text(ad).yazi(.labelLarge, renk).accessibilityAddTraits(.isHeader)
        if kisiler.isEmpty { Text(bos).yazi(.bodyMedium, Renk.metinIkincil) }
        ForEach(kisiler) { k in Text(k.ad).yazi(.bodyLarge) }
    }
}
