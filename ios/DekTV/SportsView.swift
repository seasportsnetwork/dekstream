import SwiftUI

struct SportsView: View {
    @EnvironmentObject var store: AppStore
    @State private var league: League? = nil   // nil = All leagues
    @State private var dayOffset = 0
    @State private var games: [Game] = []
    @State private var loading = false
    @State private var allFinals = false

    private var leagues: [League] { (store.homeLeagues ?? League.all.map(\.key)).compactMap(League.byKey) }
    private var date: Date { Calendar.current.date(byAdding: .day, value: dayOffset, to: Date()) ?? Date() }

    var body: some View {
        let live = store.favFirst(games.filter(\.isLive))
        let upcoming = store.favFirst(games.filter { $0.state == "pre" }.sorted { $0.start < $1.start })
        let finals = store.favFirst(games.filter { $0.state == "post" })
        let featured = games.first(where: { store.hasFav($0) && $0.isLive }) ?? live.first ?? games.first(where: { store.hasFav($0) && $0.state == "pre" }) ?? upcoming.first ?? finals.first
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    leaguePicker
                    dayPicker
                    if loading && games.isEmpty {
                        ProgressView().frame(maxWidth: .infinity).padding(.top, 60)
                    } else if games.isEmpty {
                        VStack(spacing: 10) {
                            Image(systemName: "calendar.badge.exclamationmark").font(.system(size: 40)).foregroundStyle(DS.dim)
                            Text("No \(league.map { $0.short + " " } ?? "")games \(dayOffset == 0 ? "today" : "on " + date.dayText)").font(.headline)
                            Text("Pick another day or league.").font(.subheadline).foregroundStyle(DS.dim)
                        }
                        .frame(maxWidth: .infinity).padding(.top, 50)
                    } else {
                        if let f = featured {
                            NavigationLink { GameDetailView(game: f) } label: { FeaturedGameCard(game: f) }
                                .buttonStyle(.plain).padding(.horizontal)
                        }
                        gameSection(live.isEmpty ? "" : "Live", live.filter { $0 != featured }, icon: "dot.radiowaves.left.and.right", tint: DS.live)
                        gameSection("Coming up", upcoming.filter { $0 != featured }, icon: "clock")
                        let f = finals.filter { $0 != featured }
                        gameSection("Final", allFinals ? f : Array(f.prefix(4)), icon: "flag.checkered")
                        if f.count > 4 {
                            Button { withAnimation(.easeInOut(duration: 0.25)) { allFinals.toggle() } } label: {
                                Label(allFinals ? "Show fewer" : "Show all \(f.count) finals", systemImage: allFinals ? "chevron.up" : "chevron.down")
                                    .font(.subheadline.weight(.semibold)).padding(.horizontal, 16).padding(.vertical, 10)
                                    .background(.ultraThinMaterial, in: Capsule())
                            }
                            .buttonStyle(.plain).frame(maxWidth: .infinity)
                        }
                    }
                }
                .padding(.bottom, 40)
            }
            .scrollIndicators(.hidden)
            .refreshable { await load() }
            .navigationTitle("Sports")
            .glassBackdrop()
            .task(id: "\(league?.key ?? "all")-\(dayOffset)") { await load() }
            .task(id: "\(league?.key ?? "all")-\(dayOffset)-live") {
                // Keep live scores fresh while the screen is open.
                while !Task.isCancelled {
                    try? await Task.sleep(nanoseconds: 30_000_000_000)
                    if Task.isCancelled { break }
                    if games.contains(where: \.isLive) { await load() }
                }
            }
            .onAppear { if let l = league, !leagues.contains(l) { league = nil } }
        }
    }

    private var leaguePicker: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("All", on: league == nil) { league = nil; allFinals = false }
                ForEach(leagues) { l in
                    Button { league = l; allFinals = false } label: {
                        Text(l.short).font(.subheadline.weight(.bold)).padding(.horizontal, 16).padding(.vertical, 9)
                            .background(league == l ? AnyShapeStyle(Color.primary) : AnyShapeStyle(.ultraThinMaterial), in: Capsule())
                            .foregroundStyle(league == l ? Color(uiColor: .systemBackground) : .primary)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal)
        }
    }

    private func chip(_ title: String, on: Bool, _ tap: @escaping () -> Void) -> some View {
        Button(action: tap) {
            Text(title).font(.subheadline.weight(.bold)).padding(.horizontal, 16).padding(.vertical, 9)
                .background(on ? AnyShapeStyle(Color.primary) : AnyShapeStyle(.ultraThinMaterial), in: Capsule())
                .foregroundStyle(on ? Color(uiColor: .systemBackground) : .primary)
        }
        .buttonStyle(.plain)
    }

    /// Calendar strip: weekday over the date number, today marked.
    private var dayPicker: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(-3...7, id: \.self) { o in
                        let d = Calendar.current.date(byAdding: .day, value: o, to: Date()) ?? Date()
                        let on = dayOffset == o
                        Button { dayOffset = o; allFinals = false } label: {
                            VStack(spacing: 3) {
                                Text(o == 0 ? "TODAY" : d.formatted(.dateTime.weekday(.abbreviated)).uppercased())
                                    .font(.system(size: 10, weight: .bold)).foregroundStyle(on ? Color(uiColor: .systemBackground).opacity(0.8) : DS.dim)
                                Text(d.formatted(.dateTime.day())).font(.system(size: 20, weight: .bold)).monospacedDigit()
                                    .foregroundStyle(on ? Color(uiColor: .systemBackground) : .primary)
                            }
                            .frame(width: 54, height: 58)
                            .background(on ? AnyShapeStyle(Color.primary) : AnyShapeStyle(.ultraThinMaterial), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .id(o)
                    }
                }
                .padding(.horizontal)
            }
            .onAppear { proxy.scrollTo(dayOffset, anchor: .center) }
        }
    }

    @ViewBuilder private func gameSection(_ title: String, _ list: [Game], icon: String, tint: Color = DS.dim) -> some View {
        if !list.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                if !title.isEmpty {
                    Label(title, systemImage: icon).font(.headline).foregroundStyle(.primary)
                        .symbolRenderingMode(.hierarchical)
                        .padding(.horizontal)
                }
                VStack(spacing: 10) {
                    ForEach(list) { g in
                        NavigationLink { GameDetailView(game: g) } label: { GlassScoreCard(game: g, showLeague: league == nil) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private func load() async {
        loading = games.isEmpty
        let picked = league.map { [$0] } ?? leagues
        let day = Sports.day(date)
        // Today also keeps yesterday's games that are still going past midnight.
        let yesterday = dayOffset == 0 ? Sports.day(Calendar.current.date(byAdding: .day, value: -1, to: date) ?? date) : nil
        let g = await withTaskGroup(of: [Game].self) { group -> [Game] in
            for l in picked {
                group.addTask { await Sports.scoreboard(l, dates: day) }
                if let y = yesterday { group.addTask { await Sports.scoreboard(l, dates: y).filter(\.isLive) } }
            }
            var out: [Game] = []
            for await part in group { out += part }
            var seen = Set<String>()
            return out.filter { seen.insert($0.key).inserted }.sorted { $0.start < $1.start }
        }
        if !Task.isCancelled { games = g }
        loading = false
    }
}

extension Color {
    /// "c8102e" or "#c8102e"; nil if unreadable.
    init?(hex: String?) {
        guard var h = hex?.trimmingCharacters(in: .whitespaces), !h.isEmpty else { return nil }
        if h.hasPrefix("#") { h.removeFirst() }
        guard h.count == 6, let v = Int(h, radix: 16) else { return nil }
        self.init(red: Double((v >> 16) & 0xFF) / 255, green: Double((v >> 8) & 0xFF) / 255, blue: Double(v & 0xFF) / 255)
    }
}

/// Status line for a game: LIVE clock, start time, or Final.
private func statusText(_ g: Game) -> String {
    switch g.state {
    case "pre": return g.start.timeText
    case "post": return g.detail.isEmpty ? "Final" : g.detail
    default: return g.detail
    }
}

/// Big card for the top game of the day, washed in both teams' colours.
struct FeaturedGameCard: View {
    let game: Game
    var body: some View {
        let a = Color(hex: game.away.color) ?? DS.accent, h = Color(hex: game.home.color) ?? Color.indigo
        VStack(spacing: 16) {
            HStack(spacing: 8) {
                if game.isLive {
                    HStack(spacing: 5) { Circle().fill(.white).frame(width: 6, height: 6); Text("LIVE") }
                        .font(.caption2.weight(.heavy)).foregroundStyle(.white)
                        .padding(.horizontal, 9).padding(.vertical, 5).background(DS.live, in: Capsule())
                } else {
                    Text(game.state == "pre" ? "UP NEXT" : "FINAL").font(.caption2.weight(.heavy))
                        .padding(.horizontal, 9).padding(.vertical, 5).background(.ultraThinMaterial, in: Capsule())
                }
                Text(game.league.short).font(.caption2.weight(.heavy)).padding(.horizontal, 9).padding(.vertical, 5).background(.ultraThinMaterial, in: Capsule())
                Spacer()
                if let b = game.broadcasts.first { NetworkBadge(name: b) }
            }
            HStack(alignment: .center) {
                side(game.away)
                Spacer(minLength: 4)
                VStack(spacing: 4) {
                    if game.state == "pre" {
                        Text(game.start.timeText).font(.system(size: 30, weight: .heavy)).monospacedDigit()
                        Text(game.start.dayText).font(.caption.weight(.semibold)).opacity(0.8)
                    } else {
                        HStack(spacing: 10) {
                            score(game.away, vs: game.home)
                            Text("–").font(.system(size: 26, weight: .bold)).opacity(0.6)
                            score(game.home, vs: game.away)
                        }
                        Text(statusText(game)).font(.caption.weight(.bold)).foregroundStyle(game.isLive ? Color.white : Color.white.opacity(0.8))
                    }
                }
                Spacer(minLength: 4)
                side(game.home)
            }
        }
        .foregroundStyle(.white)
        .padding(18)
        .background {
            ZStack {
                LinearGradient(colors: [a.opacity(0.9), h.opacity(0.9)], startPoint: .topLeading, endPoint: .bottomTrailing)
                Rectangle().fill(.ultraThinMaterial).opacity(0.35)
                LinearGradient(colors: [.clear, .black.opacity(0.35)], startPoint: .top, endPoint: .bottom)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 26, style: .continuous).strokeBorder(Color.white.opacity(0.2), lineWidth: 0.8))
        .shadow(color: .black.opacity(0.35), radius: 18, y: 10)
    }
    private func side(_ t: Team) -> some View {
        VStack(spacing: 6) {
            Img(url: t.logo, mode: .fit).frame(width: 62, height: 62)
                .padding(8).background(Color.white.opacity(0.14), in: Circle())
            Text(t.short).font(.subheadline.weight(.bold)).lineLimit(1).minimumScaleFactor(0.8)
            if let r = t.record { Text(r).font(.caption2.weight(.semibold)).opacity(0.75) }
        }
        .frame(width: 104)
    }
    private func score(_ t: Team, vs o: Team) -> some View {
        let lost = game.state == "post" && (Int(t.score ?? "") ?? 0) < (Int(o.score ?? "") ?? 0)
        return Text(t.score ?? "0").font(.system(size: 40, weight: .heavy)).monospacedDigit().opacity(lost ? 0.55 : 1)
    }
}

/// Frosted score card: away and home with scores on the left, status and network on the right.
struct GlassScoreCard: View {
    let game: Game
    var showLeague = false
    @EnvironmentObject var store: AppStore
    var body: some View {
        HStack(spacing: 12) {
            if let c = Color(hex: game.isLive ? game.home.color : nil) {
                Capsule().fill(LinearGradient(colors: [Color(hex: game.away.color) ?? c, c], startPoint: .top, endPoint: .bottom)).frame(width: 4)
            }
            VStack(spacing: 10) { line(game.away, vs: game.home); line(game.home, vs: game.away) }
            Rectangle().fill(Color.primary.opacity(0.1)).frame(width: 1).padding(.vertical, 4)
            VStack(alignment: .center, spacing: 6) {
                if showLeague {
                    Text(game.league.short).font(.caption2.weight(.heavy)).foregroundStyle(DS.dim)
                }
                if game.isLive {
                    HStack(spacing: 4) { Circle().fill(DS.live).frame(width: 6, height: 6); Text("LIVE").font(.caption2.weight(.heavy)).foregroundStyle(DS.live) }
                }
                Text(statusText(game)).font(.caption.weight(.bold)).foregroundStyle(game.isLive ? .primary : DS.dim)
                    .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.8)
                if let b = game.broadcasts.first { NetworkBadge(name: b) }
            }
            .frame(width: 86)
        }
        .padding(14)
        .glassCard(18)
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(store.hasFav(game) ? Color.yellow.opacity(0.75) : .clear, lineWidth: 1.5))
    }
    private func line(_ t: Team, vs o: Team) -> some View {
        let lost = game.state == "post" && (Int(t.score ?? "") ?? 0) < (Int(o.score ?? "") ?? 0)
        return HStack(spacing: 10) {
            Img(url: t.logo, mode: .fit).frame(width: 28, height: 28)
            VStack(alignment: .leading, spacing: 1) {
                HStack(spacing: 4) {
                    Text(t.short).font(.subheadline.weight(.semibold)).lineLimit(1)
                    if store.isFavTeam(game.league, t) { Image(systemName: "star.fill").font(.caption2).foregroundStyle(.yellow) }
                }
                if let r = t.record { Text(r).font(.caption2).foregroundStyle(DS.dim) }
            }
            Spacer(minLength: 4)
            if game.state != "pre" {
                Text(t.score ?? "0").font(.title3.weight(.bold)).monospacedDigit().foregroundStyle(lost ? DS.dim : .primary)
            }
        }
        .opacity(lost ? 0.75 : 1)
    }
}

struct GameRow: View {
    let game: Game
    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 8) {
                team(game.away); team(game.home)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 4) {
                Text(game.state == "pre" ? game.start.timeText : game.detail).font(.caption.weight(.semibold))
                    .foregroundStyle(game.isLive ? DS.live : DS.dim)
                if let b = game.broadcasts.first { NetworkBadge(name: b) }
            }
        }
        .padding(.vertical, 4)
    }
    private func team(_ t: Team) -> some View {
        HStack(spacing: 8) {
            Img(url: t.logo, mode: .fit).frame(width: 24, height: 24)
            Text(t.short).font(.subheadline.weight(.semibold))
            if let r = t.record { Text(r).font(.caption2).foregroundStyle(DS.dim) }
            if game.state != "pre" { Text(t.score ?? "").font(.subheadline.weight(.bold)).monospacedDigit() }
        }
    }
}

struct GameDetailView: View {
    let game: Game
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var router: Router
    var body: some View {
        let chans = Sports.channels(for: game, in: catalog.channels, catalog: catalog)
        List {
            Section {
                SpotlightCard(game: game).listRowInsets(EdgeInsets()).listRowBackground(Color.clear).allowsHitTesting(false)
            }
            Section {
                ForEach([game.away, game.home], id: \.abbr) { t in
                    let on = store.isFavTeam(game.league, t)
                    Button { store.toggleFavTeam(game.league, t) } label: {
                        HStack(spacing: 12) {
                            Img(url: t.logo, mode: .fit).frame(width: 28, height: 28)
                            Text(t.name).foregroundStyle(.primary)
                            Spacer()
                            Image(systemName: on ? "star.fill" : "star").foregroundStyle(on ? Color.yellow : DS.dim)
                        }
                    }
                }
            } header: { Text("Favorite teams") } footer: { Text("Favorite teams' games are highlighted and shown first on Home and in Sports.") }
            if !game.broadcasts.isEmpty {
                Section("On TV") { Text(game.broadcasts.joined(separator: " · ")).font(.subheadline) }
            }
            Section(chans.isEmpty ? "No matching channels found" : "Watch on") {
                ForEach(chans) { c in
                    Button { router.play(catalog.liveRequest(c)) } label: { ChannelRow(channel: c) }
                }
            }
        }
        .navigationTitle("\(game.away.abbr) @ \(game.home.abbr)")
        .glassBackdrop()
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Which leagues Home's scores card and Sports show, and in what order (drag the handles).
struct LeaguePicker: View {
    @EnvironmentObject var store: AppStore
    @Environment(\.dismiss) private var dismiss
    @State private var order: [String] = []
    @State private var picked: Set<String> = []
    var body: some View {
        List {
            Section {
                Button("All leagues") { picked = Set(League.all.map(\.key)) }
                Button("None") { picked = [] }
                Button("Reset order") { order = League.all.map(\.key) }
            }
            Section {
                ForEach(order, id: \.self) { k in
                    if let l = League.byKey(k) {
                        Button {
                            if picked.contains(k) { picked.remove(k) } else { picked.insert(k) }
                        } label: {
                            HStack {
                                Image(systemName: picked.contains(k) ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(picked.contains(k) ? DS.accent : DS.dim)
                                Text(l.name).foregroundStyle(.primary)
                                Spacer()
                                Text(l.short).font(.caption).foregroundStyle(DS.dim)
                            }
                        }
                    }
                }
                .onMove { order.move(fromOffsets: $0, toOffset: $1) }
            } header: { Text("Leagues") } footer: { Text("Drag the handles to change the order on Home and in Sports.") }
        }
        .environment(\.editMode, .constant(.active))
        .navigationTitle("Leagues")
        .glassBackdrop()
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Done") {
                    let chosen = order.filter { picked.contains($0) }
                    let isDefault = chosen == League.all.map(\.key)
                    store.homeLeagues = chosen.isEmpty || isDefault ? nil : chosen
                    dismiss()
                }
            }
        }
        .onAppear {
            let saved = store.homeLeagues ?? League.all.map(\.key)
            order = saved + League.all.map(\.key).filter { !saved.contains($0) }
            picked = Set(saved)
        }
    }
}
