import SwiftUI

@main
struct DekTVApp: App {
    @StateObject private var store = AppStore.shared
    @StateObject private var catalog = Catalog.shared
    @StateObject private var router = Router.shared
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(store)
                .environmentObject(catalog)
                .environmentObject(router)
                .preferredColorScheme(store.lightMode ? .light : .dark)
                .tint(DS.accent)
                .modifier(UpdatePrompt())
                // onChange doesn't fire for the first launch, so check here too.
                .task { _ = await Updater.shared.check() }
        }
        .onChange(of: phase) { p in
            if p == .active {
                Task { await Catalog.shared.refreshGuideIfStale() }
                Task { _ = await Updater.shared.check() }
            }
        }
    }
}

struct RootView: View {
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var router: Router

    var body: some View {
        Group {
            if store.sources.isEmpty {
                WelcomeView()
            } else {
                TabView(selection: $router.tab) {
                    HomeView().tabItem { Label("Home", systemImage: "house.fill") }.tag(0)
                    LiveView().tabItem { Label("Live TV", systemImage: "dot.radiowaves.left.and.right") }.tag(1)
                    SportsView().tabItem { Label("Sports", systemImage: "sportscourt") }.tag(2)
                    MoviesView().tabItem { Label("Movies", systemImage: "film") }.tag(3)
                    LibraryView().tabItem { Label("Library", systemImage: "bookmark") }.tag(4)
                }
            }
        }
        .task(id: store.active?.id) { await catalog.ensure(store.active) }
        .onReceive(catalog.$channels) { NetworkLogos.shared.index($0) }
        .fullScreenCover(item: $router.playing) { r in
            PlayerScreen(request: r).environmentObject(catalog).environmentObject(store)
        }
    }
}

/// First run: add a playlist, or copy the setup from another DekTV device.
struct WelcomeView: View {
    @State private var adding = false
    @State private var copying = false
    var body: some View {
        NavigationStack {
            VStack(spacing: 22) {
                Spacer()
                ZStack {
                    RoundedRectangle(cornerRadius: 24, style: .continuous)
                        .fill(LinearGradient(colors: [DS.accent, Color(red: 0.7, green: 0.14, blue: 0.37)], startPoint: .top, endPoint: .bottom))
                    Text("D").font(.system(size: 54, weight: .black)).foregroundStyle(.white)
                }
                .frame(width: 96, height: 96)
                Text("Welcome to DekTV").font(.largeTitle.weight(.bold))
                Text("Add your IPTV playlist to get started, or copy everything from your Shield or tablet.")
                    .font(.subheadline).foregroundStyle(DS.dim).multilineTextAlignment(.center).padding(.horizontal, 32)
                Spacer()
                VStack(spacing: 12) {
                    Button { adding = true } label: { Text("Add a playlist").frame(maxWidth: .infinity).padding(.vertical, 6) }
                        .buttonStyle(.borderedProminent)
                    Button { copying = true } label: { Label("Copy from another device", systemImage: "qrcode.viewfinder").frame(maxWidth: .infinity).padding(.vertical, 6) }
                        .buttonStyle(.bordered)
                }
                .padding(.horizontal, 24).padding(.bottom, 30)
            }
            .sheet(isPresented: $adding) { NavigationStack { SourceEditView(source: nil) } }
            .sheet(isPresented: $copying) { NavigationStack { CopySetupView() } }
        }
    }
}

/// "Update available" sheet, shown when GitHub has a newer build.
struct UpdatePrompt: ViewModifier {
    @ObservedObject private var up = Updater.shared
    @Environment(\.openURL) private var openURL
    func body(content: Content) -> some View {
        content.alert("DekTV \(up.available?.version ?? "") is available",
                      isPresented: Binding(get: { up.available != nil }, set: { if !$0 { up.available = nil } }),
                      presenting: up.available) { u in
            if let alt = Updater.altStoreURL { Button("Update in AltStore") { openURL(alt); up.available = nil } }
            Button("Download IPA") { openURL(u.url); up.available = nil }
            Button("Later", role: .cancel) { up.skip(u) }
        } message: { _ in
            Text("In AltStore, open Browse → DekTV and tap Update. Using Sideloadly instead? Download the IPA and install it over the current app.")
        }
    }
}
