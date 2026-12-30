import SwiftUI
import AVFoundation

struct SettingsView: View {
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var catalog: Catalog
    @Environment(\.dismiss) private var dismiss
    @State private var editing: Source?
    @State private var adding = false
    @State private var copying = false
    @State private var pickLeagues = false
    @State private var updateStatus: String?

    private var guideStatus: String {
        if catalog.guideLoading { return "Updating…" }
        guard let t = catalog.guideUpdated else { return "Not loaded yet" }
        return "Updated \(t.formatted(.relative(presentation: .named))) · \(catalog.guideCoverage) channels with info"
    }

    var body: some View {
        List {
            Section {
                ForEach(store.sources) { s in
                    Button { store.activeId = s.id } label: {
                        SettingRow(icon: store.active?.id == s.id ? "checkmark.circle.fill" : "circle", color: DS.accent,
                                   title: s.name, subtitle: s.type.label + (store.active?.id == s.id ? " · In use" : ""))
                    }
                    .swipeActions {
                        Button(role: .destructive) { store.remove(s) } label: { Label("Delete", systemImage: "trash") }
                        Button { editing = s } label: { Label("Edit", systemImage: "pencil") }.tint(.indigo)
                    }
                    .contextMenu {
                        Button { editing = s } label: { Label("Edit", systemImage: "pencil") }
                        Button(role: .destructive) { store.remove(s) } label: { Label("Delete", systemImage: "trash") }
                    }
                }
                Button { adding = true } label: { SettingRow(icon: "plus.circle.fill", color: .green, title: "Add playlist", chevron: true) }
                Button { copying = true } label: { SettingRow(icon: "qrcode.viewfinder", color: .cyan, title: "Copy from another device", subtitle: "Scan the QR code on your Shield or tablet", chevron: true) }
                Button { Task { await catalog.ensure(store.active, force: true) } } label: {
                    SettingRow(icon: "arrow.clockwise", color: .blue, title: "Reload playlist", subtitle: catalog.loading ? "Loading…" : "\(catalog.channels.count) channels")
                }
                Button { Task { await catalog.loadGuide() } } label: {
                    SettingRow(icon: "calendar.badge.clock", color: .mint, title: "Refresh TV guide", subtitle: guideStatus)
                }
                .disabled(catalog.guideLoading)
            } header: { SettingHeader("Playlists") } footer: { Text("Swipe a playlist to edit or delete it. The guide also refreshes by itself every few hours.") }

            Section {
                NavigationLink { CustomizeHomeView() } label: {
                    SettingRow(icon: "slider.horizontal.3", color: .orange, title: "Customize Home", subtitle: "Turn sections on or off and reorder them")
                }
                Toggle(isOn: $store.showMoviesOnHome) { SettingRow(icon: "house.fill", color: .orange, title: "Movies & series on Home") }
                Button { pickLeagues = true } label: {
                    SettingRow(icon: "sportscourt.fill", color: .red, title: "Leagues",
                               subtitle: store.homeLeagues.map { "\($0.count) chosen" } ?? "All leagues", chevron: true)
                }
                NavigationLink { FavTeamsView() } label: {
                    SettingRow(icon: "star.fill", color: .yellow, title: "Favorite teams",
                               subtitle: store.favTeams.isEmpty ? "Star teams on any game page" : "\(store.favTeams.count) team\(store.favTeams.count == 1 ? "" : "s")")
                }
            } header: { SettingHeader("Home Screen") }

            Section {
                Toggle(isOn: $store.glass) { SettingRow(icon: "sparkles", color: .purple, title: "Glass look", subtitle: "Blurred art behind every screen") }
                Toggle(isOn: $store.lightMode) { SettingRow(icon: "sun.max.fill", color: .yellow, title: "Light mode") }
            } header: { SettingHeader("Appearance") }

            Section {
                NavigationLink { TMDBSettingsView() } label: {
                    SettingRow(icon: "film.stack.fill", color: .teal, title: "Movie & show details", subtitle: TMDB.hasKey ? "TMDB connected" : "Add a free TMDB key")
                }
                Toggle(isOn: $store.showAdult) { SettingRow(icon: "eye.slash.fill", color: .pink, title: "Show adult content") }
            } header: { SettingHeader("Content & Playback") }

            Section {
                SettingRow(icon: "info.circle.fill", color: .gray, title: "Version",
                           subtitle: (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0")
                Button {
                    updateStatus = "Checking…"
                    Task { updateStatus = await Updater.shared.check(force: true) == nil ? "You're up to date" : nil }
                } label: {
                    SettingRow(icon: "arrow.down.circle.fill", color: .blue, title: "Check for updates", subtitle: updateStatus)
                }
                if let alt = Updater.altStoreURL {
                    Link(destination: alt) {
                        SettingRow(icon: "square.stack.3d.up.fill", color: .purple, title: "Add DekTV to AltStore",
                                   subtitle: "One-tap updates from AltStore or SideStore")
                    }
                }
            } header: { SettingHeader("About") } footer: { Text("DekTV for iPhone. New versions are published on GitHub as DekTV.ipa.") }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .glassBackdrop()
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        .sheet(item: $editing) { s in NavigationStack { SourceEditView(source: s) } }
        .sheet(isPresented: $adding) { NavigationStack { SourceEditView(source: nil) } }
        .sheet(isPresented: $copying) { NavigationStack { CopySetupView() } }
        .sheet(isPresented: $pickLeagues) { NavigationStack { LeaguePicker() } }
    }
}

/// Settings row: coloured icon, title, optional line under it, optional chevron.
struct SettingRow: View {
    let icon: String
    let color: Color
    let title: String
    var subtitle: String? = nil
    var chevron = false
    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 19, weight: .semibold)).foregroundStyle(color).frame(width: 30)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.body).foregroundStyle(.primary)
                if let s = subtitle { Text(s).font(.footnote).foregroundStyle(DS.dim).lineLimit(1) }
            }
            Spacer(minLength: 0)
            if chevron { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(DS.dim) }
        }
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

struct SettingHeader: View {
    let text: String
    init(_ t: String) { text = t }
    var body: some View {
        Text(text).font(.title3.weight(.bold)).foregroundStyle(.primary).textCase(nil).padding(.leading, -6).padding(.top, 8)
    }
}

struct TMDBSettingsView: View {
    @EnvironmentObject var store: AppStore
    @State private var status: String?
    var body: some View {
        List {
            Section {
                SecureField("API key or Read Access Token", text: $store.tmdbKey)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                Button("Test key") {
                    status = "Checking…"
                    Task { status = await TMDB.test(store.tmdbKey) ? "✓ Key works" : "✗ TMDB didn't accept that key" }
                }
                if let s = status { Text(s).font(.footnote) }
            } footer: {
                Text("A free TMDB key adds cast photos, trailers, reviews, genre pages and Top 10 this week. Get one at themoviedb.org › Settings › API.")
            }
        }
        .navigationTitle("Movie & show details")
        .glassBackdrop()
    }
}

struct SourceEditView: View {
    let source: Source?
    @EnvironmentObject var store: AppStore
    @EnvironmentObject var catalog: Catalog
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var type: SourceType = .xtream
    @State private var url = ""
    @State private var user = ""
    @State private var pass = ""
    @State private var epg = ""
    @State private var checking = false
    @State private var error: String?

    var body: some View {
        Form {
            Section {
                Picker("Type", selection: $type) { ForEach(SourceType.allCases) { Text($0.label).tag($0) } }
                field("Name", "Optional", $name)
                field(type == .xtream ? "Server" : "Link", type == .xtream ? "http://host:port" : "Playlist link (.m3u)", $url, url: true)
                if type == .xtream {
                    field("Username", "Required", $user)
                    LabeledContent("Password") { SecureField("Required", text: $pass).multilineTextAlignment(.trailing) }
                }
                field("Guide", "XMLTV link, optional", $epg, url: true)
            }
            if let e = error { Section { Label(e, systemImage: "exclamationmark.triangle.fill").foregroundStyle(DS.live).font(.footnote) } }
        }
        .navigationTitle(source == nil ? "Add playlist" : "Edit playlist")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                if checking { ProgressView() } else { Button("Save") { Task { await save() } }.disabled(url.count < 8) }
            }
        }
        .onAppear {
            guard let s = source else { return }
            name = s.name; type = s.type; url = s.url; user = s.username; pass = s.password; epg = s.epgUrl
        }
    }

    private func field(_ label: String, _ prompt: String, _ text: Binding<String>, url: Bool = false) -> some View {
        LabeledContent(label) {
            TextField(prompt, text: text).multilineTextAlignment(.trailing)
                .keyboardType(url ? .URL : .default).textInputAutocapitalization(.never).autocorrectionDisabled()
        }
    }

    private func save() async {
        var s = source ?? Source(name: "", type: type, url: "")
        s.name = name.nilIfBlank ?? (type == .xtream ? (URL(string: url)?.host ?? "My IPTV") : "My playlist")
        s.type = type; s.url = url.trimmingCharacters(in: .whitespaces); s.username = user.trimmingCharacters(in: .whitespaces); s.password = pass; s.epgUrl = epg
        checking = true; error = nil
        if type == .xtream {
            do { try await XtreamProvider(s).login() } catch { self.error = error.localizedDescription; checking = false; return }
        }
        checking = false
        store.addOrUpdate(s)
        store.activeId = s.id
        await catalog.ensure(s, force: true)
        dismiss()
    }
}

/// Copy the setup from another DekTV device: scan its Sync QR code, or type its 10-digit code.
struct CopySetupView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var scanning = true
    @State private var address = ""
    @State private var code = ""
    @State private var busy = false
    @State private var error: String?
    @State private var result: SetupSync.Imported?

    var body: some View {
        Form {
            if let r = result {
                Section("From \(r.from)") {
                    Text("\(r.sources.count) playlist\(r.sources.count == 1 ? "" : "s") · \(r.favorites.values.reduce(0) { $0 + $1.count }) favorite channels")
                    ForEach(r.sources) { s in Text(s.name).foregroundStyle(DS.dim) }
                    Button("Add to this iPhone") { SetupSync.apply(r); dismiss() }.bold()
                }
            } else {
                Section {
                    Text("On your Shield or tablet, open Settings › Sync › Send from this device. Then scan its QR code here.").font(.subheadline)
                }
                if scanning {
                    Section {
                        QRScanner { text in
                            guard !busy else { return }
                            guard let qr = SetupSync.parseQR(text) else { error = "That isn't a DekTV sync code."; return }
                            run { try await SetupSync.fetch(qr: qr) }
                        }
                        .frame(height: 300).listRowInsets(EdgeInsets())
                    }
                }
                Section("Or type the code") {
                    TextField("Device address (shown under the QR code)", text: $address).keyboardType(.numbersAndPunctuation).autocorrectionDisabled()
                    TextField("10-digit code", text: $code).keyboardType(.numberPad)
                    Button("Get setup") { run { try await SetupSync.fetch(address: address, code: code) } }
                        .disabled(address.isEmpty || code.filter(\.isNumber).count != 10 || busy)
                }
                if busy { Section { HStack { ProgressView(); Text("Waiting for the other device to allow it…") } } }
                if let e = error { Section { Text(e).foregroundStyle(DS.live) } }
            }
        }
        .navigationTitle("Copy setup")
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
    }

    private func run(_ work: @escaping () async throws -> SetupSync.Imported) {
        busy = true; error = nil
        Task {
            do { result = try await work() } catch { self.error = error.localizedDescription }
            busy = false
        }
    }
}

/// Camera QR scanner.
struct QRScanner: UIViewControllerRepresentable {
    let onCode: (String) -> Void
    func makeUIViewController(context: Context) -> ScannerVC { let v = ScannerVC(); v.onCode = onCode; return v }
    func updateUIViewController(_ vc: ScannerVC, context: Context) {}

    final class ScannerVC: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
        var onCode: ((String) -> Void)?
        private let session = AVCaptureSession()
        private var last: String?

        override func viewDidLoad() {
            super.viewDidLoad()
            view.backgroundColor = .black
            AVCaptureDevice.requestAccess(for: .video) { ok in
                DispatchQueue.main.async { ok ? self.setup() : self.denied() }
            }
        }
        private func denied() {
            let l = UILabel(); l.text = "Allow camera access in Settings to scan, or type the code below."
            l.textColor = .white; l.numberOfLines = 0; l.textAlignment = .center
            l.frame = view.bounds.insetBy(dx: 20, dy: 20); l.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            view.addSubview(l)
        }
        private func setup() {
            guard let cam = AVCaptureDevice.default(for: .video), let input = try? AVCaptureDeviceInput(device: cam), session.canAddInput(input) else { denied(); return }
            session.addInput(input)
            let out = AVCaptureMetadataOutput()
            guard session.canAddOutput(out) else { return }
            session.addOutput(out)
            out.setMetadataObjectsDelegate(self, queue: .main)
            out.metadataObjectTypes = [.qr]
            let layer = AVCaptureVideoPreviewLayer(session: session)
            layer.videoGravity = .resizeAspectFill
            layer.frame = view.bounds
            view.layer.addSublayer(layer)
            DispatchQueue.global(qos: .userInitiated).async { self.session.startRunning() }
        }
        override func viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            view.layer.sublayers?.compactMap { $0 as? AVCaptureVideoPreviewLayer }.forEach { $0.frame = view.bounds }
        }
        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            if session.isRunning { session.stopRunning() }
        }
        func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objects: [AVMetadataObject], from connection: AVCaptureConnection) {
            guard let s = (objects.first as? AVMetadataMachineReadableCodeObject)?.stringValue, s != last else { return }
            last = s
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            onCode?(s)
        }
    }
}

struct FavTeamsView: View {
    @EnvironmentObject var store: AppStore
    var body: some View {
        List {
            if store.favTeams.isEmpty {
                Text("Open any game and tap the star next to a team.").foregroundStyle(DS.dim)
            }
            ForEach(store.favTeams, id: \.self) { k in
                let parts = k.split(separator: ":")
                HStack {
                    Image(systemName: "star.fill").foregroundStyle(.yellow)
                    Text(parts.count == 2 ? String(parts[1]) : k).font(.headline)
                    Spacer()
                    Text(parts.first.flatMap { League.byKey(String($0))?.short } ?? "").foregroundStyle(DS.dim)
                }
            }
            .onDelete { store.favTeams.remove(atOffsets: $0) }
        }
        .navigationTitle("Favorite teams")
        .glassBackdrop()
        .toolbar { EditButton() }
    }
}
