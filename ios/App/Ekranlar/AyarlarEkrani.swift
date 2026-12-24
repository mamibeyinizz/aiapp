import SwiftUI

/// Bildirim ve Ses Ayarları (Android `SettingsScreen`). Tercihler bu cihazda saklanır.
struct AyarlarEkrani: View {
    @ObservedObject var ayarlar: SesAyarlari
    let uyarilar: Uyarilar

    init(uyarilar: Uyarilar) {
        self.uyarilar = uyarilar
        ayarlar = uyarilar.ayarlar
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                bolum("ÇAĞRI TİPİNE GÖRE BİLDİRİM SESLERİ")
                SesKarti(tip: .garson, baslik: "Garson Çağrısı Sesi", aciklama: "Masa garson çağırdığında çalacak ses", ikon: "person.fill",
                         ayarlar: ayarlar, uyarilar: uyarilar)
                SesKarti(tip: .hesap, baslik: "Hesap İsteği Sesi", aciklama: "Masa hesap istediğinde çalacak ses", ikon: "doc.text.fill",
                         ayarlar: ayarlar, uyarilar: uyarilar)
                SesKarti(tip: .siparis, baslik: "Sipariş Sesi", aciklama: "Yeni sipariş verildiğinde çalacak ses", ikon: "bag.fill",
                         ayarlar: ayarlar, uyarilar: uyarilar)
                bolum("SES SEVİYESİ VE TİTREŞİM")
                genel
                Button { uyarilar.uyar(tip: "garson", tur: .onizleme) } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "play.fill").foregroundColor(Renk.altinAcik)
                        Text("Örnek Bildirim ve Titreşimi Test Et")
                    }
                }
                .buttonStyle(DolguDugme(zemin: Renk.yuzeyIkincil, metin: Renk.metin, kenar: Renk.altin.opacity(0.5)))
                .accessibilityIdentifier("test_sample_call_button")
            }
            .padding(16)
            .okunurGenislik()
        }
        .altSayfa("Bildirim ve Ses Ayarları")
        .onDisappear { uyarilar.hepsiniDurdur() }
    }

    private func bolum(_ ad: String) -> some View {
        Text(ad).yazi(.labelMedium, Renk.metinIkincil).accessibilityAddTraits(.isHeader)
    }

    private var genel: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 12) {
                SatirIkonu(ad: ayarlar.duzey == 0 ? "speaker.slash.fill" : "speaker.wave.2.fill")
                VStack(alignment: .leading, spacing: 0) {
                    HStack {
                        Text("Bildirim Ses Seviyesi").yazi(.labelLarge)
                        Spacer()
                        Text("%\(ayarlar.duzey)").yazi(.labelLarge, Renk.altinAcik).accessibilityIdentifier("volume_value")
                    }
                    Text("Bildirim sesi için genel ses düzeyi").yazi(.bodySmall, Renk.metinIkincil)
                }
            }
            Slider(value: Binding(get: { Double(ayarlar.duzey) }, set: { ayarlar.duzey = Int($0.rounded()) }), in: 0...100, step: 1)
                .tint(Renk.altin)
                .accessibilityLabel("Bildirim Ses Seviyesi")
                .accessibilityIdentifier("volume_slider")
            // iPad'de titreşim donanımı yok.
            if UIDevice.current.userInterfaceIdiom == .phone {
                Divider().overlay(Renk.kenar)
                anahtar("Titreşim", "Çağrı geldiğinde cihaz titresin", "iphone.radiowaves.left.and.right", "vibration_switch",
                        Binding(get: { ayarlar.titresim }, set: { ayarlar.titresim = $0; if $0 { uyarilar.titret() } }))
            }
            Divider().overlay(Renk.kenar)
            anahtar("Sessiz modda da çal",
                    "Cihaz sessiz veya Rahatsız Etme modundayken de çağrı sesi çalar. Ses seviyesi telefonun ses tuşlarına bağlıdır.",
                    "bell.and.waves.left.and.right.fill", "silent_mode_switch", $ayarlar.sessizdeCal)
        }
        .padding(16)
        .kart()
    }

    private func anahtar(_ baslik: String, _ aciklama: String, _ ikon: String, _ kimlik: String, _ deger: Binding<Bool>) -> some View {
        Toggle(isOn: deger) {
            HStack(spacing: 12) {
                SatirIkonu(ad: ikon)
                VStack(alignment: .leading, spacing: 0) {
                    Text(baslik).yazi(.labelLarge)
                    Text(aciklama).yazi(.bodySmall, Renk.metinIkincil)
                }
            }
        }
        .tint(Renk.yesil)
        .accessibilityIdentifier(kimlik)
    }
}

private struct SesKarti: View {
    var tip: CagriTipi
    var baslik: String
    var aciklama: String
    var ikon: String
    @ObservedObject var ayarlar: SesAyarlari
    let uyarilar: Uyarilar
    @State private var acik = false

    var body: some View {
        let secili = ayarlar.ses(tip)
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                SatirIkonu(ad: ikon)
                VStack(alignment: .leading, spacing: 0) {
                    Text(baslik).yazi(.labelLarge)
                    Text(aciklama).yazi(.bodySmall, Renk.metinIkincil)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Button { uyarilar.dinlet(secili) } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "play.fill").font(.system(size: 12)).foregroundColor(Renk.altinAcik)
                        Text("Dinle")
                    }
                }
                .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.altin.opacity(0.5)))
                .accessibilityLabel("\(baslik), dinle")
                .accessibilityIdentifier("test_sound_\(tip.rawValue)_button")
            }
            Button { withAnimation(.easeOut(duration: 0.2)) { acik.toggle() } } label: {
                HStack(spacing: 8) {
                    Image(systemName: secili == .sessiz ? "speaker.slash.fill" : "music.note").foregroundColor(secili == .sessiz ? Renk.metinIkincil : Renk.metin)
                    Text(secili.ad).yazi(.bodyMedium)
                    Spacer()
                    Image(systemName: acik ? "chevron.up" : "chevron.down").foregroundColor(Renk.metinIkincil)
                }
                .padding(12)
                .frame(minHeight: 48)
                .background(Renk.yuzeyIkincil)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
            .accessibilityLabel("\(baslik): \(secili.ad)")
            .accessibilityIdentifier("sound_select_\(tip.rawValue)")
            if acik {
                VStack(spacing: 4) {
                    ForEach(Ses.allCases) { s in
                        Button {
                            ayarlar.sec(s, tip)
                            withAnimation(.easeOut(duration: 0.2)) { acik = false }
                            uyarilar.dinlet(s)
                        } label: {
                            HStack {
                                Text(s.ad).yazi(.bodyMedium)
                                Spacer()
                                if s == secili { Image(systemName: "checkmark").font(.system(size: 14, weight: .bold)).foregroundColor(Renk.altin) }
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 48)
                            .background(s == secili ? Renk.yuzeyIkincil : .clear)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .contentShape(Rectangle())
                        }
                        .accessibilityAddTraits(s == secili ? .isSelected : [])
                        .accessibilityIdentifier("sound_\(tip.rawValue)_\(s.rawValue)")
                    }
                }
                .padding(8)
                .background(Renk.zemin)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
        }
        .padding(16)
        .kart()
    }
}
