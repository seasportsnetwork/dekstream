import SwiftUI

/// Checks GitHub for a newer DekTV for iPhone and offers the download (the IPA is sideloaded, so it opens the file link).
@MainActor
final class Updater: ObservableObject {
    static let shared = Updater()
    struct Update: Identifiable { let id: Int; let version: String; let url: URL; let notes: String }
    @Published var available: Update?
    private var lastCheck = Date.distantPast
    private let skippedKey = "updateSkipped"
    private let snoozeKey = "updateSnoozedUntil"

    /// AltStore/SideStore source that always lists the newest DekTV.ipa.
    static let altSource = "https://github.com/seasportsnetwork/dekstream/releases/latest/download/altstore.json"
    static var altStoreURL: URL? {
        URL(string: "altstore://source?url=" + (altSource.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? altSource))
    }

    var currentBuild: Int { Int(Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "") ?? 0 }

    func check(force: Bool = false) async -> Update? {
        guard force || Date().timeIntervalSince(lastCheck) > 3600 else { return nil }
        lastCheck = Date()
        guard let u = URL(string: "https://api.github.com/repos/seasportsnetwork/dekstream/releases?per_page=40") else { return nil }
        var req = URLRequest(url: u); req.setValue("DekTV iOS", forHTTPHeaderField: "User-Agent")
        guard let (data, _) = try? await URLSession.shared.data(for: req),
              let list = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return nil }
        let newest = list.compactMap { r -> Update? in
            // One release per version holds every app (v3.0.N); older iPhone-only releases were ios-v1.0.N.
            guard let tag = r["tag_name"] as? String, tag.hasPrefix("v") || tag.hasPrefix("ios-v"), r["draft"] as? Bool != true,
                  let build = tag.split(separator: ".").last.flatMap({ Int($0) }),
                  let assets = r["assets"] as? [[String: Any]],
                  let ipa = assets.first(where: { ($0["name"] as? String)?.hasSuffix(".ipa") == true }),
                  let s = ipa["browser_download_url"] as? String, let url = URL(string: s) else { return nil }
            return Update(id: build, version: tag.hasPrefix("ios-v") ? String(tag.dropFirst(5)) : String(tag.dropFirst(1)), url: url, notes: (r["body"] as? String) ?? "")
        }.max { $0.id < $1.id }
        guard let n = newest, n.id > currentBuild else { return nil }
        // "Later" only snoozes for a day, so you're reminded again.
        if !force && UserDefaults.standard.integer(forKey: skippedKey) == n.id &&
            Date().timeIntervalSince1970 < UserDefaults.standard.double(forKey: snoozeKey) { return nil }
        available = n
        return n
    }

    func skip(_ u: Update) {
        UserDefaults.standard.set(u.id, forKey: skippedKey)
        UserDefaults.standard.set(Date().timeIntervalSince1970 + 24 * 3600, forKey: snoozeKey)
        available = nil
    }
}
