import SwiftUI

/// Admin ⋮ > Duyurular: bütün şubelerin etkin duyuruları.
struct AdminDuyurulariEkrani: View {
    var model: AdminModel

    var body: some View { AdminDuyurulari(model: model).altSayfa("Duyurular") }
}

/// Duyuru listesi, gönderme, düzenleme, pasifleştirme, silme ve okuyanlar. `subeId`: yalnız o şubeyi ilgilendirenler.
struct AdminDuyurulari: View {
    @ObservedObject var model: AdminModel
    var subeId: String?
    @State private var yeniAcik = false
    @State private var duzenlenen: Duyuru?
    @State private var okunmasi: Duyuru?
    @State private var pasiflesecek: Duyuru?
    @State private var silinecek: Duyuru?

    var body: some View {
        let liste = model.duyurular(subeId)
        VStack(spacing: 0) {
            if subeId == nil, let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            if liste.isEmpty {
                Group {
                    if model.duyurularYuklendi {
                        BosDurum(ikon: "megaphone", baslik: "Henüz duyuru yok", aciklama: "Göndermek için alttaki düğmeyi kullanın.")
                    } else if model.serit == nil {
                        ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                TimelineView(.periodic(from: .now, by: 60)) { t in
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            ForEach(liste) { d in
                                GidenDuyuruKarti(duyuru: d, hedef: d.hedefEtiketi(model.subeler), gonderen: d.gonderen, simdi: t.date,
                                                 okunma: model.yuklendi ? okunma(d) : nil, okuyanlar: { okunmasi = d }, duzenle: { duzenlenen = d },
                                                 pasiflestir: { pasiflesecek = d }, sil: { silinecek = d })
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .okunurGenislik()
                    }
                }
            }
            Button { yeniAcik = true } label: { Label("Yeni Duyuru Gönder", systemImage: "paperplane.fill") }
                .buttonStyle(DolguDugme())
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .okunurGenislik()
                .accessibilityIdentifier("new_announcement_button")
        }
        .sheet(isPresented: $yeniAcik) { AdminDuyuruFormu(model: model, subeId: subeId) }
        .sheet(item: $duzenlenen) { d in AdminDuyuruFormu(model: model, subeId: subeId, duzenlenen: d) }
        .sheet(item: $okunmasi) { d in OkunmaSayfasi(baslik: d.baslik, okunma: okunma(d)) }
        .alert("Duyuru pasifleştirilsin mi?", isPresented: Binding(get: { pasiflesecek != nil }, set: { if !$0 { pasiflesecek = nil } }), presenting: pasiflesecek) { d in
            Button("Vazgeç", role: .cancel) {}
            Button("Pasifleştir", role: .destructive) { Task { await model.duyuruPasif(d) } }
        } message: { d in Text("\"\(d.baslik)\" herkesin ekranından kalkar ve uygulamadan geri açılamaz.") }
        .alert("Duyuru silinsin mi?", isPresented: Binding(get: { silinecek != nil }, set: { if !$0 { silinecek = nil } }), presenting: silinecek) { d in
            Button("Vazgeç", role: .cancel) {}
            Button("Sil", role: .destructive) { Task { await model.duyuruSil(d) } }
        } message: { d in Text("\"\(d.baslik)\" ve okunma bilgisi kalıcı olarak silinir.") }
    }

    private func okunma(_ d: Duyuru) -> DuyuruOkunma { DuyuruOkunma(d, ekip: d.kitle(model.kullanicilar)) }
}

private struct AdminDuyuruFormu: View {
    @ObservedObject var model: AdminModel
    /// Doluysa hedef bu şube ya da bu şubedeki bir kişidir.
    var subeId: String?
    var duzenlenen: Duyuru?
    @State private var tur = 0
    @State private var hedefSube: String?
    @State private var hedefKisi: String?
    @State private var arama = ""
    @State private var baslik: String
    @State private var metin: String

    init(model: AdminModel, subeId: String?, duzenlenen: Duyuru? = nil) {
        self.model = model
        self.subeId = subeId
        self.duzenlenen = duzenlenen
        _baslik = State(wrappedValue: duzenlenen?.baslik ?? "")
        _metin = State(wrappedValue: duzenlenen?.metin ?? "")
    }

    private var hedef: DuyuruHedefi? {
        switch tur {
        case 0: return subeId.map(DuyuruHedefi.sube) ?? .herkes
        case 1: return hedefSube.map(DuyuruHedefi.sube)
        default: return hedefKisi.map(DuyuruHedefi.kisi)
        }
    }

    private var hedefMetni: String {
        switch hedef {
        case .herkes: return "Tüm Şubeler"
        case .sube(let id): return "Şube: \(model.sube(id)?.ad ?? "")"
        case .kisi(let id): return "Personel: \(model.kullanicilar.first { $0.id == id }?.gorunenAd ?? "")"
        case nil: return ""
        }
    }

    var body: some View {
        let yeni = duzenlenen == nil
        FormSayfasi(baslik: yeni ? "Yeni Duyuru Gönder" : "Duyuruyu Düzenle", onay: yeni ? "Duyuruyu Gönder" : "Kaydet", surerken: yeni ? "Gönderiliyor…" : "Kaydediliyor…",
                    kimlik: "announcement_submit", denetim: denetle,
                    soru: yeni ? ("Duyuru Gönderilsin mi?", "Hedef: \(hedefMetni)\n\(YeniDuyuru.kirp(baslik))", "Onayla ve Gönder") : nil,
                    islem: gonder) {
            VStack(alignment: .leading, spacing: 14) {
                if yeni { hedefSecimi } else { Text("Kimin okuduğu bilgisi sıfırlanmaz.").yazi(.bodySmall, Renk.metinIkincil) }
                DuyuruMetinAlanlari(baslik: $baslik, metin: $metin)
            }
        }
    }

    private func denetle() -> String? {
        if duzenlenen == nil, hedef == nil { return tur == 1 ? "Lütfen bir şube seçin" : "Lütfen bir personel seçin" }
        return YeniDuyuru.hata(baslik: baslik, metin: metin)
    }

    private func gonder() async -> String? {
        if let d = duzenlenen { return await model.duyuruDuzenle(d, baslik: baslik, metin: metin) }
        guard let hedef else { return denetle() }
        return await model.duyuruGonder(hedef, baslik: baslik, metin: metin)
    }

    @ViewBuilder private var hedefSecimi: some View {
        Picker("Hedef", selection: $tur) {
            Text(subeId == nil ? "Tüm Şubeler" : "Bu Şube").tag(0)
            if subeId == nil { Text("Şube").tag(1) }
            Text("Kişi").tag(2)
        }
        .pickerStyle(.segmented)
        if tur == 1 {
            TekSecimListesi(secenekler: model.subeler.map { ($0.id, $0.ad, $0.aktif ? "" : "Pasif") }, secili: $hedefSube)
        } else if tur == 2 {
            let kisiler = model.kullanicilar.filter { $0.rol != nil && $0.rol != .admin && $0.aktif && (subeId == nil || $0.subeId == subeId) }
            if kisiler.count > 8 { AramaAlani(metin: $arama, ipucu: "Ad veya kullanıcı adı ara", kimlik: "target_search") }
            if kisiler.isEmpty { Text("Bu kapsamda kayıtlı personel bulunamadı.").yazi(.bodyMedium) }
            TekSecimListesi(secenekler: KullaniciArama.suz(kisiler, arama).map { k in
                (k.id, k.gorunenAd, subeId == nil ? "\(k.rolEtiketi) · \(model.sube(k.subeId)?.ad ?? "Şubesiz")" : k.rolEtiketi)
            }, secili: $hedefKisi)
        }
    }
}
