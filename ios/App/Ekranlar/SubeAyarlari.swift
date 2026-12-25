import SwiftUI

/// Şube detayının "Şube" bölümü: bilgi, konum, API anahtarı, durum, Tehlikeli Bölge.
struct SubeAyarlari: View {
    @ObservedObject var model: AdminModel
    var sube: SubeKaydi
    var konumuAc: () -> Void
    var sil: () -> Void
    @State private var duzenleniyor = false
    @State private var pasifSoruluyor = false
    @State private var yenilemeSoruluyor = false
    @State private var anahtarGorunur = false
    @Environment(\.scenePhase) private var faz

    private var mesgul: Bool { model.islemde.contains(sube.id) }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                bilgi
                konum
                anahtar
                durum
                tehlikeli
            }
            .padding(16)
            .okunurGenislik()
        }
        .sheet(isPresented: $duzenleniyor) { SubeFormuSayfasi(model: model, duzenlenen: sube) }
        .alert("Şube pasife alınsın mı?", isPresented: $pasifSoruluyor) {
            Button("Vazgeç", role: .cancel) {}
            Button("Pasife Al", role: .destructive) { Task { await model.subeAktif(sube, false) } }
        } message: { Text("\(sube.ad) pasif olarak işaretlenir. Personelin uygulaması kapanmaz; gerekirse kullanıcıları ayrıca pasife alın. QR menü çağrılarının durması site sürümüne bağlıdır.") }
        .alert("API Anahtarını Yenile?", isPresented: $yenilemeSoruluyor) {
            Button("Vazgeç", role: .cancel) {}
            Button("Yenile", role: .destructive) {
                anahtarGorunur = false
                Task { await model.anahtarYenile(sube) }
            }
        } message: {
            Text("Eski anahtar şube kaydından silinir ve geri getirilemez. Bu anahtarı kullanan QR menü ve sunucu entegrasyonlarını yeni anahtarla güncellemeniz gerekir.")
        }
        // Uygulama değiştiricideki küçük resme anahtar girmesin.
        .onChange(of: faz) { if $0 != .active { anahtarGorunur = false } }
        .onDisappear { anahtarGorunur = false }
    }

    private func bolum<I: View>(_ baslik: String, _ renk: Color = Renk.altinAcik, kenar: Color = Renk.kenar, @ViewBuilder _ icerik: () -> I) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(baslik).yazi(.labelLarge, renk).accessibilityAddTraits(.isHeader)
            icerik()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kenar: kenar)
    }

    private func anahtarSatiri(_ metin: String, _ acik: Bool, _ kimlik: String, _ degistir: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { acik }, set: degistir)) { Text(metin).yazi(.bodyLarge) }
            .tint(Renk.altin)
            .frame(minHeight: 44)
            .disabled(mesgul)
            .accessibilityIdentifier(kimlik)
    }

    private var bilgi: some View {
        bolum("Şube Bilgisi") {
            BilgiSatiri(ad: "Ad:", deger: sube.ad, kimlik: "branch_name")
            BilgiSatiri(ad: "Slug:", deger: sube.slug.isEmpty ? "Yok" : sube.slug, kimlik: "branch_slug")
            if let k = sube.bilgi.isletmeKodu, !k.isEmpty { BilgiSatiri(ad: "İşletme kodu:", deger: k) }
            Button("Düzenle") { duzenleniyor = true }
                .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
                .disabled(mesgul)
                .accessibilityLabel("Şube bilgisini düzenle")
                .accessibilityIdentifier("edit_branch")
        }
    }

    private var konum: some View {
        bolum("Konum Doğrulama & GPS") {
            anahtarSatiri("GPS Kısıtı", sube.bilgi.konumKontrolu, "location_check") { y in Task { await model.konumKontrolu(sube, y) } }
            Text(sube.bilgi.konumKontrolu ? "Vardiya açılışında mesafe kontrol edilir." : "Mesafe kontrolü devre dışı.").yazi(.bodySmall, Renk.metinIkincil)
            if sube.konumEksik {
                Text("Şube konumu girilmemiş: siz girene kadar vardiyalarda konum doğrulanmaz.").yazi(.bodyMedium, Renk.kehribar).accessibilityIdentifier("location_missing")
            }
            BilgiSatiri(ad: "Konum:", deger: sube.bilgi.konum.map(KonumGirisi.metin) ?? "Girilmemiş", kimlik: "branch_location")
            if !sube.bilgi.adres.isEmpty { BilgiSatiri(ad: "Adres:", deger: sube.bilgi.adres) }
            if sube.bilgi.konum != nil { BilgiSatiri(ad: "İzin yarıçapı:", deger: "\(Int(sube.bilgi.yaricap)) m") }
            Button(sube.bilgi.konum == nil ? "Konum Gir" : "Konumu Değiştir", action: konumuAc)
                .buttonStyle(CerceveDugme(renk: Renk.altinAcik, kenar: Renk.altin.opacity(0.5)))
                .accessibilityIdentifier("open_location")
        }
    }

    private var anahtar: some View {
        bolum("API Anahtarı") {
            Text("QR menü entegrasyonu ve sunucu iletişimi için kullanılan gizli güvenlik anahtarı.").yazi(.bodySmall, Renk.metinIkincil)
            if sube.anahtar.bos {
                Text("Bu şubede API anahtarı yok.").yazi(.bodyMedium, Renk.kehribar)
            } else {
                // Erişilebilirlik etiketi hiçbir durumda anahtarı içermez.
                Text(anahtarGorunur ? sube.anahtar.deger : String(repeating: "•", count: 16)).yazi(.bodyLarge)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(anahtarGorunur ? "API anahtarı ekranda, okunmaz; Kopyala düğmesini kullanın" : "API anahtarı gizli")
                    .accessibilityIdentifier("api_key")
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { anahtarDugmeleri }
                    VStack(alignment: .leading, spacing: 8) { anahtarDugmeleri }
                }
            }
            Button("Yenile") { yenilemeSoruluyor = true }
                .buttonStyle(CerceveDugme())
                .disabled(mesgul)
                .accessibilityLabel("API anahtarını yenile")
                .accessibilityIdentifier("renew_api_key")
        }
    }

    @ViewBuilder private var anahtarDugmeleri: some View {
        Button(anahtarGorunur ? "Gizle" : "Göster") { anahtarGorunur.toggle() }
            .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
            .accessibilityLabel(anahtarGorunur ? "API anahtarını gizle" : "API anahtarını göster")
            .accessibilityIdentifier("toggle_api_key")
        Button("Kopyala") {
            Pano.gizliKopyala(sube.anahtar.deger)
            model.bildirim = "API anahtarı kopyalandı; \(Int(Pano.gizliSuresi)) saniye sonra panodan silinir."
        }
        .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
        .accessibilityLabel("API anahtarını kopyala")
        .accessibilityIdentifier("copy_api_key")
    }

    private var durum: some View {
        bolum("Şube Durumu") {
            anahtarSatiri(sube.aktif ? "Şube aktif" : "Şube pasif", sube.aktif, "branch_active") { y in
                if y { Task { await model.subeAktif(sube, true) } } else { pasifSoruluyor = true }
            }
            Text(sube.aktif ? "Şube kullanımda." : "Şube pasif işaretli; personelin uygulaması kapanmaz.").yazi(.bodySmall, Renk.metinIkincil)
        }
    }

    private var tehlikeli: some View {
        bolum("Tehlikeli Bölge", Renk.kirmiziMetin, kenar: Renk.kirmizi.opacity(0.45)) {
            Text("Şubeyi silmek geri alınamaz. Geçici kapanışta şubeyi pasife alın.").yazi(.bodySmall, Renk.metinIkincil)
            Button("Şubeyi Sil", action: sil)
                .buttonStyle(CerceveDugme())
                .disabled(mesgul)
                .accessibilityIdentifier("delete_branch")
        }
    }
}

/// Şubede kullanıcı varsa önce sayısını gösterir; sonra şube adını yazdırır.
struct SubeSilSayfasi: View {
    var model: AdminModel
    var sube: SubeKaydi
    var kullanici: Int
    var silindi: () -> Void
    @State private var devam = false
    @State private var yazilan = ""
    @Environment(\.dismiss) private var kapat

    var body: some View {
        if kullanici > 0, !devam {
            Pencere(baslik: "Şubede \(kullanici) kullanıcı var") {
                Text("Şube silinirse bu kullanıcıların kaydı silinmez, ama şube listeden kalktığı için uygulamadan bir daha düzenlenemez, pasife alınamaz ve silinemezler. Önce kullanıcıları silin ya da pasife alın.")
                    .yazi(.bodyMedium).accessibilityIdentifier("branch_users_warning")
                Button("Vazgeç") { kapat() }.buttonStyle(DolguDugme())
                Button("Yine de Devam Et") { devam = true }.buttonStyle(CerceveDugme()).accessibilityIdentifier("delete_branch_continue")
            }
        } else {
            FormSayfasi(baslik: "Şubeyi Sil", onay: "Şubeyi Sil", surerken: "Siliniyor…", kimlik: "delete_branch_confirm", yikici: true,
                        denetim: { SubeFormu.ayniAd(yazilan, sube.ad) ? nil : "Yazdığınız ad şube adıyla aynı değil." }) {
                let hata = await model.subeSil(sube, yazilanAd: yazilan)
                if hata == nil { silindi() }
                return hata
            } icerik: {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Yalnız şube kaydı ve API anahtarı silinir. Kullanıcılar, çağrılar, vardiyalar ve duyurular veritabanında kalır; kullanıcılar giriş yapmaya devam edebilir. Geri alınamaz.").yazi(.bodyMedium)
                    Text("Onaylamak için şube adını yazın: \(sube.ad)").yazi(.bodyMedium, Renk.kirmiziMetin)
                    FormAlani(baslik: "Şube adı", metin: $yazilan, kimlik: "delete_branch_name", ham: true)
                }
            }
        }
    }
}
