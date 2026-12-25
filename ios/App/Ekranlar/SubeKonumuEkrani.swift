import MapKit
import SwiftUI

/// Müdür ⋮ > Şube Konumu (Android `BranchLocationScreen`).
struct SubeKonumuEkrani: View {
    @StateObject private var model: SubeKonumuModel
    @State private var elle = false
    @State private var enlem = ""
    @State private var boylam = ""
    @State private var elleHatasi: String?
    @Environment(\.openURL) private var ac

    init(arkaUc: MudurUclari, konum: KonumServisi, profil: Profil) {
        _model = StateObject(wrappedValue: SubeKonumuModel(arkaUc: arkaUc, konum: konum, profil: profil))
    }

    var body: some View {
        Group {
            if let s = model.sube {
                ScrollView { icerik(s).padding(16).okunurGenislik() }
            } else if let h = model.hata {
                YuklenemediDurumu(hata: h, varsayilan: "Şube bilgisi yüklenemedi.", tekrarDene: model.yukle)
            } else {
                ProgressView().tint(Renk.altin).accessibilityLabel("Yükleniyor")
            }
        }
        .altSayfa("Şube Konumu")
        .bildirim($model.bildirim)
        .task { if model.sube == nil { await model.yukle() } }
    }

    private func icerik(_ s: Sube) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            durum(s)
            Text("Haritaya dokunarak şube konumunu belirleyin").yazi(.bodyMedium, Renk.metinIkincil)
            KonumHaritasi(secim: model.secim, yaricap: Double(KonumGirisi.yaricap(model.yaricap) ?? 0)) { model.sec($0) }
                .frame(height: 300)
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(Renk.kenar))
                .accessibilityLabel("Harita")
                .accessibilityHint("Konumu ekran okuyucuyla seçmek için Şu Anki Konumumu Kullan ya da Koordinat Belirle düğmesini kullanın")
                .accessibilityIdentifier("sube_haritasi")
            BilgiSatiri(ad: "Seçilen Konum:", deger: model.secim.map(KonumGirisi.metin) ?? "Seçilmedi", kimlik: "secilen_konum", vurgu: true)
            Button { Task { await model.gpsKullan() } } label: {
                Label(model.gpsSuruyor ? "Konum alınıyor…" : "Şu Anki Konumumu Kullan", systemImage: "location.fill").frame(maxWidth: .infinity)
            }
            .buttonStyle(CerceveDugme(renk: Renk.altinAcik, kenar: Renk.altin.opacity(0.5)))
            .disabled(model.gpsSuruyor)
            .accessibilityIdentifier("use_my_location")
            if model.izinKapali { izinNotu }
            elleGiris
            FormAlani(baslik: "Vardiya İzin Yarıçapı (Metre)", metin: $model.yaricap, kimlik: "radius_input", klavye: .numberPad, ham: true)
            if let h = KonumGirisi.yaricapHatasi(model.yaricap) { Text(h).yazi(.bodyMedium, Renk.kirmiziMetin) }
            Button(model.kaydediliyor ? "Kaydediliyor…" : "Kaydet") { Task { await model.kaydet() } }
                .buttonStyle(DolguDugme())
                .disabled(model.kaydediliyor || model.secim == nil || !model.degisti || KonumGirisi.yaricapHatasi(model.yaricap) != nil)
                .accessibilityIdentifier("save_location")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func durum(_ s: Sube) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Label(s.konum == nil ? "Konum Ayarlanmadı" : "Konum Kayıtlı", systemImage: s.konum == nil ? "mappin.slash" : "checkmark.seal.fill")
                .yazi(.titleMedium, s.konum == nil ? Renk.kehribar : Renk.yesilMetin)
            if let k = s.konum {
                if !s.adres.isEmpty { Text(s.adres).yazi(.bodyMedium) }
                Text("GPS: \(KonumGirisi.metin(k))").yazi(.bodyMedium, Renk.metinIkincil)
                Text("İzin Yarıçapı: \(Int(s.yaricap)) m").yazi(.bodyMedium, Renk.metinIkincil)
            } else {
                Text("Şube konumu henüz kaydedilmedi").yazi(.bodyMedium, Renk.metinIkincil)
            }
            if !s.konumKontrolu { Text("Vardiyada konum kontrolü kapalı; kaydedince açılır.").yazi(.bodyMedium, Renk.kehribar) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .kart()
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("location_status")
    }

    private var izinNotu: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Konum izni verilmedi. Haritadan seçebilir ya da koordinatı elle girebilirsiniz.").yazi(.bodyMedium, Renk.kehribar).accessibilityIdentifier("location_denied")
            Button("Ayarları Aç") { if let u = URL(string: UIApplication.openSettingsURLString) { ac(u) } }
                .buttonStyle(CerceveDugme(renk: Renk.metin, kenar: Renk.kenar))
        }
    }

    @ViewBuilder private var elleGiris: some View {
        Button { elle.toggle() } label: {
            HStack {
                Text("Manuel Koordinat Girişi").yazi(.labelLarge)
                Spacer()
                Image(systemName: elle ? "chevron.up" : "chevron.down").foregroundColor(Renk.metinIkincil).accessibilityHidden(true)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(elle ? "Açık" : "Kapalı")
        .accessibilityIdentifier("manual_coordinates")
        if elle {
            // Eksi işareti gerektiği için sayı klavyesi değil, noktalama klavyesi.
            FormAlani(baslik: "Enlem (Latitude, örn: 41.0082)", metin: $enlem, kimlik: "lat_input", klavye: .numbersAndPunctuation, ham: true)
            FormAlani(baslik: "Boylam (Longitude, örn: 28.9784)", metin: $boylam, kimlik: "lng_input", klavye: .numbersAndPunctuation, ham: true)
            if let h = elleHatasi { Text(h).yazi(.bodyMedium, Renk.kirmiziMetin).accessibilityIdentifier("coordinate_error") }
            Button("Koordinat Belirle") { elleHatasi = model.elleSec(enlem: enlem, boylam: boylam) }
                .buttonStyle(CerceveDugme(renk: Renk.altinAcik, kenar: Renk.altin.opacity(0.5)))
                .accessibilityIdentifier("apply_coordinates")
        }
    }
}

/// Dokunulan yeri bildiren harita; seçilen nokta ve izin yarıçapı üstünde çizilir. (SwiftUI `Map` iOS 16'da dokunulan koordinatı vermez.)
private struct KonumHaritasi: UIViewRepresentable {
    var secim: Koordinat?
    var yaricap: Double
    var sec: (Koordinat) -> Void

    func makeCoordinator() -> Yonetici { Yonetici() }

    func makeUIView(context: Context) -> MKMapView {
        let h = MKMapView()
        h.delegate = context.coordinator
        h.addGestureRecognizer(UITapGestureRecognizer(target: context.coordinator, action: #selector(Yonetici.dokunuldu(_:))))
        // Kayıtlı konum yoksa Türkiye.
        h.setRegion(MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: 39, longitude: 35.2), span: MKCoordinateSpan(latitudeDelta: 12, longitudeDelta: 16)), animated: false)
        return h
    }

    func updateUIView(_ h: MKMapView, context: Context) { context.coordinator.guncelle(h, secim, yaricap, sec) }

    @MainActor final class Yonetici: NSObject, MKMapViewDelegate {
        private var sec: (Koordinat) -> Void = { _ in }
        private var cizilen: (nokta: Koordinat, yaricap: Double)?
        private var dokunulan: Koordinat?
        private let igne = MKPointAnnotation()

        @objc func dokunuldu(_ d: UITapGestureRecognizer) {
            guard let h = d.view as? MKMapView else { return }
            let k = h.convert(d.location(in: h), toCoordinateFrom: h)
            let nokta = Koordinat(enlem: k.latitude, boylam: k.longitude)
            dokunulan = nokta
            sec(nokta)
        }

        func guncelle(_ h: MKMapView, _ secim: Koordinat?, _ yaricap: Double, _ sec: @escaping (Koordinat) -> Void) {
            self.sec = sec
            guard let n = secim, cizilen?.nokta != n || cizilen?.yaricap != yaricap else { return }
            let tasindi = cizilen?.nokta != n
            cizilen = (n, yaricap)
            let merkez = CLLocationCoordinate2D(latitude: n.enlem, longitude: n.boylam)
            igne.coordinate = merkez
            if h.annotations.isEmpty { h.addAnnotation(igne) }
            h.removeOverlays(h.overlays)
            if yaricap > 0 { h.addOverlay(MKCircle(center: merkez, radius: yaricap)) }
            // Haritaya dokunan kişinin baktığı yer kaydırılmaz.
            if tasindi, dokunulan != n {
                let genislik = max(400, yaricap * 4)
                h.setRegion(MKCoordinateRegion(center: merkez, latitudinalMeters: genislik, longitudinalMeters: genislik), animated: false)
            }
        }

        func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            let r = MKCircleRenderer(overlay: overlay)
            r.fillColor = UIColor(Renk.altin.opacity(0.2))
            r.strokeColor = UIColor(Renk.altin)
            r.lineWidth = 2
            return r
        }
    }
}
