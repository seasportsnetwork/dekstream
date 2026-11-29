import SwiftUI

struct LiveView: View {
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var router: Router
    @State private var category: String = "__fav"
    @State private var query = ""
    @AppStorage("liveGuideMode") private var guideMode = true

    private var list: [Channel] {
        let base: [Channel]
        switch category {
        case "__fav": base = store.favorites.compactMap(catalog.channel)
        case "__recent": base = store.recents.compactMap(catalog.channel)
        case "__all": base = catalog.channels
        default: base = catalog.channels(in: category)
        }
        guard let q = query.nilIfBlank?.lowercased() else { return base }
        return catalog.channels.filter { $0.name.lowercased().contains(q) || (catalog.now($0)?.title.lowercased().contains(q) ?? false) }
    }

    var body: some View {
        let items = list
        NavigationStack {
            VStack(spacing: 0) {
                Picker("View", selection: $guideMode) {
                    Text("Channels").tag(false)
                    Text("Guide").tag(true)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal).padding(.top, 4)
                ScrollViewReader { proxy in
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            chip("Favorites", "__fav"); chip("Recent", "__recent"); chip("All", "__all")
                            ForEach(catalog.liveCats) { c in chip(c.name, c.id) }
                        }
                        .padding(.horizontal).padding(.vertical, 10)
                    }
                    .onAppear { proxy.scrollTo(category, anchor: .center) }
                }
                if items.isEmpty {
                    if catalog.loading { ProgressView().padding(40) }
                    else if category == "__fav" && query.isEmpty {
                        EmptyState(icon: "heart", title: "No favorites yet", message: "Swipe left on a channel (or long-press it) to add it to favorites.")
                    } else { EmptyState(icon: "tv", title: "Nothing here", message: "Try another category.") }
                    Spacer()
                } else if guideMode {
                    GuideList(channels: items)
                } else {
                    List(items) { c in
                        Button { router.play(catalog.liveRequest(c)) } label: { LiveChannelRow(channel: c) }
                            .listRowBackground(Color.clear)
                            .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                            .swipeActions { favButton(c) }
                            .contextMenu { favButton(c) }
                    }
                    .listStyle(.plain)
                    .id(category)
                }
            }
            .navigationTitle("Live TV")
            .glassBackdrop()
            .searchable(text: $query, prompt: "Channels and shows")
            .onAppear { if store.favorites.isEmpty && category == "__fav" { category = "__all" } }
        }
    }

    private func favButton(_ c: Channel) -> some View {
        Button { store.toggleFavorite(c) } label: {
            Label(store.isFavorite(c) ? "Unfavorite" : "Favorite", systemImage: store.isFavorite(c) ? "heart.slash" : "heart")
        }
        .tint(DS.accent)
    }

    private func chip(_ title: String, _ id: String) -> some View {
        Button { var t = Transaction(); t.disablesAnimations = true; withTransaction(t) { category = id } } label: {
            Text(cleanTitle(title)).font(.footnote.weight(.semibold)).lineLimit(1).padding(.horizontal, 14).padding(.vertical, 8)
                .background(category == id ? AnyShapeStyle(Color.primary) : AnyShapeStyle(.ultraThinMaterial), in: Capsule())
                .foregroundStyle(category == id ? Color(uiColor: .systemBackground) : .primary)
        }
        .buttonStyle(.plain)
        .id(id)
    }
}

/// TV-style guide: channels down the side, programmes across a shared timeline, the time row pinned on top,
/// the channel column pinned on the left, and a line marking now.
struct GuideList: View {
    let channels: [Channel]
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var router: Router
    private let perHour: CGFloat = 260
    private let rowH: CGFloat = 66
    private let colW: CGFloat = 96
    private let hours: Double = 8
    @State private var hOffset: CGFloat = 0
    @State private var picked: (Channel, Program)?
    @State private var showPicked = false
    private var start: Date {
        let n = Date()
        let half = floor(n.timeIntervalSince1970 / 1800) * 1800
        return Date(timeIntervalSince1970: half)
    }

    var body: some View {
        let start = self.start
        let width = colW + perHour * hours
        ScrollView(.horizontal, showsIndicators: false) {
            ScrollView(.vertical, showsIndicators: false) {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                    Section {
                        ForEach(channels) { c in
                            row(c, start: start).frame(height: rowH)
                        }
                        Color.clear.frame(height: 90)
                    } header: { header(start: start) }
                }
                .frame(width: width, alignment: .leading)
                .overlay(alignment: .topLeading) { nowLine(start: start) }
                .background(GeometryReader { g in
                    Color.clear.preference(key: GuideOffsetKey.self, value: g.frame(in: .named("guide")).minX)
                })
            }
        }
        .coordinateSpace(name: "guide")
        .onPreferenceChange(GuideOffsetKey.self) { hOffset = max(0, -$0) }
        .confirmationDialog(picked?.1.title ?? "", isPresented: $showPicked, titleVisibility: .visible) {
            if let (c, _) = picked { Button("Watch \(cleanTitle(c.name)) now") { router.play(catalog.liveRequest(c)) } }
        } message: {
            if let (_, p) = picked { Text("\(p.start.timeText) – \(p.end.timeText)" + (p.desc.map { "\n\n" + $0 } ?? "")) }
        }
    }

    private func header(start: Date) -> some View {
        HStack(spacing: 0) {
            Text(Date().formatted(.dateTime.weekday(.abbreviated)).uppercased())
                .font(.caption2.weight(.bold)).foregroundStyle(DS.dim)
                .frame(width: colW, height: 34)
                .background(.ultraThinMaterial)
                .offset(x: hOffset).zIndex(1)
            ForEach(0..<Int(hours * 2), id: \.self) { k in
                Text(start.addingTimeInterval(Double(k) * 1800).timeText)
                    .font(.caption.weight(.semibold)).foregroundStyle(DS.dim)
                    .padding(.leading, 8)
                    .frame(width: perHour / 2, height: 34, alignment: .leading)
                    .overlay(alignment: .leading) { Rectangle().fill(Color.primary.opacity(0.15)).frame(width: 1, height: 12) }
            }
        }
        .background(.ultraThinMaterial)
    }

    private func nowLine(start: Date) -> some View {
        let x = colW + Date().timeIntervalSince(start) / 3600 * perHour
        return Rectangle().fill(DS.live).frame(width: 2).frame(maxHeight: .infinity)
            .offset(x: x).allowsHitTesting(false)
    }

    private func row(_ c: Channel, start: Date) -> some View {
        let end = start.addingTimeInterval(hours * 3600)
        let progs = catalog.programs(c).filter { $0.end > start && $0.start < end }
        return ZStack(alignment: .topLeading) {
            Color.clear
            if progs.isEmpty {
                Button { router.play(catalog.liveRequest(c)) } label: {
                    HStack(spacing: 6) {
                        Circle().fill(DS.live).frame(width: 6, height: 6)
                        Text("Live now · \(cleanTitle(c.name))").font(.footnote.weight(.semibold)).lineLimit(1)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 12)
                    .frame(width: perHour * 2 - 4, height: rowH - 8, alignment: .leading)
                    .background(DS.accent.opacity(0.18), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
                .offset(x: colW + 2, y: 4)
            }
            ForEach(progs) { p in
                let x = max(0, p.start.timeIntervalSince(start)) / 3600 * perHour
                let w = max(30, min(p.end, end).timeIntervalSince(max(p.start, start)) / 3600 * perHour - 4)
                Button {
                    if p.isNow { router.play(catalog.liveRequest(c)) } else { picked = (c, p); showPicked = true }
                } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(p.title).font(.footnote.weight(.semibold)).lineLimit(1)
                        Text(p.isNow ? "Now · until \(p.end.timeText)" : p.start.timeText).font(.caption2).foregroundStyle(p.isNow ? Color.primary.opacity(0.8) : DS.dim).lineLimit(1)
                    }
                    .padding(.horizontal, 10)
                    .frame(width: w, height: rowH - 8, alignment: .leading)
                    .background(alignment: .leading) {
                        if p.isNow {
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    DS.accent.opacity(0.22)
                                    DS.accent.opacity(0.18).frame(width: g.size.width * p.progress)
                                }
                            }
                        } else { Rectangle().fill(.ultraThinMaterial) }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
                .offset(x: colW + x + 2, y: 4)
            }
            // Channel column, kept on the left while the timeline scrolls.
            Button { router.play(catalog.liveRequest(c)) } label: {
                LogoArt(url: c.icon, scale: 0.72)
                    .frame(width: colW - 12, height: rowH - 10)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .frame(width: colW, height: rowH)
                    .background(Color.black.opacity(0.35))
            }
            .buttonStyle(.plain)
            .offset(x: hOffset)
            .zIndex(1)
        }
        .task(id: c.streamId) { await catalog.ensureShort(c) }
    }
}

private struct GuideOffsetKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

/// Channel row: logo, name, what's on with progress, and what's next.
struct LiveChannelRow: View {
    let channel: Channel
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var store: AppStore
    var body: some View {
        let now = catalog.now(channel), next = catalog.next(channel)
        HStack(spacing: 14) {
            LogoArt(url: channel.icon, scale: 0.72)
                .frame(width: 88, height: 56)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(cleanTitle(channel.name)).font(.subheadline.weight(.semibold)).lineLimit(1)
                    if store.isFavorite(channel) { Image(systemName: "heart.fill").font(.caption2).foregroundStyle(DS.accent) }
                    Spacer(minLength: 4)
                    if channel.num > 0 { Text("\(channel.num)").font(.caption2.weight(.semibold)).foregroundStyle(DS.dim).monospacedDigit() }
                }
                if let p = now {
                    Text(p.title).font(.footnote.weight(.medium)).lineLimit(1)
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Color.primary.opacity(0.15))
                            Capsule().fill(DS.accent).frame(width: g.size.width * p.progress)
                        }
                    }
                    .frame(height: 3)
                    if let n = next { Text("Next \(n.start.timeText) · \(n.title)").font(.caption2).foregroundStyle(DS.dim).lineLimit(1) }
                } else {
                    Text("Live now").font(.footnote).foregroundStyle(DS.dim)
                }
            }
        }
        .contentShape(Rectangle())
        .task(id: channel.streamId) { await catalog.ensureShort(channel) }
    }
}
