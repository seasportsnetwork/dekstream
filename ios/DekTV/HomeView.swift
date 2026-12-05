import SwiftUI

struct HomeView: View {
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var router: Router
    @State private var games: [Game] = []
    @State private var upcoming: [String: [Game]] = [:]
    @State private var topMovies: (Bool, [Vod]) = (false, [])
    @State private var topSeries: (Bool, [Series]) = (false, [])
    @State private var showSettings = false
    @State private var showSearch = false
    @State private var pickLeagues = false
    @State private var league: String? = nil

    private var leagues: [League] { (store.homeLeagues ?? League.all.map(\.key)).compactMap(League.byKey) }
    private var favChannels: [Channel] { store.favorites.compactMap(catalog.channel) }
    private var resumeList: [ResumePoint] { store.resume.values.sorted { $0.updatedAt > $1.updatedAt } }
    private var recentChannels: [Channel] { Array(store.recents.compactMap(catalog.channel).prefix(8)) }

    @State private var heroIndex = 0
    @State private var openFeature: Feature?
    @State private var showFeature = false
    @State private var showCustomize = false
    @State private var showAllGames = false
    @State private var scrolledPastHero = false
    @State private var loadingTop = false
    @State private var loadingScores = false
    private var busyTasks: [String] {
        var t: [String] = []
        if catalog.loading { t.append("Loading channels") }
        if catalog.guideLoading { t.append("Updating guide") }
        if loadingTop { t.append("Loading movies") }
        if loadingScores { t.append("Checking scores") }
        return t
    }

    private var visibleSections: [HomeSection] { store.homeSections.filter { !store.homeHidden.contains($0.rawValue) } }
    private var cinematic: Bool { store.heroStyle == "cinematic" }
    /// Full-screen hero pinned under the status bar: cinematic style with Featured as the first section.
    private var heroOnTop: Bool { cinematic && visibleSections.contains(.featured) && store.showMoviesOnHome && !features.isEmpty }

    /// One Home section, in whatever order the user arranged them.
    @ViewBuilder private func section(_ sec: HomeSection) -> some View {
        switch sec {
        case .quickLinks: if !heroOnTop { quickLinks }
        case .featured: if store.showMoviesOnHome && !features.isEmpty && !heroOnTop { hero(top: 0) }
        case .liveGame:
            if let g = games.first(where: \.isLive) {
                VStack(alignment: .leading, spacing: 12) {
                    SectionHeader(title: "Live now", subtitle: g.league.name)
                    SpotlightCard(game: g).padding(.horizontal)
                }
            }
        case .continueWatching: if !resumeList.isEmpty || !recentChannels.isEmpty { continueRow }
        case .onNow: if !favChannels.isEmpty { favoritesRow }
        case .comingUp: if !favChannels.isEmpty { guideRows }
        case .scores: scoresCard
        case .topSeries: if store.showMoviesOnHome && topSeries.1.count >= 3 { top10Series }
        case .topMovies: if store.showMoviesOnHome && topMovies.1.count >= 3 { top10Movies }
        case .library: if store.showMoviesOnHome && !store.library.isEmpty { libraryRow }
        case .genres: if store.showMoviesOnHome { genresRow }
        }
    }

    /// Hero picks: the top series and movies in the playlist, alternating.
    private var features: [Feature] {
        let s = topSeries.1.prefix(4).enumerated().map { Feature.series($0.element, $0.offset + 1) }
        let m = topMovies.1.prefix(4).enumerated().map { Feature.movie($0.element, $0.offset + 1) }
        var out: [Feature] = []
        for k in 0..<max(s.count, m.count) {
            if k < s.count { out.append(s[k]) }
            if k < m.count { out.append(m[k]) }
        }
        return out
    }

    var body: some View {
        NavigationStack {
          GeometryReader { geo in
            let safeTop = geo.safeAreaInsets.top
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if heroOnTop {
                        hero(top: safeTop)
                            .background(GeometryReader { g in
                                Color.clear.preference(key: HeroBottomKey.self, value: g.frame(in: .global).maxY)
                            })
                    } else {
                        header.padding(.top, safeTop)
                    }
                    LazyVStack(alignment: .leading, spacing: 30) {
                        ForEach(visibleSections) { sec in
                            section(sec)
                        }
                        Button { showCustomize = true } label: {
                            Label("Customize Home", systemImage: "slider.horizontal.3").font(.subheadline.weight(.semibold))
                                .padding(.horizontal, 18).padding(.vertical, 11)
                                .background(.ultraThinMaterial, in: Capsule())
                        }
                        .buttonStyle(.plain)
                        .frame(maxWidth: .infinity)
                        if catalog.loading { ProgressView().frame(maxWidth: .infinity).padding() }
                        if let e = catalog.error { Text(e).foregroundStyle(DS.live).padding(.horizontal) }
                    }
                    .padding(.top, heroOnTop ? 8 : 16)
                    .padding(.bottom, 40)
                }
            }
            .ignoresSafeArea(.container, edges: .top)
            .onPreferenceChange(HeroBottomKey.self) { y in
                let past = y < safeTop + 60
                if past != scrolledPastHero { withAnimation(.easeInOut(duration: 0.2)) { scrolledPastHero = past } }
            }
          }
            .overlay(alignment: .topTrailing) {
                // Search and Settings float over the art (respecting the status bar).
                if heroOnTop {
                    HStack(spacing: 10) {
                        headerButton("magnifyingglass") { showSearch = true }
                        headerButton("gearshape.fill") { showSettings = true }
                    }
                    .padding(.trailing, 20).padding(.top, 6)
                    .opacity(scrolledPastHero ? 0 : 1)
                }
            }
            .scrollIndicators(.hidden)
            .refreshable { await catalog.ensure(store.active, force: true); await loadScores(); await loadTop10() }
            .toolbar(.hidden, for: .navigationBar)
            .overlay(alignment: .top) {
                // Frosted strip behind the status bar so the clock never sits on top of content.
                GeometryReader { g in
                    Rectangle().fill(.ultraThinMaterial)
                        .opacity(heroOnTop && !scrolledPastHero ? 0 : 1)
                        .mask(LinearGradient(colors: [.black, .black, .clear], startPoint: .top, endPoint: .bottom))
                        .frame(height: g.safeAreaInsets.top + 14)
                        .ignoresSafeArea(edges: .top)
                }
                .allowsHitTesting(false)
            }
            .overlay(alignment: .topLeading) {
                // What's loading right now (guide, channels…); fades out when done.
                BusyPill(tasks: busyTasks).padding(.leading, 20).padding(.top, heroOnTop ? 14 : 4)
            }
            .glassBackdrop()
            .navigationDestination(isPresented: $showSearch) { SearchView() }
            .navigationDestination(isPresented: $showFeature) {
                switch openFeature {
                case .movie(let v, _): MovieDetailView(vod: v)
                case .series(let s, _): SeriesDetailView(series: s)
                case nil: EmptyView()
                }
            }
            .sheet(isPresented: $showSettings) { NavigationStack { SettingsView() } }
            .sheet(isPresented: $pickLeagues) { NavigationStack { LeaguePicker() } }
            .sheet(isPresented: $showCustomize) { NavigationStack { CustomizeHomeView() } }
            .task(id: store.homeLeagues) { await loadScores() }
            .task(id: store.active?.id) { await loadTop10() }
            .onAppear { if let f = features[safe: heroIndex] { Ambient.shared.show(f.poster) } }
        }
    }

    // MARK: header

    private var header: some View {
        let h = Calendar.current.component(.hour, from: Date())
        let part = h < 5 ? "Late night" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening"
        let live = games.filter(\.isLive).count
        return HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text(Date().formatted(.dateTime.weekday(.wide).month(.wide).day()).uppercased() + (live > 0 ? " · \(live) LIVE" : ""))
                    .font(.caption.weight(.bold)).kerning(0.8).foregroundStyle(live > 0 ? DS.accent : DS.dim)
                Text(part).font(.system(size: 30, weight: .heavy)).lineLimit(1).minimumScaleFactor(0.7)
            }
            Spacer()
            headerButton("magnifyingglass") { showSearch = true }
            headerButton("gearshape.fill") { showSettings = true }
        }
        .padding(.horizontal, 20)
        .padding(.top, 6)
    }

    private func headerButton(_ icon: String, _ run: @escaping () -> Void) -> some View {
        Button(action: run) {
            Image(systemName: icon).font(.system(size: 17, weight: .semibold)).foregroundStyle(.primary)
                .frame(width: 44, height: 44)
                .background(.ultraThinMaterial, in: Circle())
                .overlay(Circle().strokeBorder(Color.white.opacity(0.14), lineWidth: 0.6))
        }
        .buttonStyle(.plain)
    }

    private var quickLinks: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                quickLink("Live TV", "dot.radiowaves.left.and.right", 1)
                quickLink("Sports", "sportscourt.fill", 2)
                quickLink("Movies & Series", "film.fill", 3)
                quickLink("My Library", "bookmark.fill", 4)
            }
            .padding(.horizontal, 20)
        }
    }

    private func quickLink(_ title: String, _ icon: String, _ tab: Int) -> some View {
        Button { router.tab = tab } label: {
            Label(title, systemImage: icon).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                .padding(.horizontal, 14).padding(.vertical, 9)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().strokeBorder(Color.white.opacity(0.14), lineWidth: 0.6))
        }
        .buttonStyle(.plain)
    }

    // MARK: hero

    private func hero(top: CGFloat) -> some View {
        let list = features
        let style = store.heroStyle
        let dots = HStack(spacing: 7) {
            ForEach(list.indices, id: \.self) { i in
                Capsule().fill(style == "cinematic" ? Color.white.opacity(i == heroIndex ? 1 : 0.85) : (i == heroIndex ? Color.primary : Color.primary.opacity(0.25)))
                    .frame(width: i == heroIndex ? (style == "cinematic" ? 28 : 18) : (style == "cinematic" ? 7 : 6), height: style == "cinematic" ? 7 : 6)
            }
        }
        .animation(.easeInOut(duration: 0.25), value: heroIndex)
        let cinematicHeight = UIScreen.main.bounds.width * 1.2 + top
        return VStack(spacing: 12) {
            TabView(selection: $heroIndex) {
                ForEach(Array(list.enumerated()), id: \.element.id) { i, f in
                    Group {
                        if style == "cinematic" {
                            CinematicHero(feature: f, topInset: top, onOpen: { openFeature = f; showFeature = true })
                        } else {
                            HeroCard(feature: f, landscape: style == "landscape",
                                     saved: store.inLibrary(f.kind, f.itemId),
                                     onOpen: { openFeature = f; showFeature = true },
                                     onPlay: {
                                         if case .movie(let v, _) = f { router.play(catalog.vodRequest(v)) } else { openFeature = f; showFeature = true }
                                     },
                                     onSave: { store.toggleLibrary(f.saved) })
                                .padding(.horizontal, 24)
                        }
                    }
                    .tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: style == "cinematic" ? cinematicHeight : style == "poster" ? 540 : 400)
            .overlay(alignment: .bottom) { if style == "cinematic" { dots.padding(.bottom, 14) } }
            if style != "cinematic" { dots }
        }
        .onChange(of: heroIndex) { i in if let f = list[safe: i] { Ambient.shared.show(f.poster) } }
        .task(id: list.count) {
            if let f = list.first, Ambient.shared.image == nil || heroIndex == 0 { Ambient.shared.show(f.poster) }
            // Gently moves to the next pick every few seconds.
            while !Task.isCancelled, list.count > 1 {
                try? await Task.sleep(nanoseconds: 7_000_000_000)
                if Task.isCancelled { break }
                withAnimation(.easeInOut(duration: 0.5)) { heroIndex = (heroIndex + 1) % list.count }
            }
        }
    }

    private var spotlight: Game? { games.first(where: \.isLive) ?? games.first { $0.state == "pre" } }

    // MARK: scores

    private var scoresCard: some View {
        let today = Dictionary(grouping: games, by: { $0.league.key })
        let shownLeagues = leagues.filter { league == nil || $0.key == league }
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Scores").font(.title3.weight(.bold))
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 4) {
                        tab("All", league == nil) { league = nil }
                        ForEach(leagues) { l in tab(l.short, league == l.key) { league = l.key; showAllGames = false } }
                    }
                }
                Button { pickLeagues = true } label: { Image(systemName: "slider.horizontal.3") }.tint(DS.dim)
            }
            ForEach(shownLeagues) { l in
                let t = today[l.key] ?? []
                let next = upcoming[l.key] ?? []
                if !t.isEmpty || !next.isEmpty || league != nil {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(label(l, today: t, next: next)).font(.caption.weight(.bold)).foregroundStyle(DS.dim)
                        let list = store.favFirst(t.isEmpty ? Array(next.prefix(league == nil ? 2 : 20)) : t)
                        if league == nil {
                            // All leagues: one sliding row per league.
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(list) { g in
                                        NavigationLink { GameDetailView(game: g) } label: { MiniScore(game: g) }.buttonStyle(.plain)
                                    }
                                }
                            }
                        } else {
                            // One league: games stacked down the card.
                            let shown = showAllGames ? list : Array(list.prefix(6))
                            VStack(spacing: 8) {
                                LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                                    ForEach(shown) { g in
                                        NavigationLink { GameDetailView(game: g) } label: { GridScore(game: g) }.buttonStyle(.plain)
                                    }
                                }
                                if list.count > 6 {
                                    Button { withAnimation(.easeInOut(duration: 0.25)) { showAllGames.toggle() } } label: {
                                        Label(showAllGames ? "Show fewer" : "Show all \(list.count) games", systemImage: showAllGames ? "chevron.up" : "chevron.down")
                                            .font(.footnote.weight(.semibold)).frame(maxWidth: .infinity).padding(.vertical, 8)
                                    }
                                    .buttonStyle(.plain).foregroundStyle(DS.accent)
                                }
                            }
                        }
                    }
                }
            }
            if games.isEmpty && upcoming.values.allSatisfy(\.isEmpty) {
                Text("No games today").font(.footnote).foregroundStyle(DS.dim)
            }
        }
        .padding(14)
        .glassCard(18)
        .padding(.horizontal)
    }

    private func label(_ l: League, today t: [Game], next: [Game]) -> String {
        let p = league == nil ? l.short + " · " : ""
        if !t.isEmpty {
            if t.contains(where: \.isLive) { return p + "Live now" }
            if t.allSatisfy({ $0.state == "post" }) { return p + "Final · " + (t.first?.start.dayText ?? "") }
            return p + (t.first { $0.state != "post" }?.start.dayText ?? "Today")
        }
        if let n = next.first { return p + (league == nil ? "" : "No games today · Next ") + n.start.dayText }
        return p + "No games this week"
    }

    private func tab(_ title: String, _ on: Bool, _ run: @escaping () -> Void) -> some View {
        Button(action: run) {
            VStack(spacing: 3) {
                Text(title).font(.caption.weight(on ? .bold : .medium)).foregroundStyle(on ? .primary : DS.dim)
                Capsule().fill(on ? DS.accent : .clear).frame(width: 14, height: 2)
            }
            .padding(.horizontal, 6)
        }
        .buttonStyle(.plain)
    }

    private func loadScores() async {
        loadingScores = true; defer { loadingScores = false }
        let ls = leagues
        games = await Sports.today(ls)
        let have = Set(games.map(\.league.key))
        var up: [String: [Game]] = [:]
        await withTaskGroup(of: (String, [Game]).self) { g in
            for l in ls where !have.contains(l.key) { g.addTask { (l.key, await Sports.next(l)) } }
            for await (k, v) in g { up[k] = v }
        }
        upcoming = up
    }

    private func loadTop10() async {
        guard store.active != nil else { return }
        // Show the last Top 10 straight away; the fresh one replaces it when ready.
        if topMovies.1.isEmpty && topSeries.1.isEmpty, let saved = Top10Cache.load(source: store.active?.id) {
            topMovies = saved.movies; topSeries = saved.series
        }
        loadingTop = true; defer { loadingTop = false }
        await catalog.ensure(store.active)
        async let pm = TMDB.popular(tv: false)
        async let ps = TMDB.popular(tv: true)
        let (m, s) = await (pm, ps)
        let vods = await catalog.allVods(), series = await catalog.allSeries()
        let tm = await Task.detached { matchPopular(m.titles, vods, limit: 10, name: { $0.name }, hasArt: { $0.poster != nil }) }.value
        let ts = await Task.detached { matchPopular(s.titles, series, limit: 10, name: { $0.name }, hasArt: { $0.cover != nil }) }.value
        // An empty result (e.g. offline) keeps what's on screen.
        if !tm.isEmpty { topMovies = (m.thisWeek, tm) }
        if !ts.isEmpty { topSeries = (s.thisWeek, ts) }
        Top10Cache.save(source: store.active?.id, movies: topMovies, series: topSeries)
        if Ambient.shared.image == nil { Ambient.shared.show(ts.first?.cover ?? tm.first?.poster ?? resumeList.first?.poster) }
    }

    // MARK: rows

    private var channelsRow: some View {
        let list = favChannels.isEmpty ? store.recents.compactMap(catalog.channel) : favChannels
        return VStack(alignment: .leading, spacing: 10) {
            SectionHeader(title: favChannels.isEmpty ? "Recently watched" : "Your channels", subtitle: "What's on right now")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(list) { c in
                        Button { router.play(catalog.liveRequest(c)) } label: { NowCard(channel: c) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var continueRow: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Continue watching")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 14) {
                    ForEach(recentChannels.prefix(3)) { c in
                        Button { router.play(catalog.liveRequest(c)) } label: { LiveWideCard(channel: c) }.buttonStyle(.plain)
                    }
                    ForEach(resumeList) { p in
                        Button {
                            router.play(PlayRequest(url: p.url, title: p.title, subtitle: p.subtitle, isLive: false, resumeKey: p.key, poster: p.poster, startAt: p.position))
                        } label: { ResumeWideCard(point: p) }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button { router.play(PlayRequest(url: p.url, title: p.title, subtitle: p.subtitle, isLive: false, resumeKey: p.key, poster: p.poster, startAt: p.position)) } label: { Label("Resume", systemImage: "play.fill") }
                            Button { router.play(PlayRequest(url: p.url, title: p.title, subtitle: p.subtitle, isLive: false, resumeKey: p.key, poster: p.poster, startAt: 0)) } label: { Label("Start over", systemImage: "gobackward") }
                            Button(role: .destructive) { store.removeResume(p.key) } label: { Label("Remove from row", systemImage: "trash") }
                        }
                    }
                    ForEach(recentChannels.dropFirst(3)) { c in
                        Button { router.play(catalog.liveRequest(c)) } label: { LiveWideCard(channel: c) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var guideRows: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Coming up", subtitle: "On your channels", action: ("Guide", { router.tab = 1 }))
            VStack(spacing: 10) {
                ForEach(favChannels.prefix(5)) { c in
                    Button { router.play(catalog.liveRequest(c)) } label: { GuideStrip(channel: c) }.buttonStyle(.plain)
                }
            }
            .padding(.horizontal)
        }
    }

    private var favoritesRow: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "On now", subtitle: "Your channels", action: ("All channels", { router.tab = 1 }))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(favChannels) { c in
                        Button { router.play(catalog.liveRequest(c)) } label: { FavChannelCard(channel: c) }.buttonStyle(.plain)
                            .contextMenu { Button(role: .destructive) { store.toggleFavorite(c) } label: { Label("Remove from favorites", systemImage: "heart.slash") } }
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var libraryRow: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeader(title: "My Library", subtitle: "Saved to watch later")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(store.sortedLibrary) { t in
                        NavigationLink { titleDestination(t) } label: {
                            PosterCard(title: cleanTitle(t.name), image: t.poster, progress: t.kind == "movie" ? store.resume["vod:\(t.itemId)"]?.fraction : nil)
                        }
                        .buttonStyle(.plain)
                        .contextMenu { Button(role: .destructive) { store.toggleLibrary(t) } label: { Label("Remove from My Library", systemImage: "minus.circle") } }
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var genresRow: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeader(title: "Genres", subtitle: "Browse your playlist by genre")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(Array(Genre.all.enumerated()), id: \.element.id) { i, g in
                        NavigationLink { GenreView(genre: g) } label: { GenreTile(name: g.name, index: i) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var top10Movies: some View {
        VStack(alignment: .leading, spacing: 10) {
            Top10Header(kind: "Movies", thisWeek: topMovies.0)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(Array(topMovies.1.enumerated()), id: \.element.id) { i, v in
                        NavigationLink { MovieDetailView(vod: v) } label: { RankedTile(rank: i + 1, title: cleanTitle(v.name), image: v.poster) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var top10Series: some View {
        VStack(alignment: .leading, spacing: 10) {
            Top10Header(kind: "Series", thisWeek: topSeries.0)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(Array(topSeries.1.enumerated()), id: \.element.id) { i, s in
                        NavigationLink { SeriesDetailView(series: s) } label: { RankedTile(rank: i + 1, title: cleanTitle(s.name), image: s.cover) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }
}

@ViewBuilder func titleDestination(_ t: SavedTitle) -> some View {
    if t.kind == "movie" { MovieDetailView(vod: t.vod) } else { SeriesDetailView(series: t.series) }
}

struct SpotlightCard: View {
    let game: Game
    var body: some View {
        NavigationLink { GameDetailView(game: game) } label: {
            VStack(spacing: 12) {
                HStack {
                    Text(game.isLive ? "LIVE" : game.start.dayText + " · " + game.start.timeText)
                        .font(.caption2.weight(.bold)).padding(.horizontal, 8).padding(.vertical, 4)
                        .background(game.isLive ? Color.yellow : Color.black.opacity(0.35), in: Capsule())
                        .foregroundStyle(game.isLive ? .black : .white)
                    Text(game.league.short).font(.caption2.weight(.bold)).padding(.horizontal, 8).padding(.vertical, 4).background(Color.black.opacity(0.35), in: Capsule())
                    Spacer()
                }
                HStack {
                    teamView(game.away)
                    Spacer()
                    VStack(spacing: 2) {
                        Text(game.state == "pre" ? game.start.timeText : "\(game.away.score ?? "0") – \(game.home.score ?? "0")")
                            .font(.system(size: 30, weight: .black)).monospacedDigit()
                        Text(game.detail).font(.caption).opacity(0.85)
                    }
                    Spacer()
                    teamView(game.home)
                }
                if let b = game.broadcasts.first { NetworkBadge(name: b) }
            }
            .foregroundStyle(.white)
            .padding(18)
            .background(LinearGradient(colors: [Color(red: 0.94, green: 0.25, blue: 0.3), Color(red: 0.55, green: 0.12, blue: 0.35)], startPoint: .topLeading, endPoint: .bottomTrailing),
                        in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        }
        .buttonStyle(.plain)
    }
    private func teamView(_ t: Team) -> some View {
        VStack(spacing: 6) {
            Img(url: t.logo, mode: .fit).frame(width: 54, height: 54)
            Text(t.short).font(.subheadline.weight(.bold)).lineLimit(1)
            if let r = t.record { Text(r).font(.caption2).opacity(0.8) }
        }
        .frame(width: 100)
    }
}

/// Compact score card for the two-across grid: status and network on top, teams and scores below.
struct GridScore: View {
    let game: Game
    @EnvironmentObject var store: AppStore
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Text(game.state == "pre" ? game.start.timeText : game.detail)
                    .font(.caption2.weight(.bold)).foregroundStyle(game.isLive ? DS.live : DS.dim).lineLimit(1).minimumScaleFactor(0.8)
                Spacer(minLength: 2)
                if let b = game.broadcasts.first { NetworkBadge(name: b) }
            }
            row(game.away); row(game.home)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(store.hasFav(game) ? Color.yellow.opacity(0.75) : .clear, lineWidth: 1.5))
    }
    private func row(_ t: Team) -> some View {
        let lead = game.state == "post" && (Int(t.score ?? "") ?? 0) > (Int((t.abbr == game.home.abbr ? game.away : game.home).score ?? "") ?? 0)
        return HStack(spacing: 6) {
            Img(url: t.logo, mode: .fit).frame(width: 18, height: 18)
            Text(t.abbr).font(.caption.weight(.bold)).lineLimit(1)
            Spacer(minLength: 2)
            if game.state != "pre" {
                Text(t.score ?? "").font(.subheadline.weight(.bold)).monospacedDigit()
                    .foregroundStyle(game.state == "post" && !lead ? DS.dim : .primary)
            }
        }
    }
}

struct MiniScore: View {
    let game: Game
    var full = false
    @EnvironmentObject var store: AppStore
    var body: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 5) {
                row(game.away); row(game.home)
            }
            if full { Spacer(minLength: 0) }
            VStack(alignment: .trailing, spacing: 3) {
                Text(game.state == "pre" ? game.start.timeText : game.detail).font(.caption2.weight(.semibold))
                    .foregroundStyle(game.isLive ? DS.live : DS.dim).lineLimit(1)
                if let b = game.broadcasts.first { NetworkBadge(name: b) }
            }
            .frame(width: 78, alignment: .trailing)
        }
        .padding(full ? 12 : 10)
        .frame(maxWidth: full ? .infinity : nil)
        .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(store.hasFav(game) ? Color.yellow.opacity(0.75) : .clear, lineWidth: 1.5))
    }
    private func row(_ t: Team) -> some View {
        HStack(spacing: 6) {
            Img(url: t.logo, mode: .fit).frame(width: 18, height: 18)
            Text(t.abbr).font(.caption.weight(.bold)).frame(width: 40, alignment: .leading)
            if game.state != "pre" { Text(t.score ?? "").font(.caption.weight(.bold)).monospacedDigit() }
        }
    }
}

struct NowCard: View {
    let channel: Channel
    @EnvironmentObject var catalog: Catalog
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                ChannelLogo(url: channel.icon, size: 38)
                VStack(alignment: .leading, spacing: 2) {
                    Text(channel.name).font(.caption.weight(.bold)).lineLimit(1)
                    Text("● LIVE").font(.system(size: 9, weight: .bold)).foregroundStyle(DS.live)
                }
            }
            Text(catalog.now(channel)?.title ?? " ").font(.caption).lineLimit(1).foregroundStyle(DS.dim)
            ProgressView(value: catalog.now(channel)?.progress ?? 0).tint(DS.accent)
        }
        .padding(12)
        .frame(width: 220)
        .glassCard(14)
    }
}

struct GenreTile: View {
    let name: String
    let index: Int
    private static let colors: [Color] = [.red, .orange, .cyan, .green, .purple, .pink]
    var body: some View {
        let c = Self.colors[index % Self.colors.count]
        VStack(alignment: .leading, spacing: 2) {
            Text("GENRE").font(.system(size: 9, weight: .bold)).foregroundStyle(.white.opacity(0.75))
            Text(name).font(.headline.weight(.bold)).foregroundStyle(.white)
        }
        .padding(12)
        .frame(width: 150, height: 70, alignment: .bottomLeading)
        .background(LinearGradient(colors: [c.opacity(0.9), c.opacity(0.45)], startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

struct Top10Header: View {
    let kind: String
    let thisWeek: Bool
    var body: some View {
        HStack(spacing: 10) {
            VStack(spacing: 0) {
                Text("TOP").font(.system(size: 8, weight: .black))
                Text("10").font(.system(size: 15, weight: .black))
            }
            .foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 3)
            .background(Color(red: 0.9, green: 0.04, blue: 0.08), in: RoundedRectangle(cornerRadius: 5))
            VStack(alignment: .leading, spacing: 1) {
                Text("\(kind) \(thisWeek ? "this week" : "right now")").font(.title3.weight(.bold))
                Text("Most popular in your playlist").font(.footnote).foregroundStyle(DS.dim)
            }
        }
        .padding(.horizontal)
    }
}

struct RankedTile: View {
    let rank: Int
    let title: String
    let image: String?
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .bottomLeading) {
                Text("\(rank)")
                    .font(.system(size: 110, weight: .black)).kerning(-8)
                    .foregroundStyle(LinearGradient(colors: [Color.white.opacity(0.42), Color.white.opacity(0.08)], startPoint: .top, endPoint: .bottom))
                    .offset(y: 18)
                Img(url: image).frame(width: 106, height: 159).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .padding(.leading, rank >= 10 ? 74 : 44)
            }
            .frame(height: 159, alignment: .bottom)
            Text(title).font(.caption.weight(.medium)).lineLimit(1).frame(width: 106, alignment: .leading).padding(.leading, rank >= 10 ? 74 : 44)
        }
    }
}

// MARK: - Home cards

/// Channel logo, whole and centred, over a soft colour glow taken from the logo itself.
/// Built on a fixed clear box so the logo can never be blown up and cropped.
struct LogoArt: View {
    let url: String?
    var scale: CGFloat = 0.62
    var body: some View {
        GeometryReader { g in
            Color(white: 0.14)
                .overlay { Img(url: url).blur(radius: 34).opacity(0.7) }
                .overlay { LinearGradient(colors: [.black.opacity(0.05), .black.opacity(0.35)], startPoint: .top, endPoint: .bottom) }
                .overlay {
                    Img(url: url, mode: .fit)
                        .frame(maxWidth: g.size.width * scale, maxHeight: g.size.height * 0.55)
                        .shadow(color: .black.opacity(0.35), radius: 10, y: 4)
                }
                .frame(width: g.size.width, height: g.size.height)
                .clipped()
        }
    }
}

struct LiveWideCard: View {
    let channel: Channel
    @EnvironmentObject var catalog: Catalog
    var body: some View {
        let now = catalog.now(channel)
        VStack(alignment: .leading, spacing: 8) {
            ZStack(alignment: .bottom) {
                LogoArt(url: channel.icon)
                if let p = now {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Color.white.opacity(0.35))
                            Capsule().fill(Color.white).frame(width: (g.size.width) * p.progress)
                        }
                    }
                    .frame(height: 5).padding(.horizontal, 14).padding(.bottom, 12)
                }
                HStack { Spacer(); Text("LIVE").font(.system(size: 10, weight: .heavy)).foregroundStyle(.white)
                    .padding(.horizontal, 6).padding(.vertical, 3).background(DS.live, in: RoundedRectangle(cornerRadius: 4)) }
                    .frame(maxHeight: .infinity, alignment: .top).padding(10)
            }
            .frame(width: 250, height: 141)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(cleanTitle(channel.name)).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text(now.map { "\($0.title) · until \($0.end.timeText)" } ?? "Live TV").font(.footnote).foregroundStyle(DS.dim).lineLimit(1)
            }
            .frame(width: 250, alignment: .leading).padding(.leading, 4)
        }
        .task(id: channel.streamId) { await catalog.ensureShort(channel) }
    }
}

struct ResumeWideCard: View {
    let point: ResumePoint
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ZStack(alignment: .bottom) {
                Img(url: point.poster).frame(width: 250, height: 141).clipped()
                LinearGradient(colors: [.clear, .black.opacity(0.55)], startPoint: .center, endPoint: .bottom)
                GeometryReader { g in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color.white.opacity(0.35))
                        Capsule().fill(Color.white).frame(width: g.size.width * point.fraction)
                    }
                }
                .frame(height: 5).padding(.horizontal, 14).padding(.bottom, 12)
            }
            .frame(width: 250, height: 141)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(cleanTitle(point.title)).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text(point.subtitle ?? remaining).font(.footnote).foregroundStyle(DS.dim).lineLimit(1)
            }
            .frame(width: 250, alignment: .leading).padding(.leading, 4)
        }
    }
    private var remaining: String {
        let left = max(0, point.duration - point.position)
        guard point.duration > 0 else { return "Movie" }
        let m = Int(left / 60)
        return m >= 60 ? "\(m / 60)h \(m % 60)m left" : "\(m)m left"
    }
}

/// One channel in the TV Guide strip: logo, what's on now (with progress), what's next.
struct GuideStrip: View {
    let channel: Channel
    @EnvironmentObject var catalog: Catalog
    var body: some View {
        let now = catalog.now(channel), next = catalog.next(channel)
        HStack(spacing: 8) {
            LogoArt(url: channel.icon, scale: 0.75).frame(width: 96, height: 60).clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            ZStack(alignment: .leading) {
                GeometryReader { g in
                    Rectangle().fill(Color.white.opacity(0.07)).frame(width: g.size.width * (now?.progress ?? 0))
                }
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(cleanTitle(channel.name)).lineLimit(1)
                        if let p = now { Text(p.start.timeText).monospacedDigit() }
                    }
                    .font(.caption.weight(.semibold)).foregroundStyle(DS.dim)
                    Text(now?.title ?? "Live now").font(.subheadline.weight(.semibold)).lineLimit(1)
                }
                .padding(.horizontal, 12)
            }
            .frame(maxWidth: .infinity, minHeight: 60, maxHeight: 60, alignment: .leading)
            .background(Color(red: 0.13, green: 0.24, blue: 0.22).opacity(0.75), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            if let n = next {
                VStack(alignment: .leading, spacing: 3) {
                    Text(n.start.timeText).font(.caption.weight(.semibold)).foregroundStyle(DS.dim).monospacedDigit()
                    Text(n.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                }
                .padding(.horizontal, 10)
                .frame(width: 112, height: 60, alignment: .leading)
                .background(Color(red: 0.25, green: 0.13, blue: 0.24).opacity(0.75), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
        }
        .task(id: channel.streamId) { await catalog.ensureShort(channel) }
    }
}

struct FavChannelCard: View {
    let channel: Channel
    @EnvironmentObject var catalog: Catalog
    var body: some View {
        let now = catalog.now(channel)
        VStack(alignment: .leading, spacing: 0) {
            LogoArt(url: channel.icon).frame(width: 220, height: 118)
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Rectangle().fill(Color.white.opacity(0.2))
                    Rectangle().fill(Color.white).frame(width: g.size.width * (now?.progress ?? 0))
                }
            }
            .frame(height: 4)
            VStack(alignment: .leading, spacing: 2) {
                Text(cleanTitle(channel.name)).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text(now?.title ?? "Live now").font(.footnote).foregroundStyle(DS.dim).lineLimit(1)
            }
            .padding(12)
            .frame(width: 220, alignment: .leading)
        }
        .frame(width: 220)
        .glassCard(18)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .task(id: channel.streamId) { await catalog.ensureShort(channel) }
    }
}

// MARK: - Hero

enum Feature: Identifiable, Hashable {
    case movie(Vod, Int)
    case series(Series, Int)
    var id: String { switch self { case .movie(let v, _): return "m\(v.streamId)"; case .series(let s, _): return "s\(s.seriesId)" } }
    var title: String { switch self { case .movie(let v, _): return cleanTitle(v.name); case .series(let s, _): return cleanTitle(s.name) } }
    var poster: String? { switch self { case .movie(let v, _): return v.poster; case .series(let s, _): return s.cover } }
    var rank: Int { switch self { case .movie(_, let r), .series(_, let r): return r } }
    var kind: String { if case .movie = self { return "movie" } else { return "series" } }
    var itemId: Int { switch self { case .movie(let v, _): return v.streamId; case .series(let s, _): return s.seriesId } }
    var saved: SavedTitle { switch self { case .movie(let v, _): return SavedTitle.of(v); case .series(let s, _): return SavedTitle.of(s) } }
    var detail: String? {
        switch self {
        case .movie(let v, _): return v.rating.flatMap { Double($0) }.flatMap { $0 > 0 ? String(format: "★ %.1f", $0) : nil }
        case .series(let s, _):
            let parts = [s.releaseDate.map { String($0.prefix(4)) }, s.genre?.components(separatedBy: CharacterSet(charactersIn: ",/&")).first?.trimmingCharacters(in: .whitespaces)]
            return parts.compactMap { $0?.nilIfBlank }.joined(separator: " · ").nilIfBlank
        }
    }
}

/// Big poster card at the top of Home: rank, title, Play and My Library.
struct HeroCard: View {
    let feature: Feature
    var landscape = true
    @State private var backdrop: String?
    let saved: Bool
    let onOpen: () -> Void
    let onPlay: () -> Void
    let onSave: () -> Void
    var body: some View {
        Group {
            if landscape { landscapeBody } else { posterBody }
        }
        .task(id: feature.id) {
            guard landscape, backdrop == nil else { return }
            // Wide art from TMDB when a key is set; otherwise the poster is shown over its own blur.
            let tv = feature.kind == "series"
            let ex = await TMDB.extras(tv: tv, tmdbId: nil, title: feature.title, year: nil)
            backdrop = ex?.backdrop
        }
    }

    /// Wide card: 16:9 art, title and buttons over a dark fade at the bottom.
    private var landscapeBody: some View {
        let shape = RoundedRectangle(cornerRadius: 26, style: .continuous)
        return VStack(spacing: 0) {
            Color.clear
                .aspectRatio(16 / 9, contentMode: .fit)
                .overlay {
                    if let b = backdrop { Img(url: b) } else {
                        ZStack {
                            Img(url: feature.poster).blur(radius: 30).opacity(0.8)
                            HStack { Img(url: feature.poster).aspectRatio(2 / 3, contentMode: .fit).clipShape(RoundedRectangle(cornerRadius: 10)).padding(14); Spacer() }
                        }
                    }
                }
                .overlay(LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .center, endPoint: .bottom))
                .overlay(alignment: .bottomLeading) {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            VStack(spacing: -2) { Text("TOP").font(.system(size: 6, weight: .black)); Text("10").font(.system(size: 11, weight: .black)) }
                                .foregroundStyle(.white).frame(width: 22, height: 22)
                                .background(Color(red: 0.9, green: 0.04, blue: 0.08), in: RoundedRectangle(cornerRadius: 4))
                            Text("#\(feature.rank) in \(feature.kind == "movie" ? "Movies" : "Series") today").font(.caption.weight(.bold)).foregroundStyle(.white)
                        }
                        Text(feature.title).font(.system(size: 22, weight: .heavy)).foregroundStyle(.white).lineLimit(2).minimumScaleFactor(0.7)
                        if let d = feature.detail { Text(d).font(.caption.weight(.medium)).foregroundStyle(.white.opacity(0.75)) }
                    }
                    .padding(14)
                }
                .clipped()
            HStack(spacing: 10) {
                Button(action: onPlay) {
                    Label(feature.kind == "movie" ? "Play" : "Episodes", systemImage: feature.kind == "movie" ? "play.fill" : "list.bullet")
                        .font(.subheadline.weight(.bold)).foregroundStyle(.black)
                        .frame(maxWidth: .infinity).frame(height: 44)
                        .background(Color.white, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                Button(action: onSave) {
                    Label("My Library", systemImage: saved ? "checkmark" : "plus")
                        .font(.subheadline.weight(.bold)).foregroundStyle(.white)
                        .frame(maxWidth: .infinity).frame(height: 44)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }
            .buttonStyle(.plain)
            .padding(12)
        }
        .glassCard(26)
        .clipShape(shape)
        .overlay(shape.strokeBorder(Color.white.opacity(0.14), lineWidth: 0.8))
        .shadow(color: .black.opacity(0.4), radius: 18, y: 10)
        .contentShape(shape)
        .onTapGesture(perform: onOpen)
        .padding(.vertical, 14)
    }

    @ViewBuilder private var posterBody: some View {
        let shape = RoundedRectangle(cornerRadius: 28, style: .continuous)
        Color.clear
            .overlay { Img(url: feature.poster) }
            .overlay {
                LinearGradient(stops: [.init(color: .clear, location: 0.45), .init(color: .black.opacity(0.92), location: 1)],
                               startPoint: .top, endPoint: .bottom)
            }
            .overlay(alignment: .bottom) {
                VStack(spacing: 12) {
                    HStack(spacing: 8) {
                        VStack(spacing: -2) {
                            Text("TOP").font(.system(size: 7, weight: .black))
                            Text("10").font(.system(size: 13, weight: .black))
                        }
                        .foregroundStyle(.white).frame(width: 26, height: 26)
                        .background(Color(red: 0.9, green: 0.04, blue: 0.08), in: RoundedRectangle(cornerRadius: 4))
                        Text("#\(feature.rank) in \(feature.kind == "movie" ? "Movies" : "Series") today").font(.subheadline.weight(.bold)).foregroundStyle(.white)
                    }
                    Text(feature.title).font(.system(size: 26, weight: .heavy)).foregroundStyle(.white)
                        .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.7)
                    if let d = feature.detail { Text(d).font(.footnote.weight(.medium)).foregroundStyle(.white.opacity(0.75)) }
                    HStack(spacing: 10) {
                        Button(action: onPlay) {
                            Label(feature.kind == "movie" ? "Play" : "Episodes", systemImage: feature.kind == "movie" ? "play.fill" : "list.bullet")
                                .font(.headline).foregroundStyle(.black)
                                .frame(maxWidth: .infinity).frame(height: 48)
                                .background(Color.white, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        Button(action: onSave) {
                            Label("My Library", systemImage: saved ? "checkmark" : "plus")
                                .font(.headline).foregroundStyle(.white)
                                .frame(maxWidth: .infinity).frame(height: 48)
                                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                    }
                    .buttonStyle(.plain)
                }
                .padding(18)
            }
            .clipShape(shape)
            .overlay(shape.strokeBorder(Color.white.opacity(0.14), lineWidth: 0.8))
            .shadow(color: .black.opacity(0.45), radius: 22, y: 12)
            .contentShape(shape)
            .onTapGesture(perform: onOpen)
            .padding(.vertical, 14)
    }
}

private struct HeroBottomKey: PreferenceKey {
    static var defaultValue: CGFloat = .greatestFiniteMagnitude
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = min(value, nextValue()) }
}

/// Full-bleed featured page: poster to the edges, title logo, genre line and View Details.
struct CinematicHero: View {
    let feature: Feature
    var topInset: CGFloat = 0
    let onOpen: () -> Void
    @State private var logo: String?
    @State private var art: String?
    @State private var meta: [String] = []

    private var fallbackMeta: [String] {
        var m = [feature.kind == "movie" ? "Movie" : "Series"]
        if let d = feature.detail { m += d.components(separatedBy: " · ").filter { !$0.hasPrefix("★") } }
        return m
    }

    var body: some View {
        Color.clear
            .overlay { Img(url: art ?? feature.poster).allowsHitTesting(false).animation(.easeOut(duration: 0.3), value: art) }
            .clipped()
            // Darken behind the text, then fade the art into the page.
            .overlay(LinearGradient(stops: [.init(color: .black.opacity(0.35), location: 0), .init(color: .clear, location: 0.18),
                                            .init(color: .clear, location: 0.45), .init(color: .black.opacity(0.65), location: 0.82)],
                                    startPoint: .top, endPoint: .bottom))
            .mask(LinearGradient(stops: [.init(color: .black, location: 0), .init(color: .black, location: 0.84), .init(color: .clear, location: 1)],
                                 startPoint: .top, endPoint: .bottom))
            .overlay(alignment: .bottom) {
                VStack(spacing: 14) {
                    // Only over text-free art: the regular poster already has the title printed on it.
                    if art != nil {
                    Group {
                        if let l = logo {
                            Img(url: l, mode: .fit).frame(maxWidth: 260, maxHeight: 110)
                        } else {
                            Text(feature.title).font(.system(size: 38, weight: .bold, design: .serif)).foregroundStyle(.white)
                                .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.6)
                                .padding(.horizontal, 30)
                        }
                    }
                    .shadow(color: .black.opacity(0.5), radius: 10, y: 4)
                    }
                    Text((meta.isEmpty ? fallbackMeta : meta).joined(separator: "  •  "))
                        .font(.system(size: 15, weight: .semibold)).foregroundStyle(.white.opacity(0.95))
                        .shadow(color: .black.opacity(0.5), radius: 6)
                    Button(action: onOpen) {
                        Text("View Details").font(.system(size: 17, weight: .bold)).foregroundStyle(.black)
                            .padding(.horizontal, 26).frame(height: 40)
                            .background(Color.white.opacity(0.96), in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.bottom, 44)
            }
            .contentShape(Rectangle())
            .onTapGesture(perform: onOpen)
            .task(id: feature.id) {
                let tv = feature.kind == "series"
                async let a = TMDB.heroArt(tv: tv, title: feature.title)
                async let ex = TMDB.extras(tv: tv, tmdbId: nil, title: feature.title, year: nil)
                let (h, e) = await (a, ex)
                logo = h.logo
                art = h.poster
                if let e {
                    var m = [tv ? "Series" : "Movie"]
                    if let g = e.genres.first { m.append(g) }
                    if let y = e.year { m.append(y) }
                    meta = m
                }
            }
    }
}

extension Array {
    subscript(safe i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}

// MARK: - Customize Home

enum HomeSection: String, CaseIterable, Identifiable {
    case quickLinks, featured, liveGame, continueWatching, onNow, comingUp, scores, topSeries, topMovies, library, genres
    var id: String { rawValue }
    var title: String {
        switch self {
        case .quickLinks: return "Quick links"
        case .featured: return "Featured movies & series"
        case .liveGame: return "Live game"
        case .continueWatching: return "Continue watching"
        case .onNow: return "On now (your channels)"
        case .comingUp: return "Coming up (now & next)"
        case .scores: return "Scores"
        case .topSeries: return "Top 10 series"
        case .topMovies: return "Top 10 movies"
        case .library: return "My Library"
        case .genres: return "Genres"
        }
    }
    var icon: String {
        switch self {
        case .quickLinks: return "square.grid.2x2.fill"
        case .featured: return "star.fill"
        case .liveGame: return "dot.radiowaves.left.and.right"
        case .continueWatching: return "play.circle.fill"
        case .onNow: return "tv.fill"
        case .comingUp: return "calendar"
        case .scores: return "sportscourt.fill"
        case .topSeries: return "rectangle.stack.fill"
        case .topMovies: return "film.fill"
        case .library: return "bookmark.fill"
        case .genres: return "theatermasks.fill"
        }
    }
}

/// Turn Home sections on or off and drag them into any order.
struct CustomizeHomeView: View {
    @EnvironmentObject var store: AppStore
    @Environment(\.dismiss) private var dismiss
    @State private var order: [HomeSection] = []
    @State private var hidden: Set<String> = []
    var body: some View {
        List {
            Section {
                ForEach(order) { sec in
                    HStack(spacing: 14) {
                        Image(systemName: sec.icon).font(.system(size: 17, weight: .semibold)).foregroundStyle(DS.accent).frame(width: 28)
                        Text(sec.title)
                        Spacer()
                        Toggle("", isOn: Binding(get: { !hidden.contains(sec.rawValue) },
                                                 set: { on in if on { hidden.remove(sec.rawValue) } else { hidden.insert(sec.rawValue) } }))
                            .labelsHidden()
                    }
                }
                .onMove { order.move(fromOffsets: $0, toOffset: $1) }
            } footer: {
                Text("Drag the handles to move sections. Movies and series sections also need \"Movies & series on Home\" turned on in Settings.")
            }
            Section {
                Picker("Featured style", selection: $store.heroStyle) {
                    Text("Full screen").tag("cinematic")
                    Text("Landscape").tag("landscape")
                    Text("Poster card").tag("poster")
                }
            } footer: { Text("Full screen fills the top of Home with the poster and title art (keep Featured as the first section). Landscape uses wide artwork. Title logos and wide art need a TMDB key.") }
            Section {
                Button("Reset to default") { order = HomeSection.allCases; hidden = [] }
            }
        }
        .environment(\.editMode, .constant(.active))
        .navigationTitle("Customize Home")
        .navigationBarTitleDisplayMode(.inline)
        .glassBackdrop()
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Done") {
                    store.homeOrder = order.map(\.rawValue)
                    store.homeHidden = Array(hidden)
                    dismiss()
                }
            }
        }
        .onAppear { order = store.homeSections; hidden = Set(store.homeHidden) }
    }
}


/// Small status pill: what's loading ("Updating guide…"), then a brief "Up to date", then it fades away.
struct BusyPill: View {
    let tasks: [String]
    @State private var shown: [String] = []
    @State private var done = false
    @State private var seen = false

    var body: some View {
        Group {
            if !shown.isEmpty || done {
                HStack(spacing: 6) {
                    if shown.isEmpty {
                        Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundStyle(.green)
                        Text("Up to date")
                    } else {
                        ProgressView().controlSize(.mini).tint(.white)
                        Text(shown[0] + "…" + (shown.count > 1 ? "  +\(shown.count - 1)" : ""))
                    }
                }
                .font(.system(size: 12, weight: .medium)).foregroundStyle(.white.opacity(0.9))
                .padding(.horizontal, 11).padding(.vertical, 6)
                .background(.ultraThinMaterial, in: Capsule())
                .environment(\.colorScheme, .dark)
                .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.25), value: shown)
        .animation(.easeInOut(duration: 0.25), value: done)
        .allowsHitTesting(false)
        .task(id: tasks) {
            if !tasks.isEmpty {
                if shown.isEmpty { try? await Task.sleep(nanoseconds: 600_000_000) }   // skip quick blips
                guard !Task.isCancelled else { return }
                shown = tasks; seen = true; done = false
            } else {
                shown = []
                if seen {
                    done = true
                    try? await Task.sleep(nanoseconds: 1_800_000_000)
                    guard !Task.isCancelled else { return }
                    done = false; seen = false
                }
            }
        }
    }
}


/// The last Top 10, kept on the phone so Home shows it the moment it opens.
enum Top10Cache {
    private struct Saved: Codable { var mWeek: Bool; var movies: [Vod]; var sWeek: Bool; var series: [Series] }
    private static func key(_ source: String?) -> String { "top10:" + (source ?? "") }

    static func save(source: String?, movies: (Bool, [Vod]), series: (Bool, [Series])) {
        guard !movies.1.isEmpty || !series.1.isEmpty,
              let data = try? JSONEncoder().encode(Saved(mWeek: movies.0, movies: movies.1, sWeek: series.0, series: series.1)) else { return }
        UserDefaults.standard.set(data, forKey: key(source))
    }

    static func load(source: String?) -> (movies: (Bool, [Vod]), series: (Bool, [Series]))? {
        guard let data = UserDefaults.standard.data(forKey: key(source)),
              let s = try? JSONDecoder().decode(Saved.self, from: data) else { return nil }
        return ((s.mWeek, s.movies), (s.sWeek, s.series))
    }
}
