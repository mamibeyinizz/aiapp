import SwiftUI

/// Admin'in kök ekrandan açtığı sayfalar.
enum AdminHedefi: Hashable {
    case sube(String)
    case duyurular
    case ayarlar
    case konum(String)
    case kisi(EkipUyesi, EkipModel)
}

/// Android `AdminMainScreen`: şube listesi; bir şubeye girince kullanıcılar, personel, duyurular ve ayarlar.
struct AdminAnaEkran: View {
    private let profil: Profil
    private let arkaUc: ArkaUc
    private let cihaz: Cihaz
    @StateObject private var model: AdminModel
    @State private var yol: [AdminHedefi] = []
    @State private var eklemeAcik = false
    @Environment(\.scenePhase) private var faz

    init(profil: Profil, arkaUc: ArkaUc, cihaz: Cihaz) {
        self.profil = profil
        self.arkaUc = arkaUc
        self.cihaz = cihaz
        _model = StateObject(wrappedValue: AdminModel(arkaUc: arkaUc, profil: profil))
    }

    var body: some View {
        NavigationStack(path: $yol) {
            liste
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Renk.zemin.ignoresSafeArea())
                .solBaslik("Şubeler")
                .navigationDestination(for: AdminHedefi.self, destination: hedef)
                .toolbar {
                    ToolbarItem(placement: .navigationBarTrailing) {
                        HesapMenusu {
                            Button { yol.append(.duyurular) } label: { Label("Duyurular", systemImage: "megaphone") }
                            Button { yol.append(.ayarlar) } label: { Label("Ayarlar", systemImage: "speaker.wave.2") }
                        }
                    }
                }
        }
        .bildirim($model.bildirim)  // tek yerde: alt sayfalarda da görünür
        .sheet(isPresented: $eklemeAcik) { SubeFormuSayfasi(model: model) }
        .onAppear(perform: model.baslat)
        .onDisappear {
            model.durdur()
            cihaz.uyarilar.hepsiniDurdur()
        }
        .onChange(of: faz) { yeni in
            if yeni == .active { model.baslat() }
            if yeni == .background { cihaz.uyarilar.hepsiniDurdur() }
        }
    }

    private var liste: some View {
        VStack(spacing: 0) {
            if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            if !model.yuklendi {
                Spacer()
                if model.serit == nil { ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor") }
                Spacer()
            } else if model.subeler.isEmpty {
                Spacer()
                BosDurum(ikon: "building.2", baslik: "Henüz şube eklenmemiş", aciklama: "Sağ alttaki + düğmesiyle ilk şubeyi ekleyin.")
                Spacer()
            } else {
                ScrollView {
                    KartIzgarasi {
                        ForEach(model.subeler) { s in
                            Button { yol.append(.sube(s.id)) } label: { SubeKarti(sube: s, kullanici: model.kullanicilar(s.id).count) }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("branch_card_\(s.id)")
                        }
                    }
                    .padding(.top, 12)
                    .padding(.bottom, 72)  // + düğmesi son kartın üstünü kapatmasın
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .overlay(alignment: .bottomTrailing) { ArtiDugmesi(etiket: "Şube ekle", kimlik: "add_branch_fab") { eklemeAcik = true } }
    }

    @ViewBuilder private func hedef(_ h: AdminHedefi) -> some View {
        switch h {
        case .sube(let id): SubeDetayiEkrani(model: model, subeId: id, git: { yol.append($0) }, silindi: { yol = [] })
        case .duyurular: AdminDuyurulariEkrani(model: model)
        case .ayarlar: AyarlarEkrani(uyarilar: cihaz.uyarilar)
        case .konum(let id): SubeKonumuEkrani(arkaUc: arkaUc, konum: cihaz.konum, profil: profil.subesinde(id))
        case .kisi(let u, let ekip): KisiDetayiEkrani(uye: u, ekip: ekip)
        }
    }
}

private struct SubeKarti: View {
    var sube: SubeKaydi
    var kullanici: Int

    var body: some View {
        HStack(spacing: 12) {
            SatirIkonu(ad: "building.2.fill", renk: sube.aktif ? Renk.altinAcik : Renk.metinIkincil)
            VStack(alignment: .leading, spacing: 6) {
                Text(sube.ad).yazi(.titleMedium)
                Text(sube.kartAltYazisi(personel: kullanici)).yazi(.bodySmall, Renk.metinIkincil)
                Cip(metin: sube.aktif ? "Aktif" : "Pasif", renk: sube.aktif ? Renk.yesilMetin : Renk.metinIkincil)
                Cip(metin: sube.konumEtiketi, renk: sube.konumEksik ? Renk.kehribar : Renk.metinIkincil)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
        }
        .padding(14)
        .contentShape(Rectangle())
        .kart()
        .accessibilityElement(children: .combine)
    }
}

/// Yeni şube ve düzenleme aynı form.
struct SubeFormuSayfasi: View {
    var model: AdminModel
    var duzenlenen: SubeKaydi?
    @State private var ad: String
    @State private var slug: String

    init(model: AdminModel, duzenlenen: SubeKaydi? = nil) {
        self.model = model
        self.duzenlenen = duzenlenen
        _ad = State(wrappedValue: duzenlenen?.bilgi.ad ?? "")
        _slug = State(wrappedValue: duzenlenen?.slug ?? "")
    }

    var body: some View {
        let yeni = SubeFormu.slug(slug)
        FormSayfasi(baslik: duzenlenen == nil ? "Yeni Şube Oluştur" : "Şube Bilgilerini Düzenle", onay: duzenlenen == nil ? "Oluştur" : "Kaydet",
                    surerken: duzenlenen == nil ? "Oluşturuluyor…" : "Kaydediliyor…", kimlik: "branch_submit", denetim: { SubeFormu.bosHatasi(ad: ad, slug: slug) }) {
            if let s = duzenlenen { return await model.subeDuzenle(s, ad: ad, slug: slug) }
            return await model.subeEkle(ad: ad, slug: slug)
        } icerik: {
            VStack(alignment: .leading, spacing: 14) {
                FormAlani(baslik: "Şube Adı", metin: $ad, kimlik: "branch_name_input")
                FormAlani(baslik: "Slug", metin: $slug, kimlik: "branch_slug_input", ipucu: yeni.isEmpty || yeni == slug ? "Web adresinde kullanılır; başka şubede olmamalı." : "Kaydedilecek slug: \(yeni)", ham: true)
                if duzenlenen == nil {
                    Text("Konum kontrolü açık başlar, ama şube konumunu siz girene kadar vardiyalarda konum doğrulanmaz.").yazi(.bodySmall, Renk.metinIkincil)
                } else if yeni != duzenlenen?.slug {
                    Text("Slug değişirse bu slug'ı kullanan QR menü adresleri de güncellenmelidir.").yazi(.bodySmall, Renk.kehribar)
                }
            }
        }
    }
}
