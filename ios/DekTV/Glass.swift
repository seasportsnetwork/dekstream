import SwiftUI
import UIKit

// MARK: - Glass look (matches the Shield/tablet app)

/// The picture behind every screen. Screens set `image` to the art of what's featured or open.
@MainActor
final class Ambient: ObservableObject {
    static let shared = Ambient()
    @Published var image: String?
    func show(_ url: String?) { if let u = url, !u.isEmpty, u != image { withAnimation(.easeInOut(duration: 0.7)) { image = u } } }
}

/// Blurred art, darkened so text reads on top. Falls back to a soft accent glow.
struct AmbientBackground: View {
    @EnvironmentObject var store: AppStore
    @ObservedObject private var ambient = Ambient.shared
    var body: some View {
        ZStack {
            DS.bg
            if store.glass && !store.lightMode {
                RadialGradient(colors: [DS.accent.opacity(0.22), .clear], center: .topLeading, startRadius: 0, endRadius: 700)
                if let u = ambient.image {
                    Img(url: u)
                        .blur(radius: 44, opaque: true)
                        .opacity(0.8)
                        .id(u)
                        .transition(.opacity)
                }
                LinearGradient(colors: [.black.opacity(0.35), .black.opacity(0.55), .black.opacity(0.8)], startPoint: .top, endPoint: .bottom)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
    }
}

extension View {
    /// Puts the glass backdrop behind a screen (Lists and Forms need their own background hidden).
    func glassBackdrop() -> some View {
        self.scrollContentBackground(.hidden)
            .background { AmbientBackground() }
    }

    /// Frosted card: material fill and a hairline edge.
    func glassCard(_ radius: CGFloat = 16) -> some View {
        modifier(GlassCard(radius: radius))
    }
}

private struct GlassCard: ViewModifier {
    @EnvironmentObject var store: AppStore
    let radius: CGFloat
    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        if store.glass && !store.lightMode {
            content
                .background(.ultraThinMaterial, in: shape)
                .overlay(shape.strokeBorder(Color.white.opacity(0.12), lineWidth: 0.6))
        } else {
            content.background(DS.card, in: shape)
        }
    }
}

// MARK: - Network logos (from the playlist's own channels)

/// "US: ESPN 2 FHD" has ESPN2's logo, so a game on "ESPN2" shows it.
@MainActor
final class NetworkLogos: ObservableObject {
    static let shared = NetworkLogos()
    @Published private(set) var version = 0
    private var map: [String: String] = [:]
    private var keys: [String] = []
    private var indexedCount = -1

    private static let prefix = try! NSRegularExpression(pattern: #"^\s*(?:[\[(|]?[A-Za-z0-9]{2,4}[\])|]?\s*[-:|]\s*)+"#)
    private static let noise = try! NSRegularExpression(pattern: #"\b(fhd|uhd|hd|sd|4k|hevc|h265|raw|east|west|pacific|feed|backup|alt|live|us|tv)\b"#)

    private static let aliases: [String: [String]] = [
        "fs1": ["foxsports1"], "fs2": ["foxsports2"], "fsn": ["foxsportsnetwork"],
        "cbssn": ["cbssportsnetwork", "cbssports"], "nbcsn": ["nbcsports", "nbcsportsnetwork"],
        "usanet": ["usanetwork", "usa"], "usa": ["usanetwork"],
        "nflnet": ["nflnetwork"], "nhlnet": ["nhlnetwork"], "mlbnet": ["mlbnetwork"], "nba": ["nbatv"],
        "secn": ["secnetwork"], "accn": ["accnetwork"], "btn": ["bigtennetwork", "bigten"],
        "pac12": ["pac12network"], "golf": ["golfchannel", "golf"], "tennis": ["tennischannel"], "truetv": ["trutv"],
        "mnmt": ["monumentalsportsnetwork", "monumentalsports", "monumental"],
        "mnmt2": ["monumentalsportsnetwork2", "monumentalsports2", "monumental2", "monumentalplus"],
        "msg": ["msgnetwork", "msg"], "msg2": ["msg2", "msgplus"], "yes": ["yesnetwork"],
        "sny": ["sny", "snynewyork"], "mymi": ["mymichigan", "mymi"],
        "primevideo": ["primevideo", "amazonprime", "amazonprimevideo", "prime"],
        "peacock": ["peacock", "nbcpeacock"], "max": ["max", "hbomax"], "fubo": ["fubosports"],
    ]
    private static let words: [String: String] = [
        "sn": "sports network", "fdsn": "fanduel sports network", "net": "network", "ntwk": "network", "nw": "northwest",
        "ne": "northeast", "se": "southeast", "sw": "southwest", "so": "south", "no": "north", "chi": "chicago",
        "la": "los angeles", "ny": "new york", "&": "and",
    ]
    private static let exactOnly: Set<String> = ["apple", "appletv", "appletvplus", "max", "prime", "primevideo", "peacock", "netflix", "fubo", "paramountplus", "victoryplus"]

    static func key(_ name: String) -> String {
        var s = name
        s = prefix.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: "")
        s = s.lowercased().replacingOccurrences(of: "+", with: "plus")
        s = noise.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: " ")
        return s.filter { ("a"..."z").contains($0) || ("0"..."9").contains($0) }
    }

    private static func expandedKey(_ name: String) -> String {
        key(name.split(whereSeparator: \.isWhitespace).map { words[$0.lowercased()] ?? String($0) }.joined(separator: " "))
    }

    func index(_ channels: [Channel]) {
        guard channels.count != indexedCount else { return }
        indexedCount = channels.count
        var m: [String: String] = [:]
        for c in channels {
            guard let icon = c.icon, icon.hasPrefix("http") else { continue }
            let k = Self.key(c.name)
            if k.count >= 2, m[k] == nil { m[k] = icon }
        }
        map = m
        keys = m.keys.sorted { $0.count < $1.count }
        version += 1
    }

    func logo(_ network: String) -> String? {
        let k = Self.key(network)
        guard k.count >= 2 else { return nil }
        if Self.exactOnly.contains(k) { return map[k] }
        let x = Self.expandedKey(network)
        var tries = [k, x] + (Self.aliases[k] ?? [])
        if k.hasSuffix("net") { tries.append(k + "work") }
        if k.hasSuffix("network") { tries.append(String(k.dropLast(7))) }
        tries.append(k + "network")
        if x.hasSuffix("network") { tries.append(String(x.dropLast(7))) }
        if x.contains("network") { tries.append(x.replacingOccurrences(of: "network", with: "")) }
        var seen = Set<String>()
        tries = tries.filter { seen.insert($0).inserted }
        for t in tries { if let u = map[t] { return u } }
        let bare = x.replacingOccurrences(of: "network", with: "")
        if bare.count >= 6, let hit = keys.first(where: { $0.replacingOccurrences(of: "network", with: "") == bare }) { return map[hit] }
        for t in tries where t.count >= 3 {
            if let hit = keys.first(where: { $0.hasPrefix(t) && $0.count <= t.count + 4 }) { return map[hit] }
        }
        return nil
    }
}

/// Logo picture plus whether it's mostly white (white logos like CBS need a dark chip to be seen).
@MainActor
final class LogoCache {
    static let shared = LogoCache()
    private var images: [String: (UIImage, Bool)] = [:]
    func cached(_ url: String) -> (UIImage, Bool)? { images[url] }
    func load(_ url: String) async -> (UIImage, Bool)? {
        if let c = images[url] { return c }
        guard let d = try? await Net.shared.data(url, ttl: 86_400), let img = UIImage(data: d) else { return nil }
        let light = await Task.detached { Self.isLight(img) }.value
        images[url] = (img, light)
        return (img, light)
    }

    nonisolated private static func isLight(_ img: UIImage) -> Bool {
        guard let cg = img.cgImage else { return false }
        let w = 32, h = max(4, min(32, 32 * cg.height / max(cg.width, 1)))
        var px = [UInt8](repeating: 0, count: w * h * 4)
        guard let ctx = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        var opaque = 0, white = 0
        for i in stride(from: 0, to: px.count, by: 4) {
            let a = Double(px[i + 3]) / 255
            if a < 0.2 { continue }
            opaque += 1
            // Premultiplied: divide by alpha to get the real colour.
            let r = Double(px[i]) / 255 / a, g = Double(px[i + 1]) / 255 / a, b = Double(px[i + 2]) / 255 / a
            let lum = 0.299 * r + 0.587 * g + 0.114 * b
            if lum > 0.82 && max(r, g, b) - min(r, g, b) < 0.18 { white += 1 }
        }
        // A see-through logo with a lot of white in it (CBS, NBC's letters, ABC) vanishes on a light chip.
        return opaque > 0 && Double(white) >= Double(opaque) * 0.3 && Double(opaque) < Double(w * h) * 0.85
    }
}

/// The network a game is on: its logo from the playlist on a small chip, or a quiet coloured label.
struct NetworkBadge: View {
    let name: String
    @ObservedObject private var logos = NetworkLogos.shared
    @State private var loaded: (UIImage, Bool)?
    var body: some View {
        let url = NetworkLogos.key(name) == "espnplus" ? nil : logos.logo(name)
        Group {
            if NetworkLogos.key(name) == "espnplus" {
                // Playlists rarely carry a real ESPN+ logo, so draw the wordmark: black ESPN, gold plus, on white.
                HStack(spacing: 0) {
                    Text("ESPN").font(.system(size: 10, weight: .black).italic()).kerning(-0.3).foregroundStyle(.black)
                    Text("+").font(.system(size: 11, weight: .black)).foregroundStyle(Color(red: 0.94, green: 0.70, blue: 0.14))
                }
                .padding(.horizontal, 4).padding(.vertical, 1)
                .background(Color.white.opacity(0.92), in: RoundedRectangle(cornerRadius: 3, style: .continuous))
            } else if let url, let (img, light) = loaded ?? LogoCache.shared.cached(url) {
                Image(uiImage: img).resizable().aspectRatio(contentMode: .fit)
                    .frame(maxWidth: 34, maxHeight: 12)
                    .padding(.horizontal, 4).padding(.vertical, 2)
                    .background(light ? Color(red: 0.13, green: 0.13, blue: 0.16).opacity(0.9) : Color.white.opacity(0.92),
                                in: RoundedRectangle(cornerRadius: 3, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 3, style: .continuous).strokeBorder(Color.white.opacity(light ? 0.2 : 0), lineWidth: 0.5))
            } else {
                NetworkLabel(name: name)
            }
        }
        .task(id: url) { if let url { loaded = await LogoCache.shared.load(url) } }
    }
}
