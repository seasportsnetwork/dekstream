import SwiftUI

struct LiveView: View {
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var router: Router
    @State private var category: String = "__fav"
    @State private var query = ""
    @State private var guideMode = false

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

/// Guide: each channel with its programmes on a shared timeline (scroll sideways for later).
struct GuideList: View {
    let channels: [Channel]
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var router: Router
    private let perHour: CGFloat = 220
    @State private var start = Calendar.current.dateInterval(of: .hour, for: Date())?.start ?? Date()

    var body: some View {
        ScrollView([.vertical]) {
            HStack(alignment: .top, spacing: 0) {
                VStack(spacing: 0) {
                    Color.clear.frame(height: 28)
                    ForEach(channels) { c in
                        Button { router.play(catalog.liveRequest(c)) } label: {
                            LogoArt(url: c.icon, scale: 0.7)
                                .frame(width: 96, height: 50)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .padding(.horizontal, 8).frame(width: 112, height: 58)
                        }
                        .buttonStyle(.plain)
                        Divider()
                    }
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 0) {
                        HStack(spacing: 0) {
                            ForEach(0..<12, id: \.self) { h in
                                Text(start.addingTimeInterval(Double(h) * 3600).timeText).font(.caption2).foregroundStyle(DS.dim)
                                    .frame(width: perHour, height: 28, alignment: .leading)
                            }
                        }
                        ForEach(channels) { c in
                            row(c).frame(height: 58)
                            Divider()
                        }
                    }
                }
            }
        }
    }

    private func row(_ c: Channel) -> some View {
        let end = start.addingTimeInterval(12 * 3600)
        let progs = catalog.programs(c).filter { $0.end > start && $0.start < end }
        return ZStack(alignment: .leading) {
            Color.clear.frame(width: perHour * 12)
            if progs.isEmpty {
                Text("No guide info").font(.caption2).foregroundStyle(DS.dim).padding(.leading, 8)
            }
            ForEach(progs) { p in
                let x = max(0, p.start.timeIntervalSince(start)) / 3600 * perHour
                let w = max(24, (min(p.end, end).timeIntervalSince(max(p.start, start))) / 3600 * perHour - 3)
                Button { if p.isNow { router.play(catalog.liveRequest(c)) } } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(p.title).font(.caption.weight(.semibold)).lineLimit(1)
                        Text(p.start.timeText).font(.caption2).foregroundStyle(DS.dim)
                    }
                    .padding(.horizontal, 10).frame(width: w, height: 50, alignment: .leading)
                    .background(p.isNow ? AnyShapeStyle(DS.accent.opacity(0.28)) : AnyShapeStyle(.ultraThinMaterial), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
                .offset(x: x)
            }
        }
    }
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
    }
}
