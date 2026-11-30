import SwiftUI
import AVKit
import VLCKitSPM

/// Presents the player full screen from anywhere.
@MainActor
final class Router: ObservableObject {
    static let shared = Router()
    @Published var playing: PlayRequest?
    /// Selected bottom tab (0 Home, 1 Live TV, 2 Sports, 3 Movies, 4 Library).
    @Published var tab = 0
    func play(_ r: PlayRequest) {
        if let c = r.channel { AppStore.shared.watched(c) }
        playing = r
    }
}

struct TrackOption: Identifiable, Hashable { let id: Int; let name: String }

/// Plays with Apple's player when it can (AirPlay, Picture in Picture) and VLC for everything else
/// (MKV, AVI, odd codecs), switching automatically when Apple's player can't open a stream.
@MainActor
final class PlayerModel: NSObject, ObservableObject, VLCMediaPlayerDelegate {
    let player = AVPlayer()
    let vlc = VLCMediaPlayer()
    @Published var request: PlayRequest
    @Published var error: String?
    @Published var buffering = true
    @Published var usingVLC = false
    @Published var playing = false
    @Published var position: Double = 0
    @Published var duration: Double = 0
    @Published var videoHeight: Int = 0
    @Published var fps: Double = 0
    @Published var fill = false
    @Published var muted = false
    @Published var rate: Float = 1
    @Published var audioTracks: [TrackOption] = []
    @Published var subtitleTracks: [TrackOption] = []
    @Published var audioSel: Int?
    @Published var subtitleSel: Int?
    @Published var pipPossible = false
    /// Resolution, HDR, audio format… of what is actually playing.
    @Published var tags: [String] = []

    weak var surface: PlayerSurface?
    private var pip: AVPictureInPictureController?
    private var pipObs: NSKeyValueObservation?
    private var timeObserver: Any?
    private var statusObs: NSKeyValueObservation?
    private var bufferObs: NSKeyValueObservation?
    private var failObs: NSObjectProtocol?
    private var vlcPending = false
    private var triedVLC = false
    private var lastSave = Date.distantPast
    private var lastTrackLoad = Date.distantPast

    /// Containers Apple's player opens; everything else goes straight to VLC.
    private static let native: Set<String> = ["mp4", "m4v", "mov", "m3u8", "mp3", "aac", "m4a"]

    init(_ r: PlayRequest) {
        request = r
        super.init()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        player.allowsExternalPlayback = true
        vlc.delegate = self
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.5, preferredTimescale: 600), queue: .main) { [weak self] _ in
            Task { @MainActor in self?.tickAV() }
        }
        load(r)
    }

    // MARK: loading

    func load(_ r: PlayRequest) {
        saveResume()
        request = r
        error = nil
        buffering = true
        position = 0; duration = 0; videoHeight = 0; fps = 0
        tags = MediaTags.labels(.init(), name: r.title + " " + (r.channel?.name ?? ""))
        audioTracks = []; subtitleTracks = []; audioSel = nil; subtitleSel = nil
        triedVLC = false
        guard let url = URL(string: r.url) else { error = "This stream has no valid link."; return }
        let ext = url.pathExtension.lowercased()
        if !r.isLive && !ext.isEmpty && !Self.native.contains(ext) { startVLC(url, from: r.startAt) } else { startAV(url, from: r.startAt) }
    }

    private func startAV(_ url: URL, from start: Double) {
        stopVLC()
        usingVLC = false
        let item = AVPlayerItem(asset: AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": ["User-Agent": "DekTV iOS"]]))
        item.preferredForwardBufferDuration = request.isLive ? 6 : 0
        let r = request
        statusObs = item.observe(\.status) { [weak self] it, _ in
            Task { @MainActor in
                guard let self, self.request == r else { return }
                if it.status == .failed { self.avFailed(it.error, url: url) }
                if it.status == .readyToPlay {
                    if !r.isLive, start > 5 { await self.player.seek(to: CMTime(seconds: start, preferredTimescale: 1)) }
                    await self.loadAVTracks(item)
                }
            }
        }
        bufferObs = player.observe(\.timeControlStatus) { [weak self] p, _ in
            Task { @MainActor in
                guard let self, !self.usingVLC else { return }
                self.buffering = p.timeControlStatus == .waitingToPlayAtSpecifiedRate
                self.playing = p.timeControlStatus != .paused
            }
        }
        if let f = failObs { NotificationCenter.default.removeObserver(f) }
        failObs = NotificationCenter.default.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main) { [weak self] n in
            let e = n.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error
            Task { @MainActor in self?.avFailed(e, url: url) }
        }
        player.replaceCurrentItem(with: item)
        player.rate = rate
        player.play()
    }

    /// Network and login problems are shown; anything else (format, codec) is retried in VLC.
    private func avFailed(_ e: Error?, url: URL) {
        let msg = Self.explain(e)
        if msg != nil || triedVLC { error = msg ?? (e as NSError?)?.localizedDescription ?? "Playback problem."; buffering = false; return }
        startVLC(url, from: position > 5 ? position : request.startAt)
    }

    private func startVLC(_ url: URL, from start: Double) {
        triedVLC = true
        player.pause()
        player.replaceCurrentItem(with: nil)
        usingVLC = true
        pipPossible = false
        let media = VLCMedia(url: url)
        var opts: [String: Any] = ["network-caching": request.isLive ? 2000 : 1500, "http-user-agent": "DekTV iOS", "http-reconnect": true]
        if !request.isLive, start > 5 { opts["start-time"] = Int(start) }
        media.addOptions(opts)
        vlc.media = media
        vlc.audio?.isMuted = muted
        if surface != nil { vlc.drawable = surface!.vlcView; vlc.play(); applyFill() } else { vlcPending = true }
    }

    private func stopVLC() {
        if vlc.media != nil { vlc.stop(); vlc.media = nil }
        vlcPending = false
    }

    func attach(_ s: PlayerSurface) {
        surface = s
        s.playerLayer.player = player
        if vlcPending { vlcPending = false; vlc.drawable = s.vlcView; vlc.play() }
        if pip == nil, AVPictureInPictureController.isPictureInPictureSupported() {
            let p = AVPictureInPictureController(playerLayer: s.playerLayer)
            p?.canStartPictureInPictureAutomaticallyFromInline = true
            pip = p
            pipObs = p?.observe(\.isPictureInPicturePossible, options: [.initial, .new]) { [weak self] c, _ in
                Task { @MainActor in self?.pipPossible = c.isPictureInPicturePossible && self?.usingVLC == false }
            }
        }
        applyFill()
    }

    static func explain(_ e: Error?) -> String? {
        let ns = e as NSError?
        let text = (ns?.localizedDescription ?? "").lowercased()
        if text.contains("403") || text.contains("forbidden") { return "Your IPTV connection is busy. Another device may be using it." }
        if text.contains("401") { return "Your provider rejected the login. Check the playlist in Settings." }
        if text.contains("404") { return "This isn't available from your provider right now." }
        if ns?.domain == NSURLErrorDomain { return "Can't reach your provider. Check the internet connection." }
        return nil
    }

    // MARK: VLC events

    nonisolated func mediaPlayerStateChanged(_ aNotification: Notification) {
        Task { @MainActor in self.vlcStateChanged() }
    }
    nonisolated func mediaPlayerTimeChanged(_ aNotification: Notification) {
        Task { @MainActor in self.tickVLC() }
    }

    private func vlcStateChanged() {
        guard usingVLC else { return }
        switch vlc.state {
        case .opening, .buffering: buffering = !vlc.isPlaying
        case .playing: buffering = false; playing = true; loadVLCTracks()
        case .paused: playing = false; buffering = false
        case .error: error = "This video couldn't be played."; buffering = false
        case .ended, .stopped: playing = false; buffering = false
        default: break
        }
    }

    private var lastTick = Date.distantPast
    private func tickVLC() {
        guard usingVLC, Date().timeIntervalSince(lastTick) > 0.4 else { return }
        lastTick = Date()
        if buffering { buffering = false }
        if playing != vlc.isPlaying { playing = vlc.isPlaying }
        position = Double(vlc.time.intValue) / 1000
        if let len = vlc.media?.length.intValue, len > 0 { duration = Double(len) / 1000 }
        let size = vlc.videoSize
        if size.height > 0, Int(size.height) != videoHeight { videoHeight = Int(size.height) }
        if audioTracks.isEmpty, Date().timeIntervalSince(lastTrackLoad) > 3 { lastTrackLoad = Date(); loadVLCTracks() }
        autosave()
    }

    private func tickAV() {
        guard !usingVLC, let item = player.currentItem else { return }
        position = player.currentTime().seconds.isFinite ? player.currentTime().seconds : 0
        let d = item.duration.seconds
        duration = d.isFinite ? d : 0
        let h = Int(item.presentationSize.height)
        if h > 0, h != videoHeight {
            videoHeight = h
            Task { tags = MediaTags.labels(await MediaTags.read(item), name: request.title + " " + (request.channel?.name ?? "")) }
        }
        if fps == 0, let t = item.tracks.first(where: { $0.assetTrack?.mediaType == .video })?.assetTrack {
            fps = Double(t.nominalFrameRate)
        }
        autosave()
    }

    // MARK: tracks

    private func loadAVTracks(_ item: AVPlayerItem) async {
        let asset = item.asset
        let info = await MediaTags.read(item)
        tags = MediaTags.labels(info, name: request.title + " " + (request.channel?.name ?? ""))
        if let g = try? await asset.loadMediaSelectionGroup(for: .audible) {
            audioTracks = g.options.enumerated().map { TrackOption(id: $0.offset, name: $0.element.displayName) }
            if let sel = item.currentMediaSelection.selectedMediaOption(in: g) { audioSel = g.options.firstIndex(of: sel) }
        }
        if let g = try? await asset.loadMediaSelectionGroup(for: .legible) {
            subtitleTracks = g.options.enumerated().map { TrackOption(id: $0.offset, name: $0.element.displayName) }
            if let sel = item.currentMediaSelection.selectedMediaOption(in: g) { subtitleSel = g.options.firstIndex(of: sel) }
        }
    }

    private func loadVLCTracks() {
        var info = MediaTags.Info()
        for t in (vlc.media?.tracksInformation ?? []).compactMap({ $0 as? [String: Any] }) {
            let type = t[VLCMediaTracksInformationType] as? String
            let codec = (t[VLCMediaTracksInformationCodec] as? NSNumber).map { n -> String in
                // VLC stores fourcc little-endian.
                let v = n.uint32Value
                return String(bytes: [UInt8(v & 0xff), UInt8((v >> 8) & 0xff), UInt8((v >> 16) & 0xff), UInt8((v >> 24) & 0xff)], encoding: .ascii) ?? ""
            } ?? ""
            if type == VLCMediaTracksInformationTypeVideo {
                info.videoCodec = codec
                info.height = (t[VLCMediaTracksInformationVideoHeight] as? NSNumber)?.intValue ?? 0
            } else if type == VLCMediaTracksInformationTypeAudio, info.audioCodec.isEmpty {
                info.audioCodec = codec
                info.channels = (t[VLCMediaTracksInformationAudioChannelsNumber] as? NSNumber)?.intValue ?? 0
            }
        }
        if info.height == 0 { info.height = videoHeight }
        tags = MediaTags.labels(info, name: request.title + " " + (request.channel?.name ?? ""))
        let an = vlc.audioTrackNames.compactMap { $0 as? String }, ai = vlc.audioTrackIndexes.compactMap { ($0 as? NSNumber)?.intValue }
        audioTracks = zip(ai, an).filter { $0.0 >= 0 }.map { TrackOption(id: $0.0, name: $0.1) }
        audioSel = Int(vlc.currentAudioTrackIndex)
        let sn = vlc.videoSubTitlesNames.compactMap { $0 as? String }, si = vlc.videoSubTitlesIndexes.compactMap { ($0 as? NSNumber)?.intValue }
        subtitleTracks = zip(si, sn).filter { $0.0 >= 0 }.map { TrackOption(id: $0.0, name: $0.1) }
        subtitleSel = vlc.currentVideoSubTitleIndex >= 0 ? Int(vlc.currentVideoSubTitleIndex) : nil
    }

    func selectAudio(_ id: Int) {
        if usingVLC { vlc.currentAudioTrackIndex = Int32(id); audioSel = id; return }
        guard let item = player.currentItem else { return }
        Task {
            if let g = try? await item.asset.loadMediaSelectionGroup(for: .audible), id < g.options.count {
                item.select(g.options[id], in: g); audioSel = id
            }
        }
    }

    func selectSubtitle(_ id: Int?) {
        if usingVLC { vlc.currentVideoSubTitleIndex = Int32(id ?? -1); subtitleSel = id; return }
        guard let item = player.currentItem else { return }
        Task {
            if let g = try? await item.asset.loadMediaSelectionGroup(for: .legible) {
                item.select(id.flatMap { $0 < g.options.count ? g.options[$0] : nil }, in: g); subtitleSel = id
            }
        }
    }

    // MARK: controls

    func togglePlay() {
        if usingVLC { if vlc.isPlaying { vlc.pause() } else { vlc.play() }; playing.toggle(); return }
        if player.timeControlStatus == .paused { player.play(); player.rate = rate } else { player.pause() }
    }

    func seek(to t: Double) {
        let t = max(0, duration > 0 ? min(t, duration - 1) : t)
        position = t
        if usingVLC { vlc.time = VLCTime(int: Int32(t * 1000)) } else { player.seek(to: CMTime(seconds: t, preferredTimescale: 600)) }
    }

    func skip(_ s: Double) { seek(to: position + s) }

    func setRate(_ r: Float) {
        rate = r
        if usingVLC { vlc.rate = r } else if player.timeControlStatus != .paused { player.rate = r }
    }

    func toggleMute() {
        muted.toggle()
        player.isMuted = muted
        vlc.audio?.isMuted = muted
    }

    func toggleFill() { fill.toggle(); applyFill() }

    private func applyFill() {
        surface?.playerLayer.videoGravity = fill ? .resizeAspectFill : .resizeAspect
        guard usingVLC, let v = surface?.vlcView else { return }
        if fill, v.bounds.width > 0, v.bounds.height > 0 {
            vlc.videoCropGeometry = strdup("\(Int(v.bounds.width)):\(Int(v.bounds.height))")
        } else {
            vlc.videoCropGeometry = nil
        }
    }

    func startPiP() { pip?.startPictureInPicture() }

    // MARK: resume

    private func autosave() {
        guard Date().timeIntervalSince(lastSave) > 5 else { return }
        lastSave = Date()
        saveResume()
    }

    func saveResume() {
        guard let key = request.resumeKey, position > 5 else { return }
        AppStore.shared.saveResume(ResumePoint(key: key, title: request.title, subtitle: request.subtitle, poster: request.poster, url: request.url,
                                               position: position, duration: duration, updatedAt: Date().timeIntervalSince1970))
    }

    func zap(_ step: Int, catalog: Catalog) {
        guard let c = request.channel else { return }
        let list = catalog.channels.filter { $0.categoryId == c.categoryId }
        guard let i = list.firstIndex(of: c), !list.isEmpty else { return }
        let next = list[(i + step + list.count) % list.count]
        AppStore.shared.watched(next)
        load(catalog.liveRequest(next))
    }

    func stop() {
        saveResume()
        player.pause()
        player.replaceCurrentItem(with: nil)
        stopVLC()
        if let t = timeObserver { player.removeTimeObserver(t); timeObserver = nil }
    }
}

// MARK: - Video surface

/// One view for both players: Apple's video layer, with VLC's view on top when VLC is playing.
final class PlayerSurface: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    let vlcView = UIView()
    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        vlcView.backgroundColor = .clear
        vlcView.isUserInteractionEnabled = false
        vlcView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        addSubview(vlcView)
    }
    required init?(coder: NSCoder) { fatalError() }
    override func layoutSubviews() { super.layoutSubviews(); vlcView.frame = bounds }
}

struct PlayerSurfaceView: UIViewRepresentable {
    let model: PlayerModel
    func makeUIView(context: Context) -> PlayerSurface {
        let v = PlayerSurface()
        DispatchQueue.main.async { model.attach(v) }
        return v
    }
    func updateUIView(_ v: PlayerSurface, context: Context) {}
}

struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = .white
        v.activeTintColor = UIColor(DS.accent)
        v.prioritizesVideoDevices = true
        return v
    }
    func updateUIView(_ v: AVRoutePickerView, context: Context) {}
}

// MARK: - Player screen

struct PlayerScreen: View {
    @StateObject private var model: PlayerModel
    @EnvironmentObject var catalog: Catalog
    @EnvironmentObject var store: AppStore
    @Environment(\.dismiss) private var dismiss
    @State private var showChannels = false
    @State private var controls = true
    @State private var hideTask: Task<Void, Never>?
    @State private var scrubbing: Double?

    init(request: PlayRequest) { _model = StateObject(wrappedValue: PlayerModel(request)) }

    private var live: Bool { model.request.isLive }
    private var now: Program? { model.request.channel.flatMap { catalog.now($0) } }
    private var next: Program? { model.request.channel.flatMap { catalog.next($0) } }

    var body: some View {
        GeometryReader { geo in
            let wide = geo.size.width > geo.size.height
            ZStack {
                Color.black.ignoresSafeArea()
                PlayerSurfaceView(model: model).ignoresSafeArea().allowsHitTesting(false)
                // Touches land on this SwiftUI layer, not on the video views (VLC's view swallowed taps).
                Color.black.opacity(0.001).ignoresSafeArea()
                    .contentShape(Rectangle())
                    .gesture(TapGesture(count: 2).onEnded { if !live { model.skip(10); bump() } }.exclusively(before: TapGesture().onEnded { toggleControls() }))

                if controls {
                    LinearGradient(colors: [.black.opacity(0.65), .clear, .clear, .black.opacity(0.85)], startPoint: .top, endPoint: .bottom)
                        .ignoresSafeArea().allowsHitTesting(false).transition(.opacity)
                    VStack(spacing: 0) {
                        topBar
                        Spacer()
                        bottom(wide: wide)
                    }
                    .padding(.horizontal, wide ? 28 : 16)
                    .padding(.vertical, wide ? 14 : 10)
                    .transition(.opacity)
                }

                if model.buffering && model.error == nil { ProgressView().tint(.white).scaleEffect(1.4).allowsHitTesting(false) }
                if let e = model.error { errorCard(e) }
            }
            .animation(.easeInOut(duration: 0.25), value: controls)
        }
        .statusBarHidden(!controls)
        .persistentSystemOverlays(.hidden)
        .onAppear { bump() }
        .task(id: model.request.channel?.streamId) { if let c = model.request.channel { await catalog.ensureShort(c) } }
        .onDisappear { model.stop() }
        .sheet(isPresented: $showChannels) { channelSheet }
    }

    // MARK: pieces

    private var topBar: some View {
        HStack(spacing: 12) {
            circle("chevron.left") { model.stop(); dismiss() }
            Spacer()
            if live {
                circle("chevron.up") { model.zap(-1, catalog: catalog); bump() }
                circle("chevron.down") { model.zap(1, catalog: catalog); bump() }
            }
            circle(model.muted ? "speaker.slash.fill" : "speaker.wave.2.fill") { model.toggleMute(); bump() }
            if !model.usingVLC {
                AirPlayButton().frame(width: 44, height: 44).background(.ultraThinMaterial, in: Circle())
            }
            Menu {
                Section("Picture") {
                    Button { model.toggleFill() } label: { Label(model.fill ? "Fit to screen" : "Fill screen", systemImage: model.fill ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right") }
                }
                if !live {
                    Section("Speed") {
                        ForEach([0.75, 1.0, 1.25, 1.5, 2.0], id: \.self) { r in
                            Button { model.setRate(Float(r)) } label: {
                                if model.rate == Float(r) { Label(speedText(r), systemImage: "checkmark") } else { Text(speedText(r)) }
                            }
                        }
                    }
                }
                Section("Player") {
                    Button { model.load(model.request) } label: { Label("Reload stream", systemImage: "arrow.clockwise") }
                    Text(model.usingVLC ? "Playing with VLC" : "Playing with Apple player")
                }
            } label: { glyph("ellipsis") }
            .simultaneousGesture(TapGesture().onEnded { bump(8) })
        }
    }

    @ViewBuilder private func bottom(wide: Bool) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            if wide {
                HStack(alignment: .bottom, spacing: 20) {
                    info.frame(maxWidth: 520, alignment: .leading)
                    Spacer(minLength: 0)
                    actions
                }
            } else {
                info
                HStack { Spacer(); actions; Spacer() }
            }
            progress
        }
    }

    private var info: some View {
        VStack(alignment: .leading, spacing: 6) {
            if live, let c = model.request.channel {
                HStack(spacing: 10) {
                    if let icon = c.icon {
                        Img(url: icon, mode: .fit).frame(width: 54, height: 34).padding(4)
                            .background(Color.white.opacity(0.9), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                    Text(cleanTitle(c.name)).font(.subheadline.weight(.semibold)).foregroundStyle(.white.opacity(0.85)).lineLimit(1)
                }
                Text(now?.title ?? cleanTitle(c.name)).font(.system(size: 28, weight: .bold)).foregroundStyle(.white).lineLimit(2)
                if let d = now?.desc, !d.isEmpty { Text(d).font(.subheadline).foregroundStyle(.white.opacity(0.85)).lineLimit(2) }
            } else {
                if let s = model.request.subtitle { Text(s).font(.subheadline.weight(.semibold)).foregroundStyle(.white.opacity(0.85)).lineLimit(1) }
                Text(model.request.title).font(.system(size: 28, weight: .bold)).foregroundStyle(.white).lineLimit(2)
            }
            badges.padding(.top, 2)
        }
    }

    private var badges: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                if live { badge("LIVE", tint: DS.live) }
                ForEach(model.tags, id: \.self) { MediaBadge(text: $0) }
                if model.rate != 1 { badge(speedText(Double(model.rate)).uppercased()) }
            }
        }
    }

    private var quality: String? {
        let h = model.videoHeight
        if h >= 2000 { return "4K" }
        if h >= 1000 { return "FHD" }
        if h >= 700 { return "HD" }
        if h > 0 { return "SD" }
        return nil
    }

    private var actions: some View {
        HStack(spacing: 12) {
            if !live { circle("gobackward.10", size: 50) { model.skip(-10); bump() } }
            Button { model.togglePlay(); bump() } label: {
                Image(systemName: model.playing ? "pause.fill" : "play.fill").font(.title2).foregroundStyle(.white)
                    .frame(width: 60, height: 60).background(.ultraThinMaterial, in: Circle())
            }
            if !live { circle("goforward.10", size: 50) { model.skip(10); bump() } }
            HStack(spacing: 4) {
                if live, let c = model.request.channel {
                    pillButton(store.isFavorite(c) ? "heart.fill" : "heart", tint: store.isFavorite(c) ? DS.accent : .white) { store.toggleFavorite(c); bump() }
                }
                if model.pipPossible { pillButton("pip.enter") { model.startPiP(); bump() } }
                if live { pillButton("list.bullet") { showChannels = true } }
                Menu {
                    Button { model.selectSubtitle(nil) } label: { check("Off", model.subtitleSel == nil) }
                    ForEach(model.subtitleTracks) { t in Button { model.selectSubtitle(t.id) } label: { check(t.name, model.subtitleSel == t.id) } }
                } label: { pillGlyph("captions.bubble") }
                .simultaneousGesture(TapGesture().onEnded { bump(8) })
                .disabled(model.subtitleTracks.isEmpty)
                .opacity(model.subtitleTracks.isEmpty ? 0.45 : 1)
                Menu {
                    ForEach(model.audioTracks) { t in Button { model.selectAudio(t.id) } label: { check(t.name, model.audioSel == t.id) } }
                } label: { pillGlyph("waveform") }
                .simultaneousGesture(TapGesture().onEnded { bump(8) })
                .disabled(model.audioTracks.count < 2)
                .opacity(model.audioTracks.count < 2 ? 0.45 : 1)
                pillButton(model.fill ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right") { model.toggleFill(); bump() }
            }
            .padding(.horizontal, 8)
            .frame(height: 56)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(Color.white.opacity(0.15), lineWidth: 0.6))
        }
    }

    @ViewBuilder private var progress: some View {
        if live {
            VStack(spacing: 6) {
                if let p = now {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Color.white.opacity(0.25))
                            Capsule().fill(Color.white).frame(width: g.size.width * p.progress)
                        }
                    }
                    .frame(height: 5)
                }
                HStack(spacing: 8) {
                    if let p = now { Text(p.start.timeText).monospacedDigit() }
                    HStack(spacing: 4) { Circle().fill(DS.live).frame(width: 8, height: 8); Text("LIVE") }
                    if let p = now { Text(p.end.timeText).monospacedDigit() }
                    Spacer()
                    if let n = next { Text("\(n.start.timeText) – \(n.title)").lineLimit(1) }
                }
                .font(.footnote.weight(.medium)).foregroundStyle(.white.opacity(0.9))
            }
        } else {
            VStack(spacing: 4) {
                Slider(value: Binding(get: { scrubbing ?? model.position }, set: { scrubbing = $0; bump() }),
                       in: 0...max(model.duration, 1)) { editing in
                    if !editing, let s = scrubbing { model.seek(to: s); scrubbing = nil }
                }
                .tint(.white)
                .disabled(model.duration <= 0)
                HStack {
                    Text(clock(scrubbing ?? model.position))
                    Spacer()
                    Text(model.duration > 0 ? "-" + clock(max(0, model.duration - (scrubbing ?? model.position))) : "--:--")
                }
                .font(.footnote.weight(.medium)).monospacedDigit().foregroundStyle(.white.opacity(0.9))
            }
        }
    }

    private func errorCard(_ e: String) -> some View {
        VStack(spacing: 14) {
            Image(systemName: "exclamationmark.triangle.fill").font(.largeTitle).foregroundStyle(.yellow)
            Text(e).multilineTextAlignment(.center).foregroundStyle(.white)
            HStack(spacing: 10) {
                Button("Try again") { model.load(model.request) }.buttonStyle(.borderedProminent).tint(DS.accent)
                Button("Close") { model.stop(); dismiss() }.buttonStyle(.bordered).tint(.white)
            }
        }
        .padding(24).background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous)).padding(40)
    }

    @ViewBuilder private var channelSheet: some View {
        if let c = model.request.channel {
            NavigationStack {
                List(catalog.channels(in: c.categoryId)) { ch in
                    Button { model.load(catalog.liveRequest(ch)); AppStore.shared.watched(ch); showChannels = false } label: { ChannelRow(channel: ch) }
                        .listRowBackground(ch == c ? DS.accent.opacity(0.18) : Color.clear)
                }
                .navigationTitle(catalog.liveCats.first { $0.id == c.categoryId }?.name ?? "Channels")
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.medium, .large])
        }
    }

    // MARK: helpers

    private func toggleControls() {
        controls.toggle()
        if controls { bump() } else { hideTask?.cancel() }
    }

    /// Shows the controls and hides them again after a few seconds without a touch.
    private func bump(_ seconds: Double = 4) {
        controls = true
        hideTask?.cancel()
        hideTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
            if !Task.isCancelled, model.error == nil, scrubbing == nil, model.playing { controls = false }
        }
    }

    private func circle(_ icon: String, size: CGFloat = 44, _ run: @escaping () -> Void) -> some View {
        Button(action: run) { glyph(icon, size: size) }
    }

    private func glyph(_ icon: String, size: CGFloat = 44) -> some View {
        Image(systemName: icon).font(size > 44 ? .title3 : .headline).foregroundStyle(.white)
            .frame(width: size, height: size).background(.ultraThinMaterial, in: Circle())
            .overlay(Circle().strokeBorder(Color.white.opacity(0.15), lineWidth: 0.6))
    }

    private func pillButton(_ icon: String, tint: Color = .white, _ run: @escaping () -> Void) -> some View {
        Button(action: run) { pillGlyph(icon, tint: tint) }
    }

    private func pillGlyph(_ icon: String, tint: Color = .white) -> some View {
        Image(systemName: icon).font(.title3).foregroundStyle(tint).frame(width: 46, height: 46).contentShape(Rectangle())
    }

    private func badge(_ t: String, tint: Color = .white) -> some View {
        Text(t).font(.caption2.weight(.bold)).foregroundStyle(tint == .white ? Color.white.opacity(0.9) : .white)
            .padding(.horizontal, 7).padding(.vertical, 3)
            .background(tint == .white ? Color.white.opacity(0.18) : tint.opacity(0.85), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
    }

    @ViewBuilder private func check(_ name: String, _ on: Bool) -> some View {
        if on { Label(name, systemImage: "checkmark") } else { Text(name) }
    }

    private func speedText(_ r: Double) -> String { r == 1 ? "Normal" : String(format: "%gx", r) }

    private func clock(_ t: Double) -> String {
        let s = Int(max(0, t))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}
