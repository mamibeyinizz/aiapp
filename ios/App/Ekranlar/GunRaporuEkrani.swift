import SwiftUI

/// Müdür ⋮ > Gün Sonu Raporu (Android `DayReportScreen`).
struct GunRaporuEkrani: View {
    @StateObject private var model: GunRaporuModel

    init(arkaUc: MudurUclari, profil: Profil) { _model = StateObject(wrappedValue: GunRaporuModel(arkaUc: arkaUc, profil: profil)) }

    var body: some View {
        VStack(spacing: 0) {
            gunSecici
            Group {
                if let h = model.hata {
                    YuklenemediDurumu(hata: h, varsayilan: "Rapor yüklenemedi.", tekrarDene: model.yukle)
                } else if let r = model.rapor {
                    if r.bos {
                        BosDurum(ikon: "calendar.badge.exclamationmark", baslik: "Bu gün için kayıt yok", aciklama: "Seçili günde çağrı veya vardiya bulunmuyor.")
                    } else {
                        ScrollView { govde(r) }.refreshable { await model.yukle() }
                    }
                } else {
                    ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .altSayfa("Gün Sonu Raporu")
        .task { if model.rapor == nil { await model.yukle() } }
    }

    /// Kartlarla aynı kenarlarda: solda gün adı ve tarih, sağda önceki/sonraki gün. Büyük yazıda tarih alt satıra iner.
    private var gunSecici: some View {
        HStack(spacing: 8) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { gunAdi; tarih }
                VStack(alignment: .leading, spacing: 4) { gunAdi; tarih }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            ok("chevron.left", "Önceki gün", -1)
            ok("chevron.right", "Sonraki gün", 1).disabled(model.bugunMu).opacity(model.bugunMu ? 0.4 : 1)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .izgaraGenisligi()
    }

    private var gunAdi: some View { Text(model.gunAdi).yazi(.labelLarge, Renk.altinAcik).lineLimit(1) }

    private var tarih: some View {
        DatePicker("Rapor günü", selection: Binding(get: { model.gun }, set: { d in Task { await model.sec(d) } }), in: ...Date(), displayedComponents: [.date])
            .labelsHidden()
            .environment(\.locale, Locale(identifier: "tr_TR"))
    }

    private func ok(_ ikon: String, _ ad: String, _ gun: Int) -> some View {
        Button { Task { await model.kaydir(gun) } } label: {
            Image(systemName: ikon).font(.system(size: 15, weight: .semibold)).foregroundColor(Renk.metin).frame(width: 44, height: 44).kart(kose: 8)
        }
        .accessibilityLabel(ad)
    }

    private func govde(_ r: GunRaporu) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if r.eksik { Text("Çok fazla çağrı: sayılar eksik olabilir.").yazi(.bodyMedium, Renk.kehribar).padding(.horizontal, 16) }
            baslik("Çağrılar (\(r.cagriSayisi))")
            if r.tipler.isEmpty { Text("Çağrı yok").yazi(.bodyMedium, Renk.metinIkincil).padding(.horizontal, 16) }
            KartIzgarasi(tekSutun: r.tipler.count == 1) {
                ForEach(r.tipler) { t in
                    kart("report_type_\(t.tip)") {
                        Text("\(t.etiket) · \(t.sayi)").yazi(.titleMedium)
                        Text("Onaylanan \(t.onaylanan) · İptal \(t.iptal)").yazi(.bodyMedium, Renk.metinIkincil)
                        Text("Ort. yanıt \(GunRaporu.yanitMetni(t.ortalamaMs)) · En uzun \(GunRaporu.yanitMetni(t.enUzunMs))").yazi(.bodyMedium, Renk.metinIkincil)
                    }
                }
            }
            baslik("Personel (\(r.personel.count))")
            if r.personel.isEmpty { Text("Vardiya veya onay yok").yazi(.bodyMedium, Renk.metinIkincil).padding(.horizontal, 16) }
            KartIzgarasi(tekSutun: r.personel.count == 1) {
                ForEach(r.personel) { p in
                    kart("report_staff_\(p.uid)") {
                        Text(p.ad).yazi(.titleMedium)
                        if p.duzeltildi { Cip(metin: "düzeltildi", renk: Renk.kehribar) }
                        if p.acik { Cip(metin: "açık") }
                        if p.konumDogrulanmadi { Cip(metin: Vardiya.konumEtiketi, renk: Renk.kehribar) }
                        Text("Onay \(p.onay) · Ort. yanıt \(GunRaporu.yanitMetni(p.ortalamaMs))").yazi(.bodyMedium, Renk.metinIkincil)
                        Text(p.vardiyaMetni).yazi(.bodyMedium, Renk.metinIkincil)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .izgaraGenisligi()
    }

    private func baslik(_ t: String) -> some View { Text(t).yazi(.titleMedium).accessibilityAddTraits(.isHeader).padding(.horizontal, 16) }

    private func kart<I: View>(_ kimlik: String, @ViewBuilder _ icerik: () -> I) -> some View {
        VStack(alignment: .leading, spacing: 4, content: icerik)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .kart(kose: 12)
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier(kimlik)
    }
}
