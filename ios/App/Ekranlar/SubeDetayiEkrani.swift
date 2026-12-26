import SwiftUI

/// Android `BranchDetailScreen`: Kullanıcılar, Personel, Duyurular, Şube.
struct SubeDetayiEkrani: View {
    @ObservedObject var model: AdminModel
    var subeId: String
    var git: (AdminHedefi) -> Void
    var silindi: () -> Void
    @StateObject private var ekip: EkipModel
    @State private var bolum = 0
    @State private var silinecek: SubeKaydi?
    @State private var silmeBitti = false

    init(model: AdminModel, subeId: String, git: @escaping (AdminHedefi) -> Void, silindi: @escaping () -> Void) {
        self.model = model
        self.subeId = subeId
        self.git = git
        self.silindi = silindi
        _ekip = StateObject(wrappedValue: EkipModel(arkaUc: model.arkaUc, profil: model.profil.subesinde(subeId)))
    }

    var body: some View {
        // `Group` değil: değiştiricileri dallara dağıtabilir; şube silinip dal değişince açık silme penceresi yeniden kurulmasın.
        ZStack {
            if let s = model.sube(subeId) {
                VStack(spacing: 0) {
                    Picker("Bölüm", selection: $bolum) {
                        Text("Kullanıcılar").tag(0)
                        Text("Personel").tag(1)
                        Text("Duyurular").tag(2)
                        Text("Şube").tag(3)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 16)
                    .padding(.top, 12)
                    .okunurGenislik()
                    if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
                    switch bolum {
                    case 0: KullanicilarBolumu(model: model, ekip: ekip, subeId: subeId)
                    case 1: EkipEkrani(model: ekip) { git(.kisi($0, ekip)) }
                    case 2: AdminDuyurulari(model: model, subeId: subeId)
                    default: SubeAyarlari(model: model, sube: s, konumuAc: { git(.konum(subeId)) }, sil: { silinecek = s })
                    }
                }
            } else {
                BosDurum(ikon: "building.2", baslik: "Şube bulunamadı", aciklama: "Bu şube silinmiş olabilir.")
            }
        }
        .altSayfa(model.sube(subeId)?.ad ?? "Şube")
        // Pencere burada durur: şube silinince ayar bölümü ekrandan kalkar. Köke, pencere kapandıktan sonra dönülür.
        .sheet(item: $silinecek, onDismiss: { if silmeBitti { silindi() } }) { s in
            SubeSilSayfasi(model: model, sube: s, kullanici: model.kullanicilar(s.id).count) { silmeBitti = true }
        }
        .onAppear(perform: ekip.baslat)
        .onDisappear(perform: ekip.durdur)
    }
}

// MARK: Kullanıcılar

private struct KullanicilarBolumu: View {
    @ObservedObject var model: AdminModel
    @ObservedObject var ekip: EkipModel
    var subeId: String
    @State private var arama = ""
    @State private var suzgec = KullaniciSuzgeci.tumu
    @State private var seciyor = false
    @State private var secili: Set<String> = []
    @State private var eklemeAcik = false
    @State private var duzenlenen: Kullanici?
    @State private var pasiflesecek: Kullanici?
    @State private var silinecek: Kullanici?
    @State private var topluSoruluyor = false

    var body: some View {
        let hepsi = model.kullanicilar(subeId)
        let cipler = KullaniciSuzgeci.cipler(hepsi)
        // Seçili çip boşalıp kaybolduysa Tümü geçerlidir.
        let sira = cipler.firstIndex { $0.suzgec == suzgec } ?? 0
        let gorunen = KullaniciArama.suz(hepsi.filter(cipler[sira].suzgec.icerir), arama)
        let hedefler = TopluPasif.hedefler(hepsi, secili: secili, yapan: model.profil)
        VStack(spacing: 0) {
            if hepsi.isEmpty {
                Spacer()
                BosDurum(ikon: "person.2", baslik: "Bu şubede henüz kullanıcı yok", aciklama: "Eklemek için + düğmesine dokunun.")
                Spacer()
            } else {
                HStack(spacing: 8) {
                    AramaAlani(metin: $arama, ipucu: "Ad veya kullanıcı adı ara", kimlik: "user_search")
                    Button(seciyor ? "Vazgeç" : "Seç") { secimiBitir(!seciyor) }
                        .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
                        .disabled(model.topluSuruyor)
                        .accessibilityLabel(seciyor ? "Seçimden vazgeç" : "Toplu işlem için seç")
                        .accessibilityIdentifier("select_users")
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .izgaraGenisligi()
                SuzgecSatiri(secenekler: cipler.map(\.etiket), secili: Binding(get: { sira }, set: { suzgec = cipler[$0].suzgec }), kimlik: "user_filter")
                    .izgaraGenisligi()
                if gorunen.isEmpty {
                    BosDurum(ikon: "magnifyingglass", baslik: arama.isEmpty ? "Bu filtreye uygun kullanıcı bulunamadı" : "\"\(arama)\" ile eşleşen kullanıcı yok")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView {
                        KartIzgarasi {
                            ForEach(gorunen) { k in kart(k) }
                        }
                        .padding(.bottom, 72)  // + düğmesi son kartın üstünü kapatmasın
                    }
                }
                if seciyor { secimCubugu(gorunen, hedefler.count) }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .overlay(alignment: .bottomTrailing) {
            if !seciyor { ArtiDugmesi(etiket: "Kullanıcı ekle", kimlik: "add_user_fab") { eklemeAcik = true } }
        }
        .sheet(isPresented: $eklemeAcik) { KullaniciEkleSayfasi(model: model, ekip: ekip) }
        .sheet(item: $duzenlenen) { k in KullaniciDuzenleSayfasi(model: model, kullanici: k, vardiyada: ekip.acikVardiyalar[k.id] != nil) }
        .alert("Kullanıcı pasife alınsın mı?", isPresented: Binding(get: { pasiflesecek != nil }, set: { if !$0 { pasiflesecek = nil } }), presenting: pasiflesecek) { k in
            Button("Vazgeç", role: .cancel) {}
            Button("Pasife Al", role: .destructive) { Task { await model.kullaniciAktif(k, false) } }
        } message: { k in Text("\(k.gorunenAd) çağrı, vardiya ve duyurulara erişemez. İstediğiniz zaman tekrar aktif yapabilirsiniz.") }
        .alert("Kullanıcıyı Sil", isPresented: Binding(get: { silinecek != nil }, set: { if !$0 { silinecek = nil } }), presenting: silinecek) { k in
            Button("Vazgeç", role: .cancel) {}
            Button("Evet, Sil", role: .destructive) { Task { await model.kullaniciSil(k) } }
        } message: { k in
            Text("\(k.gorunenAd) kaydı silinir ve geri alınamaz. Aynı kullanıcı adı tekrar kullanılamayabilir; geçici ayrılıklarda pasife alın.")
        }
        .alert("Toplu pasife alma", isPresented: $topluSoruluyor) {
            Button("Vazgeç", role: .cancel) {}
            Button("Pasife Al", role: .destructive) {
                Task {
                    await model.topluPasif(secili, subeId: subeId)
                    secimiBitir(false)
                }
            }
        } message: { Text(TopluPasif.soru(hedefler.count)) }
    }

    private func secimiBitir(_ yeni: Bool) {
        seciyor = yeni
        secili = []
    }

    private func secilebilir(_ k: Kullanici) -> Bool { k.aktif && k.degistirebilir(model.profil) }

    private func secimCubugu(_ gorunen: [Kullanici], _ n: Int) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 8) { secimDugmeleri(gorunen, n) }
            VStack(spacing: 8) { secimDugmeleri(gorunen, n) }
        }
        .padding(12)
        .frame(maxWidth: .infinity)
        .background(Renk.yuzey)
    }

    @ViewBuilder private func secimDugmeleri(_ gorunen: [Kullanici], _ n: Int) -> some View {
        Button("Görünenleri seç") { secili.formUnion(gorunen.filter(secilebilir).map(\.id)) }
            .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
            .disabled(model.topluSuruyor)
            .accessibilityIdentifier("select_visible")
        Button(model.topluSuruyor ? "Pasife alınıyor…" : "Pasife Al (\(n))") { topluSoruluyor = true }
            .buttonStyle(DolguDugme(zemin: Renk.kirmizi, metin: Renk.metin))
            .disabled(n == 0 || model.topluSuruyor)
            .accessibilityIdentifier("bulk_deactivate")
    }

    @ViewBuilder private func kart(_ k: Kullanici) -> some View {
        if seciyor {
            let isaretli = secili.contains(k.id)
            Button { if isaretli { secili.remove(k.id) } else { secili.insert(k.id) } } label: {
                HStack(spacing: 12) {
                    Image(systemName: isaretli ? "checkmark.circle.fill" : "circle").font(.system(size: 22))
                        .foregroundColor(isaretli ? Renk.altinAcik : Renk.metinIkincil).frame(width: SatirIkonu.boyut, height: SatirIkonu.boyut).accessibilityHidden(true)
                    bilgiler(k)
                }
                .padding(12)
                .contentShape(Rectangle())
                .kart(kose: 12)
            }
            .buttonStyle(.plain)
            .disabled(!secilebilir(k) || model.topluSuruyor)
            .opacity(secilebilir(k) ? 1 : 0.5)
            .accessibilityAddTraits(isaretli ? .isSelected : [])
            .accessibilityIdentifier("select_user_\(k.id)")
        } else {
            HStack(spacing: 12) {
                SatirIkonu(ad: k.rol == .mudur ? "person.badge.key.fill" : "person.fill", renk: k.aktif ? Renk.metin : Renk.metinIkincil)
                bilgiler(k).accessibilityElement(children: .combine).accessibilityIdentifier("user_\(k.id)")
                if model.islemde.contains(k.id) {
                    ProgressView().tint(Renk.altin).frame(width: 44, height: 44)
                } else if k.degistirebilir(model.profil) {
                    menu(k)
                }
            }
            .padding(12)
            .kart(kose: 12)
        }
    }

    private func bilgiler(_ k: Kullanici) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(k.gorunenAd).yazi(.titleMedium)
            Text(k.altYazi).yazi(.bodySmall, Renk.metinIkincil)
            if !k.aktif { Cip(metin: "Pasif", renk: Renk.kirmiziMetin) }
        }
        .multilineTextAlignment(.leading)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func menu(_ k: Kullanici) -> some View {
        Menu {
            Button { duzenlenen = k } label: { Label("Düzenle", systemImage: "pencil") }
            if k.aktif {
                Button { pasiflesecek = k } label: { Label("Pasife Al", systemImage: "pause.circle") }
            } else {
                Button { Task { await model.kullaniciAktif(k, true) } } label: { Label("Aktif Yap", systemImage: "play.circle") }
            }
            Button(role: .destructive) { silinecek = k } label: { Label("Sil", systemImage: "trash") }
        } label: {
            Image(systemName: "ellipsis").foregroundColor(Renk.metin).frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .accessibilityLabel("\(k.gorunenAd), işlemler")
        .accessibilityIdentifier("user_menu_\(k.id)")
    }
}

struct AramaAlani: View {
    @Binding var metin: String
    var ipucu: String
    var kimlik: String

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
            TextField("", text: $metin, prompt: Text(ipucu).foregroundColor(Renk.metinIkincil))
                .yazi(.bodyLarge)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled(true)
                .frame(minHeight: 48)
                .accessibilityLabel(ipucu)
                .accessibilityIdentifier(kimlik)
            if !metin.isEmpty {
                Button { metin = "" } label: { Image(systemName: "xmark.circle.fill").foregroundColor(Renk.metinIkincil).frame(width: 44, height: 44).contentShape(Rectangle()) }
                    .accessibilityLabel("Aramayı temizle")
            }
        }
        .padding(.leading, 14)
        .padding(.trailing, metin.isEmpty ? 14 : 0)
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Renk.kenar))
    }
}

private struct RolSecimi: View {
    @Binding var rol: Rol?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Rol").yazi(.bodyMedium, Renk.metinIkincil)
            Picker("Rol", selection: $rol) {
                Text(Rol.garson.etiket).tag(Rol?.some(.garson))
                Text(Rol.mudur.etiket).tag(Rol?.some(.mudur))
            }
            .pickerStyle(.segmented)
            .accessibilityIdentifier("user_role")
        }
    }
}

/// Müdürün garson eklemesiyle aynı WordPress yolu; şube açık olan şubedir.
private struct KullaniciEkleSayfasi: View {
    var model: AdminModel
    var ekip: EkipModel
    @State private var ad = ""
    @State private var kullaniciAdi = ""
    @State private var sifre = ""
    @State private var rol: Rol? = .garson

    var body: some View {
        FormSayfasi(baslik: "Yeni Kullanıcı Ekle", onay: "Oluştur", surerken: "Oluşturuluyor…", kimlik: "create_user_button") {
            let hata = await ekip.garsonEkle(ad: ad, kullaniciAdi: kullaniciAdi, sifre: sifre, rol: rol ?? .garson)
            // Personel bölümü kapalıyken bildirim kök ekrandan gösterilir.
            if hata == nil { (model.bildirim, ekip.bildirim) = (ekip.bildirim, nil) }
            return hata
        } icerik: {
            VStack(alignment: .leading, spacing: 14) {
                RolSecimi(rol: $rol)
                FormAlani(baslik: "Ad Soyad", metin: $ad, kimlik: "user_name_input")
                FormAlani(baslik: "Kullanıcı Adı", metin: $kullaniciAdi, kimlik: "user_username_input", ipucu: PersonelEkleme.kullaniciAdiIpucu, klavye: .asciiCapable, ham: true)
                FormAlani(baslik: "Şifre", metin: $sifre, kimlik: "user_password_input", ipucu: "En az 6 karakter.", gizli: true, ham: true)
            }
        }
    }
}

private struct KullaniciDuzenleSayfasi: View {
    var model: AdminModel
    var kullanici: Kullanici
    var vardiyada: Bool
    @State private var ad: String
    @State private var rol: Rol?

    init(model: AdminModel, kullanici: Kullanici, vardiyada: Bool) {
        self.model = model
        self.kullanici = kullanici
        self.vardiyada = vardiyada
        _ad = State(wrappedValue: kullanici.ad)
        _rol = State(wrappedValue: kullanici.rol)
    }

    var body: some View {
        FormSayfasi(baslik: "Kullanıcıyı Düzenle", onay: "Kaydet", surerken: "Kaydediliyor…", kimlik: "edit_user_submit",
                    denetim: { SubeFormu.kirp(ad).isEmpty ? "Ad Soyad alanı boş bırakılamaz." : nil }) {
            await model.kullaniciDuzenle(kullanici, ad: ad, rol: rol)
        } icerik: {
            VStack(alignment: .leading, spacing: 14) {
                FormAlani(baslik: "Ad Soyad", metin: $ad, kimlik: "edit_name_input")
                RolSecimi(rol: $rol)
                if kullanici.rol != .garson, kullanici.rol != .mudur {
                    Text("Mevcut rol: \(kullanici.rolEtiketi). Seçim yapmazsanız değişmez.").yazi(.bodySmall, Renk.metinIkincil)
                }
                if rol != kullanici.rol, vardiyada { Text("Vardiyası açık; rol değişikliği vardiyayı kapatmaz.").yazi(.bodySmall, Renk.kehribar) }
            }
        }
    }
}
