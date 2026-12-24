import Foundation

/// Uygulama paketine giren üçüncü taraf yazılımlar. Firebase'in çektiği ama uygulamaya bağlanmayan paketler (reklam ölçümü) listede yoktur.
struct Lisans: Identifiable, Equatable {
    var ad: String
    var tur: String
    var dosya: String

    var id: String { ad }

    static let hepsi: [Lisans] = [
        "Abseil C++", "App Check", "Firebase iOS SDK", "Google Data Transport", "Google Utilities",
        "GTM Session Fetcher", "Interop for Google SDKs", "Promises",
    ].map { Lisans(ad: $0, tur: "Apache License 2.0", dosya: "lisans-apache") } + [
        Lisans(ad: "gRPC", tur: "Apache License 2.0 ve ekleri", dosya: "lisans-grpc"),
        Lisans(ad: "Inter yazı tipi", tur: "SIL Open Font License 1.1", dosya: "Inter-OFL"),
        Lisans(ad: "LevelDB", tur: "BSD 3-Clause", dosya: "lisans-leveldb"),
        Lisans(ad: "Nanopb", tur: "zlib License", dosya: "lisans-nanopb"),
    ]

    func paragraflar(_ paket: Bundle = .main) -> [String] {
        guard let u = paket.url(forResource: dosya, withExtension: "txt"), let m = try? String(contentsOf: u, encoding: .utf8) else { return [] }
        return m.components(separatedBy: "\n\n").map { $0.trimmingCharacters(in: .newlines) }.filter { !$0.isEmpty }
    }
}
