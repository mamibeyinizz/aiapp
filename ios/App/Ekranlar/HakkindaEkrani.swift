import SwiftUI

/// Uygulama Hakkında: sürüm, gizlilik politikası, açık kaynak lisansları.
struct HakkindaEkrani: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("QR Servis — Operasyon Yönetimi").yazi(.titleMedium, Renk.altinAcik)
                    Text("Versiyon: \(Surum.metin)").yazi(.bodyMedium, Renk.metinIkincil).accessibilityIdentifier("surum")
                    Text("Altyapı: QRMENUOFFICIAL").yazi(.bodyMedium, Renk.metinIkincil)
                    Text("Garson & Yönetim Canlı Çağrı ve Operasyon Sistemi.").yazi(.bodySmall)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .kart()

                VStack(spacing: 0) {
                    Link(destination: Baglantilar.gizlilik) {
                        MenuSatiri(ikon: "lock.fill", baslik: Baglantilar.gizlilikEtiketi, aciklama: "Tarayıcıda açılır")
                    }
                    .accessibilityIdentifier("hakkinda_gizlilik")
                    Divider().overlay(Renk.kenar)
                    NavigationLink { LisanslarEkrani() } label: {
                        MenuSatiri(ikon: "doc.plaintext.fill", baslik: "Açık kaynak lisansları", aciklama: "Uygulamada kullanılan yazılımlar")
                    }
                    .accessibilityIdentifier("lisanslar")
                }
                .kart()
            }
            .padding(16)
            .okunurGenislik()
        }
        .altSayfa("Uygulama Hakkında")
    }
}

enum Surum {
    static var metin: String {
        let b = Bundle.main.infoDictionary
        return "\(b?["CFBundleShortVersionString"] as? String ?? "?") (\(b?["CFBundleVersion"] as? String ?? "?"))"
    }
}

struct LisanslarEkrani: View {
    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                ForEach(Lisans.hepsi) { l in
                    NavigationLink { LisansMetni(lisans: l) } label: { MenuSatiri(ikon: "shippingbox.fill", baslik: l.ad, aciklama: l.tur) }
                        .accessibilityIdentifier("lisans_\(l.ad)")
                    if l.id != Lisans.hepsi.last?.id { Divider().overlay(Renk.kenar) }
                }
            }
            .kart()
            .padding(16)
            .okunurGenislik()
        }
        .altSayfa("Açık Kaynak Lisansları")
    }
}

private struct LisansMetni: View {
    var lisans: Lisans

    var body: some View {
        let paragraflar = lisans.paragraflar()
        ScrollView {
            // Uzun metin parça parça çizilir (gRPC lisansı 600 satır).
            LazyVStack(alignment: .leading, spacing: 10) {
                ForEach(Array(paragraflar.enumerated()), id: \.offset) { _, p in
                    Text(p).font(.system(.footnote, design: .monospaced)).foregroundColor(Renk.metinIkincil).textSelection(.enabled)
                }
            }
            .padding(16)
            .okunurGenislik()
        }
        .altSayfa(lisans.ad)
    }
}

/// Android `ProfileMenuRow`.
struct MenuSatiri: View {
    var ikon: String
    var baslik: String
    var aciklama: String
    var rozet: String?
    var renk = Renk.metin

    var body: some View {
        HStack(spacing: 14) {
            SatirIkonu(ad: ikon, renk: renk == Renk.metin ? Renk.metinIkincil : renk)
            VStack(alignment: .leading, spacing: 2) {
                Text(baslik).yazi(.labelLarge, renk)
                Text(aciklama).yazi(.bodySmall, Renk.metinIkincil)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let rozet { Cip(metin: rozet, renk: Renk.altin, zemin: Renk.altin.opacity(0.2), kenar: Renk.altin.opacity(0.5)) }
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }
}
