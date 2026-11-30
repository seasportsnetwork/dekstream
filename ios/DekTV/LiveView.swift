import SwiftUI

struct LiveView: View {
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var router: Router
    @AppStorage("liveCategory") private var category: String = "__fav"
    @State private var query = ""
    @State private var expanded: Int?
    @State private var pickCategory = false
    @State private var showGuide = false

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

    private var categoryName: String {
        switch category {
        case "__fav": return "Favorites"
        case "__recent": return "Recent"
        case "__all": return "All channels"
        default: return catalog.liveCats.first { $0.id == category }.map { cleanTitle($0.name) } ?? "Channels"
        }
    }

    var body: some View {
        let items = list
        NavigationStack {
            List {
                Section {
                    if items.isEmpty {
                        Group {
                            if catalog.loading { ProgressView().frame(maxWidth: .infinity).padding(40) }
                            else if category == "__fav" && query.isEmpty {
                                EmptyState(icon: "heart", title: "No favorites yet", message: "Swipe left on a channel (or long-press it) to add it to favorites.")
                            } else { EmptyState(icon: "tv", title: "Nothing here", message: "Try another category.") }
                        }
                        .listRowBackground(Color.clear)
                    }
                    ForEach(items) { c in
                        ChannelGuideRow(channel: c, open: expanded == c.streamId,
                                        onPlay: { router.play(catalog.liveRequest(c)) },
                                        onToggle: { withAnimation(.easeInOut(duration: 0.22)) { expanded = expanded == c.streamId ? nil : c.streamId } })
                            .listRowBackground(Color.clear)
                            .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 12))
                            .swipeActions { favButton(c) }
                            .contextMenu { favButton(c) }
                    }
                } header: { controls }
            }
            .listStyle(.plain)
            .navigationTitle("Live TV")
            .glassBackdrop()
            .searchable(text: $query, prompt: "Channels and shows")
            .navigationDestination(isPresented: $showGuide) { FullGuideView() }
            .sheet(isPresented: $pickCategory) { CategoryPicker(selection: $category) }
            .onAppear { if store.favorites.isEmpty && category == "__fav" { category = "__all" } }
        }
    }

    /// Category button and the full-guide button above the list.
    private var controls: some View {
        HStack(spacing: 8) {
            Button { pickCategory = true } label: {
                HStack(spacing: 6) {
                    Text(categoryName).lineLimit(1)
                    Image(systemName: "chevron.down").font(.caption.weight(.bold))
                }
                .font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                .padding(.horizontal, 14).padding(.vertical, 9)
                .background(.ultraThinMaterial, in: Capsule())
            }
            .buttonStyle(.plain)
            Spacer(minLength: 4)
            Button { showGuide = true } label: {
                Label("Full guide", systemImage: "calendar").font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                    .padding(.horizontal, 14).padding(.vertical, 9)
                    .background(.ultraThinMaterial, in: Capsule())
            }
            .buttonStyle(.plain)
        }
        .padding(.vertical, 6)
        .textCase(nil)
    }

    private func favButton(_ c: Channel) -> some View {
        Button { store.toggleFavorite(c) } label: {
            Label(store.isFavorite(c) ? "Unfavorite" : "Favorite", systemImage: store.isFavorite(c) ? "heart.slash" : "heart")
        }
        .tint(DS.accent)
    }
}

/// Pick a channel group; providers often repeat names, so repeats get a number.
struct CategoryPicker: View {
    @Binding var selection: String
    @EnvironmentObject var catalog: Catalog
    @Environment(\.dismiss) private var dismiss
    @State private var q = ""
    var body: some View {
        let cats = catalog.liveCats
        var seen: [String: Int] = [:]
        let labelled: [(Category, String)] = cats.map { c in
            let n = cleanTitle(c.name)
            seen[n, default: 0] += 1
            let k = seen[n]!
            return (c, k > 1 ? "\(n) (\(k))" : n)
        }
        let shown = q.isEmpty ? labelled : labelled.filter { $0.1.localizedCaseInsensitiveContains(q) }
        return NavigationStack {
            List {
                if q.isEmpty {
                    Section {
                        row("Favorites", "__fav", "heart.fill")
                        row("Recent", "__recent", "clock.fill")
                        row("All channels", "__all", "square.grid.2x2.fill")
                    }
                }
                Section("Groups") {
                    ForEach(shown, id: \.0.id) { c, label in row(label, c.id, nil, count: catalog.channels(in: c.id).count) }
                }
            }
            .searchable(text: $q, prompt: "Find a group")
            .navigationTitle("Channel groups")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func row(_ title: String, _ id: String, _ icon: String?, count: Int? = nil) -> some View {
        Button { selection = id; dismiss() } label: {
            HStack {
                if let icon { Image(systemName: icon).foregroundStyle(DS.accent).frame(width: 26) }
                Text(title).foregroundStyle(.primary)
                Spacer()
                if let count { Text("\(count)").font(.footnote).foregroundStyle(DS.dim) }
                if selection == id { Image(systemName: "checkmark").foregroundStyle(DS.accent) }
            }
        }
    }
}

/// A channel row that also works as its guide: tap to watch; the arrow opens the rest of the day right in the row.
struct ChannelGuideRow: View {
    let channel: Channel
    let open: Bool
    let onPlay: () -> Void
    let onToggle: () -> Void
    @EnvironmentObject var catalog: Catalog
    @ObservedObject private var reminders = Reminders.shared

    var body: some View {
        let progs = catalog.programs(channel).filter { $0.end > Date() }
        let upcoming = Array(progs.filter { !$0.isNow }.prefix(6))
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 8) {
                LiveChannelRow(channel: channel)
                    .contentShape(Rectangle())
                    .onTapGesture(perform: onPlay)
                Button(action: onToggle) {
                    Image(systemName: "chevron.down").font(.footnote.weight(.bold)).foregroundStyle(DS.dim)
                        .rotationEffect(.degrees(open ? 180 : 0))
                        .frame(width: 34, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(open ? "Hide schedule" : "Show schedule")
            }
            if open {
                VStack(alignment: .leading, spacing: 0) {
                    if let now = catalog.now(channel), let d = now.desc {
                        Text(d).font(.footnote).foregroundStyle(.primary.opacity(0.85)).lineLimit(4).padding(.bottom, 10)
                    }
                    if upcoming.isEmpty {
                        Text("No more listings for this channel.").font(.footnote).foregroundStyle(DS.dim)
                    }
                    ForEach(upcoming) { p in
                        HStack(alignment: .firstTextBaseline, spacing: 12) {
                            Text(p.start.timeText).font(.footnote.weight(.semibold)).monospacedDigit().foregroundStyle(DS.dim).frame(width: 64, alignment: .leading)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.title).font(.subheadline.weight(.medium)).lineLimit(2)
                                if let d = p.desc { Text(d).font(.caption).foregroundStyle(DS.dim).lineLimit(2) }
                            }
                            Spacer(minLength: 4)
                            let on = reminders.isSet(channel, p)
                            Button { reminders.toggle(channel, p) } label: {
                                Image(systemName: on ? "bell.fill" : "bell").foregroundStyle(on ? DS.accent : DS.dim)
                                    .frame(width: 36, height: 36).contentShape(Rectangle())
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(on ? "Cancel reminder" : "Remind me")
                        }
                        .padding(.vertical, 7)
                        Divider().opacity(0.4)
                    }
                    Button(action: onPlay) {
                        Label("Watch \(cleanTitle(channel.name))", systemImage: "play.fill").font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity).padding(.vertical, 10)
                            .background(Color.primary.opacity(0.1), in: Capsule())
                    }
                    .buttonStyle(.borderless)
                    .padding(.top, 10)
                }
                .padding(.leading, 102)
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
    }
}

/// Horizontal scroll position of the guide, kept out of the rows so scrolling doesn't redraw them.
final class GuideScroll: ObservableObject { @Published var x: CGFloat = 0 }

/// Full-screen guide with its own group picker, so you can switch groups without leaving it.
struct FullGuideView: View {
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var store: AppStore
    @AppStorage("liveCategory") private var category: String = "__fav"
    @State private var pick = false
    private var channels: [Channel] {
        switch category {
        case "__fav": return store.favorites.compactMap(catalog.channel)
        case "__recent": return store.recents.compactMap(catalog.channel)
        case "__all": return catalog.channels
        default: return catalog.channels(in: category)
        }
    }
    private var name: String {
        switch category {
        case "__fav": return "Favorites"
        case "__recent": return "Recent"
        case "__all": return "All channels"
        default: return catalog.liveCats.first { $0.id == category }.map { cleanTitle($0.name) } ?? "Channels"
        }
    }
    var body: some View {
        GuideList(channels: channels)
            .id(category)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Button { pick = true } label: {
                        HStack(spacing: 5) {
                            Text(name).font(.headline).lineLimit(1)
                            Image(systemName: "chevron.down").font(.caption.weight(.bold))
                        }
                        .foregroundStyle(.primary)
                    }
                }
            }
            .glassBackdrop()
            .sheet(isPresented: $pick) { CategoryPicker(selection: $category) }
    }
}

/// TV-style guide: channels down the side, programmes across a shared timeline, the time row pinned on top,
/// the channel column pinned on the left, and a line marking now.
struct GuideList: View {
    let channels: [Channel]
    @EnvironmentObject var router: Router
    @EnvironmentObject var catalog: Catalog
    @StateObject private var scroll = GuideScroll()
    @State private var picked: (Channel, Program)?
    @State private var showPicked = false
    @State private var start: Date = {
        let half = floor(Date().timeIntervalSince1970 / 1800) * 1800
        return Date(timeIntervalSince1970: half)
    }()
    static let perHour: CGFloat = 260
    static let rowH: CGFloat = 66
    static let colW: CGFloat = 96
    static let hours: Double = 8

    var body: some View {
        let width = Self.colW + Self.perHour * Self.hours
        ScrollView(.horizontal, showsIndicators: false) {
            ScrollView(.vertical, showsIndicators: false) {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                    Section {
                        ForEach(channels) { c in
                            GuideRow(channel: c, start: start, scroll: scroll) { p in
                                if p.isNow { router.play(catalog.liveRequest(c)) } else { picked = (c, p); showPicked = true }
                            } onChannel: { router.play(catalog.liveRequest(c)) }
                        }
                        Color.clear.frame(height: 90)
                    } header: { GuideHeader(start: start, scroll: scroll) }
                }
                .frame(width: width, alignment: .leading)
                .overlay(alignment: .topLeading) { NowLine(start: start) }
                .background(GeometryReader { g in
                    Color.clear.preference(key: GuideOffsetKey.self, value: g.frame(in: .named("guide")).minX)
                })
            }
        }
        .coordinateSpace(name: "guide")
        .onPreferenceChange(GuideOffsetKey.self) { v in
            let x = max(0, -v)
            if abs(x - scroll.x) > 0.5 { scroll.x = x }
        }
        .confirmationDialog(picked?.1.title ?? "", isPresented: $showPicked, titleVisibility: .visible) {
            if let (c, _) = picked { Button("Watch \(cleanTitle(c.name)) now") { router.play(catalog.liveRequest(c)) } }
        } message: {
            if let (_, p) = picked { Text("\(p.start.timeText) – \(p.end.timeText)" + (p.desc.map { "\n\n" + $0 } ?? "")) }
        }
    }
}

private struct NowLine: View {
    let start: Date
    var body: some View {
        TimelineView(.periodic(from: .now, by: 60)) { ctx in
            let x = GuideList.colW + ctx.date.timeIntervalSince(start) / 3600 * GuideList.perHour
            Rectangle().fill(DS.live).frame(width: 2).frame(maxHeight: .infinity).offset(x: x).allowsHitTesting(false)
        }
    }
}

private struct GuideHeader: View {
    let start: Date
    @ObservedObject var scroll: GuideScroll
    var body: some View {
        HStack(spacing: 0) {
            Text(Date().formatted(.dateTime.weekday(.abbreviated)).uppercased())
                .font(.caption2.weight(.bold)).foregroundStyle(DS.dim)
                .frame(width: GuideList.colW, height: 34)
                .background(Color(white: 0.1).opacity(0.96))
                .offset(x: scroll.x).zIndex(1)
            ForEach(0..<Int(GuideList.hours * 2), id: \.self) { k in
                Text(start.addingTimeInterval(Double(k) * 1800).timeText)
                    .font(.caption.weight(.semibold)).foregroundStyle(DS.dim)
                    .padding(.leading, 8)
                    .frame(width: GuideList.perHour / 2, height: 34, alignment: .leading)
                    .overlay(alignment: .leading) { Rectangle().fill(Color.primary.opacity(0.15)).frame(width: 1, height: 12) }
            }
        }
        .background(Color(white: 0.08).opacity(0.94))
    }
}

/// The channel logo cell; the only part that follows the horizontal scroll.
private struct PinnedLogo: View {
    let channel: Channel
    @ObservedObject var scroll: GuideScroll
    let onTap: () -> Void
    var body: some View {
        Button(action: onTap) {
            LogoArt(url: channel.icon, scale: 0.72)
                .frame(width: GuideList.colW - 12, height: GuideList.rowH - 10)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .frame(width: GuideList.colW, height: GuideList.rowH)
                .background(Color(white: 0.06).opacity(0.92))
        }
        .buttonStyle(.plain)
        .offset(x: scroll.x)
    }
}

/// One channel's programmes. Drawn once; horizontal scrolling only moves its logo.
private struct GuideRow: View {
    let channel: Channel
    let start: Date
    let scroll: GuideScroll
    let onProgram: (Program) -> Void
    let onChannel: () -> Void
    @EnvironmentObject var catalog: Catalog

    var body: some View {
        let end = start.addingTimeInterval(GuideList.hours * 3600)
        let progs = catalog.programs(channel).filter { $0.end > start && $0.start < end }
        let ph = GuideList.perHour, rowH = GuideList.rowH, colW = GuideList.colW
        ZStack(alignment: .topLeading) {
            Color.clear
            if progs.isEmpty {
                Button(action: onChannel) {
                    HStack(spacing: 6) {
                        Circle().fill(DS.live).frame(width: 6, height: 6)
                        Text("Live now · \(cleanTitle(channel.name))").font(.footnote.weight(.semibold)).lineLimit(1)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 12)
                    .frame(width: ph * 2 - 4, height: rowH - 8, alignment: .leading)
                    .background(DS.accent.opacity(0.18), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
                .offset(x: colW + 2, y: 4)
            }
            ForEach(progs) { p in
                let x = max(0, p.start.timeIntervalSince(start)) / 3600 * ph
                let w = max(30, min(p.end, end).timeIntervalSince(max(p.start, start)) / 3600 * ph - 4)
                Button { onProgram(p) } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(p.title).font(.footnote.weight(.semibold)).lineLimit(1)
                        Text(p.isNow ? "Now · until \(p.end.timeText)" : p.start.timeText).font(.caption2)
                            .foregroundStyle(p.isNow ? Color.primary.opacity(0.8) : DS.dim).lineLimit(1)
                    }
                    .padding(.horizontal, 10)
                    .frame(width: w, height: rowH - 8, alignment: .leading)
                    .background(alignment: .leading) {
                        // Flat fills: frosted material on hundreds of blocks made scrolling stutter.
                        if p.isNow {
                            ZStack(alignment: .leading) {
                                DS.accent.opacity(0.24)
                                DS.accent.opacity(0.18).frame(width: w * p.progress)
                            }
                        } else { Color.white.opacity(0.08) }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
                .offset(x: colW + x + 2, y: 4)
            }
            PinnedLogo(channel: channel, scroll: scroll, onTap: onChannel).zIndex(1)
        }
        .frame(height: rowH)
        .task(id: channel.streamId) { await catalog.ensureShort(channel) }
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
