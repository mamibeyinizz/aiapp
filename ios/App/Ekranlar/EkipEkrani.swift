import SwiftUI

/// Müdür > Ekip (Android `TeamTab`): kim vardiyada, kim molada; garson ekle, sil, unutulan vardiyayı kapat.
/// Admin > şube > Personel aynı listeyi salt okunur gösterir.
struct EkipEkrani: View {
    @ObservedObject var model: EkipModel
    var kisiyiAc: (EkipUyesi) -> Void
    @State private var eklemeAcik = false
    @State private var silinecek: EkipUyesi?
    @State private var kapatilacak: Vardiya?

    var body: some View {
        VStack(spacing: 0) {
            if let h = model.serit { HataSeridi(hata: h, tekrarDene: model.tekrarDene) }
            if !model.yuklendi {
                Spacer()
                if model.serit == nil { ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor") }
                Spacer()
            } else if model.uyeler.isEmpty {
                Spacer()
                BosDurum(ikon: "person.2", baslik: "Henüz ekip üyesi yok", aciklama: model.saltOkunur ? "Kullanıcılar bölümünden ekleyin." : "Sağ alttaki + düğmesiyle ekleyin.")
                Spacer()
            } else {
                TimelineView(.periodic(from: .now, by: 30)) { t in
                    ScrollView {
                        KartIzgarasi {
                            ForEach(model.uyeler) { u in
                                EkipKarti(uye: u, vardiya: model.acikVardiyalar[u.id], simdi: t.date, siliniyor: model.islemde.contains(u.id),
                                          saltOkunur: model.saltOkunur, ac: { kisiyiAc(u) }, kapat: { kapatilacak = $0 }, sil: { silinecek = u })
                            }
                        }
                        .padding(.top, 12)
                        .padding(.bottom, model.saltOkunur ? 0 : 72)  // + düğmesi son kartın üstünü kapatmasın
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .overlay(alignment: .bottomTrailing) {
            if !model.saltOkunur { ArtiDugmesi(etiket: "Garson ekle", kimlik: "add_waiter_fab") { eklemeAcik = true } }
        }
        .bildirim($model.bildirim)
        .sheet(isPresented: $eklemeAcik) { GarsonEkleSayfasi(model: model) }
        .vardiyaKapatma($kapatilacak, model)
        .alert("Personeli Sil", isPresented: Binding(get: { silinecek != nil }, set: { if !$0 { silinecek = nil } }), presenting: silinecek) { u in
            Button("Vazgeç", role: .cancel) {}
            Button("Sil", role: .destructive) { Task { await model.sil(u) } }
        } message: { u in Text("\(u.gorunenAd) silinsin mi? Bu işlem geri alınamaz.") }
    }
}

private struct EkipKarti: View {
    var uye: EkipUyesi
    var vardiya: Vardiya?
    var simdi: Date
    var siliniyor: Bool
    var saltOkunur: Bool
    var ac: () -> Void
    var kapat: (Vardiya) -> Void
    var sil: () -> Void
    private static let ikonAraligi: CGFloat = 12

    var body: some View {
        let durum = Ekip.durum(vardiya)
        let unutuldu = UnutulmusVardiya.kapatilabilir(vardiya, simdi: simdi)
        let renk = durum == .molada || unutuldu ? Renk.kehribar : (durum == .vardiyada ? Renk.yesilMetin : Renk.metinIkincil)
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 4) {
                Button(action: ac) {
                    HStack(spacing: Self.ikonAraligi) {
                        SatirIkonu(ad: "person.fill", renk: renk)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(uye.gorunenAd).yazi(.titleMedium)
                            Text("\(uye.rol.etiket) · \(uye.hesapEtiketi)").yazi(.bodySmall, Renk.metinIkincil)
                            Cip(metin: Ekip.rozet(vardiya, simdi: simdi), renk: renk)
                            if vardiya?.konumDogrulanmadi == true { Cip(metin: Vardiya.konumEtiketi, renk: Renk.kehribar) }
                            if !uye.aktif { Cip(metin: "Hesap pasif", renk: Renk.kirmiziMetin) }
                        }
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(Renk.metinIkincil)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Ekip.erisimEtiketi(uye, vardiya, simdi: simdi))
                .accessibilityHint("Vardiya geçmişini açar")
                .accessibilityIdentifier("team_member_\(uye.id)")
                if !saltOkunur {
                    Button(action: sil) {
                        Group {
                            if siliniyor { ProgressView().tint(Renk.kirmiziMetin) } else { Image(systemName: "trash").foregroundColor(Renk.kirmiziMetin) }
                        }
                        .frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .disabled(siliniyor)
                    .accessibilityLabel("\(uye.gorunenAd), sil")
                    .accessibilityIdentifier("delete_member_\(uye.id)")
                }
            }
            if unutuldu, !saltOkunur, let v = vardiya {
                Button("Vardiyayı kapat") { kapat(v) }
                    .buttonStyle(CerceveDugme(renk: Renk.kehribar, kenar: Renk.kehribar.opacity(0.5)))
                    .padding(.leading, SatirIkonu.boyut + Self.ikonAraligi)  // isim sütunuyla hizalı
                    .accessibilityLabel("\(uye.gorunenAd), vardiyayı kapat")
                    .accessibilityIdentifier("close_shift_\(uye.id)")
            }
        }
        .padding(12)
        .kart(kose: 12)
    }
}

private struct GarsonEkleSayfasi: View {
    @ObservedObject var model: EkipModel
    @State private var ad = ""
    @State private var kullaniciAdi = ""
    @State private var sifre = ""

    var body: some View {
        FormSayfasi(baslik: "Yeni Garson Ekle", onay: "Oluştur", surerken: "Oluşturuluyor…", kimlik: "create_waiter_button") {
            await model.garsonEkle(ad: ad, kullaniciAdi: kullaniciAdi, sifre: sifre)
        } icerik: {
            VStack(spacing: 14) {
                FormAlani(baslik: "Garson Adı", metin: $ad, kimlik: "waiter_name_input")
                FormAlani(baslik: "Kullanıcı Adı", metin: $kullaniciAdi, kimlik: "waiter_username_input", ipucu: PersonelEkleme.kullaniciAdiIpucu, klavye: .asciiCapable, ham: true)
                FormAlani(baslik: "Şifre", metin: $sifre, kimlik: "waiter_password_input", ipucu: "En az 6 karakter.", gizli: true, ham: true)
            }
        }
    }
}

// MARK: Unutulan vardiya

extension View {
    /// Ekip kartı ve kişi detayı aynı pencereyi açar.
    func vardiyaKapatma(_ vardiya: Binding<Vardiya?>, _ model: EkipModel, kapandi: @escaping () async -> Void = {}) -> some View {
        sheet(item: vardiya) { v in VardiyaKapatSayfasi(vardiya: v, model: model, kapandi: kapandi) }
    }
}

private struct VardiyaKapatSayfasi: View {
    var vardiya: Vardiya
    var model: EkipModel
    var kapandi: () async -> Void
    @State private var bitis: Date
    private let acilis = Date()

    init(vardiya: Vardiya, model: EkipModel, kapandi: @escaping () async -> Void) {
        self.vardiya = vardiya
        self.model = model
        self.kapandi = kapandi
        _bitis = State(wrappedValue: UnutulmusVardiya.onerilenBitis(vardiya, simdi: Date()))
    }

    var body: some View {
        let bas = vardiya.baslangic ?? acilis
        FormSayfasi(baslik: "Vardiyayı kapat", onay: "Kapat", surerken: "Kapatılıyor…", kimlik: "close_shift_confirm") {
            let h = await model.vardiyayiKapat(vardiya, bitis: bitis)
            if h == nil { await kapandi() }
            return h
        } icerik: {
            VStack(alignment: .leading, spacing: 14) {
                Text("\(vardiya.garsonAd) · başlangıç \(TrTarih.metin(bas, "d MMM HH:mm"))").yazi(.bodyLarge)
                DatePicker(selection: $bitis, in: bas...max(bas, acilis), displayedComponents: [.date, .hourAndMinute]) { Text("Bitiş").yazi(.bodyLarge) }
                    .frame(minHeight: 48)
                    .accessibilityIdentifier("close_shift_picker")
                if let h = UnutulmusVardiya.hata(vardiya, bitis: bitis, simdi: acilis) {
                    Text(h).yazi(.bodyMedium, Renk.kirmiziMetin)
                } else {
                    Text("Vardiya süresi: \(VardiyaSeridi.kisaSure(bitis.timeIntervalSince(bas)))").yazi(.bodyMedium, Renk.metinIkincil)
                }
                if vardiya.molada { Text("Açık mola da aynı saatle kapanır.").yazi(.bodyMedium, Renk.metinIkincil) }
                Text("Kayıt \"düzeltildi\" olarak işaretlenir.").yazi(.bodySmall, Renk.metinIkincil)
            }
        }
    }
}

// MARK: Kişi detayı

/// Android `StaffDetail`: kişinin vardiyaları, molaları, brüt/mola/net toplamı.
struct KisiDetayiEkrani: View {
    var ekip: EkipModel
    @StateObject private var model: KisiModel
    @State private var kapatilacak: Vardiya?

    init(uye: EkipUyesi, ekip: EkipModel) {
        self.ekip = ekip
        _model = StateObject(wrappedValue: KisiModel(arkaUc: ekip.arkaUc, uye: uye, subeId: ekip.profil.subeId))
    }

    var body: some View {
        VStack(spacing: 0) {
            Text("\(model.uye.rol.etiket) — Vardiya Kayıtları").yazi(.bodyMedium, Renk.metinIkincil)
                .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 16).padding(.top, 8)
            DonemSecici(donem: model.donem, kimlik: "kisi_donem") { d in Task { await model.sec(d) } }
            if let h = model.hata {
                YuklenemediDurumu(hata: h, varsayilan: "Vardiya kayıtları yüklenemedi.", tekrarDene: model.yukle)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if !model.yuklendi {
                ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor").frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    VStack(spacing: 10) {
                        if model.kayitlar.isEmpty {
                            BosDurum(ikon: "calendar", baslik: "Seçili tarih aralığında çalışma kaydı bulunamadı.")
                        } else {
                            ozetKarti.padding(.horizontal, 16).frame(maxWidth: 1080)
                            KartIzgarasi {
                                ForEach(model.kayitlar) { k in KisiKaydiKarti(kayit: k, saltOkunur: ekip.saltOkunur) { kapatilacak = k.vardiya } }
                            }
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
                .refreshable { await model.yenile() }
            }
        }
        .altSayfa(model.uye.gorunenAd)
        .task { if !model.yuklendi { await model.yukle() } }
        .vardiyaKapatma($kapatilacak, ekip, kapandi: model.yenile)
    }

    private var ozetKarti: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Özet · \(model.donem.etiketler()[model.donem.sira])").yazi(.labelLarge, Renk.altinAcik).accessibilityAddTraits(.isHeader)
            if model.ozet.haric > 0 {
                Text("\(model.ozet.haric) kayıt (devam eden veya süresi hatalı) toplama dahil edilmedi.").yazi(.bodySmall, Renk.metinIkincil)
            }
            BilgiSatiri(ad: "Toplam Çalışma Süresi (Brüt):", deger: KisiOzeti.toplam(model.ozet.brut), kimlik: "ozet_brut")
            BilgiSatiri(ad: "Toplam Mola Süresi:", deger: KisiOzeti.toplam(model.ozet.mola), kimlik: "ozet_mola")
            BilgiSatiri(ad: "Net Çalışma Süresi:", deger: KisiOzeti.toplam(model.ozet.net), kimlik: "ozet_net", vurgu: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart()
    }
}

/// "Ad: değer" satırı; büyük yazıda alt alta iner.
struct BilgiSatiri: View {
    var ad: String
    var deger: String
    var kimlik = ""
    var vurgu = false

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack { etiket; Spacer(minLength: 12); degeri }
            VStack(alignment: .leading, spacing: 2) { etiket; degeri }.frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(ad) \(deger)")
        .accessibilityIdentifier(kimlik)
    }

    private var etiket: some View { Text(ad).yazi(.bodyMedium, Renk.metinIkincil) }
    private var degeri: some View { Text(deger).yazi(vurgu ? .labelLarge : .bodyMedium, vurgu ? Renk.altinAcik : Renk.metin) }
}

private struct KisiKaydiKarti: View {
    var kayit: KisiKaydi
    var saltOkunur: Bool
    var kapat: () -> Void

    var body: some View {
        let v = kayit.vardiya
        VStack(alignment: .leading, spacing: 6) {
            Text((v.baslangic ?? v.bitis).map { TrTarih.metin($0, "d MMMM yyyy, EEEE") } ?? "Tarih yok").yazi(.labelLarge, Renk.altinAcik)
            if v.duzeltildi { Cip(metin: "düzeltildi", renk: Renk.kehribar) }
            if v.konumDogrulanmadi { Cip(metin: Vardiya.konumEtiketi, renk: Renk.kehribar) }
            BilgiSatiri(ad: "Giriş:", deger: v.baslangic.map { TrTarih.metin($0, "d MMMM yyyy · HH:mm") } ?? "Kayıt yok")
            BilgiSatiri(ad: "Çıkış:", deger: kayit.cikisMetni)
            BilgiSatiri(ad: "Toplam:", deger: kayit.toplamMetni, vurgu: true)
            if !kayit.molalar.isEmpty {
                Text("Molalar:").yazi(.bodyMedium, Renk.metinIkincil)
                ForEach(kayit.molalar) { m in Text("• \(KisiKaydi.molaMetni(m))").yazi(.bodySmall) }
            }
            if !saltOkunur, UnutulmusVardiya.kapatilabilir(v, simdi: Date()) {
                Button("Vardiyayı kapat", action: kapat).buttonStyle(CerceveDugme(renk: Renk.kehribar, kenar: Renk.kehribar.opacity(0.5)))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart(kose: 12)
    }
}
