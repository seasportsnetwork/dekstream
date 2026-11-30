import SwiftUI
import AVFoundation
import CoreMedia

/// What a stream really is — resolution, HDR, audio format, codec, frame rate — as short labels for the player.
enum MediaTags {
    struct Info {
        var height = 0
        var fps = 0.0
        var videoCodec = ""      // fourcc, e.g. "hvc1", "dvh1", "av01"
        var transfer = ""        // "pq", "hlg"
        var audioCodec = ""      // fourcc, e.g. "ec-3", "ac-3", "dts ", "mlpa"
        var channels = 0
        var atmos = false
    }

    static func labels(_ i: Info, name: String) -> [String] {
        var out: [String] = []
        let n = name.lowercased()
        func has(_ p: String) -> Bool { n.range(of: p, options: .regularExpression) != nil }
        switch i.height {
        case 2000...: out.append("4K")
        case 1400..<2000: out.append("1440p")
        case 1000..<1400: out.append("1080p")
        case 700..<1000: out.append("720p")
        case 1..<700: out.append("SD")
        default: if has(#"\b(4k|uhd|2160p?)\b"#) { out.append("4K") }
        }
        let vc = i.videoCodec.lowercased()
        if vc.hasPrefix("dv") || has(#"\b(dv|dovi|dolby ?vision)\b"#) { out.append("DOLBY VISION") }
        else if has(#"hdr10(\+|plus)"#) { out.append("HDR10+") }
        else if i.transfer == "hlg" { out.append("HLG") }
        else if i.transfer == "pq" || has(#"\bhdr(10)?\b"#) { out.append("HDR10") }
        let ac = i.audioCodec.lowercased().trimmingCharacters(in: .whitespaces)
        if i.atmos || n.contains("atmos") { out.append("DOLBY ATMOS") }
        else if ac.hasPrefix("mlp") || ac == "trhd" { out.append("DOLBY TRUEHD") }
        else if ac == "ec-3" || ac == "eac3" { out.append("DOLBY DIGITAL+") }
        else if ac == "ac-3" || ac == "a52" { out.append("DOLBY DIGITAL") }
        else if ac.hasPrefix("dts") { out.append(ac == "dtsh" || ac == "dtsl" ? "DTS-HD" : "DTS") }
        switch i.channels {
        case 8...: out.append("7.1")
        case 6, 7: out.append("5.1")
        case 2: out.append("STEREO")
        default: break
        }
        if vc == "av01" { out.append("AV1") } else if vc.hasPrefix("hvc") || vc.hasPrefix("hev") || vc.hasPrefix("dv") { out.append("HEVC") }
        if i.fps >= 47 { out.append("\(Int(i.fps.rounded())) FPS") }
        return out
    }

    static func fourcc(_ v: FourCharCode) -> String {
        let b = [UInt8((v >> 24) & 0xff), UInt8((v >> 16) & 0xff), UInt8((v >> 8) & 0xff), UInt8(v & 0xff)]
        return String(bytes: b, encoding: .ascii) ?? ""
    }

    /// Reads the format of Apple-player tracks (works for files and most HLS).
    static func read(_ item: AVPlayerItem) async -> Info {
        var info = Info()
        info.height = Int(item.presentationSize.height)
        let asset = item.asset
        if let v = try? await asset.loadTracks(withMediaType: .video).first {
            if let fmts = try? await v.load(.formatDescriptions), let f = fmts.first {
                info.videoCodec = fourcc(CMFormatDescriptionGetMediaSubType(f))
                if let t = CMFormatDescriptionGetExtension(f, extensionKey: kCMFormatDescriptionExtension_TransferFunction) as? String {
                    if t == (kCVImageBufferTransferFunction_SMPTE_ST_2084_PQ as String) { info.transfer = "pq" }
                    else if t == (kCVImageBufferTransferFunction_ITU_R_2100_HLG as String) { info.transfer = "hlg" }
                }
                let dim = CMVideoFormatDescriptionGetDimensions(f)
                if info.height == 0 { info.height = Int(min(dim.width, dim.height)) }
            }
            if let fr = try? await v.load(.nominalFrameRate) { info.fps = Double(fr) }
        }
        if let a = try? await asset.loadTracks(withMediaType: .audio).first,
           let fmts = try? await a.load(.formatDescriptions), let f = fmts.first {
            info.audioCodec = fourcc(CMFormatDescriptionGetMediaSubType(f))
            if let asbd = CMAudioFormatDescriptionGetStreamBasicDescription(f)?.pointee { info.channels = Int(asbd.mChannelsPerFrame) }
        }
        // HLS can say "Atmos" in its audio renditions even when the track isn't readable yet.
        if let g = try? await asset.loadMediaSelectionGroup(for: .audible) {
            for o in g.options where o.displayName.lowercased().contains("atmos") || (o.mediaType == .audio && o.extendedLanguageTag?.contains("atmos") == true) { info.atmos = true }
        }
        return info
    }
}

/// One media badge, styled by kind: resolution solid, Dolby marks in their two-weight style, HDR gold, the rest outlined.
struct MediaBadge: View {
    let text: String
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 6, style: .continuous)
        Group {
            if text == "4K" || text.hasSuffix("p") || text == "SD" {
                Text(text).font(.system(size: 12, weight: .black)).foregroundStyle(.black)
                    .padding(.horizontal, 8).padding(.vertical, 3)
                    .background(text == "4K" ? Color(red: 1, green: 0.84, blue: 0.04) : .white, in: shape)
            } else if text.hasPrefix("DOLBY ") {
                HStack(spacing: 3) {
                    Text("DOLBY").font(.system(size: 11, weight: .black)).kerning(1)
                    Text(String(text.dropFirst(6))).font(.system(size: 11, weight: .light)).kerning(1).opacity(0.85)
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 8).padding(.vertical, 4)
                .background(Color.black.opacity(0.85), in: shape)
                .overlay(shape.strokeBorder(Color.white.opacity(0.4), lineWidth: 1))
            } else if text.hasPrefix("HDR") || text == "HLG" {
                Text(text).font(.system(size: 11, weight: .bold)).foregroundStyle(Color(red: 1, green: 0.84, blue: 0.04))
                    .padding(.horizontal, 8).padding(.vertical, 4)
                    .overlay(shape.strokeBorder(Color(red: 1, green: 0.84, blue: 0.04).opacity(0.7), lineWidth: 1))
            } else {
                Text(text).font(.system(size: 11, weight: .semibold)).foregroundStyle(.white.opacity(0.85))
                    .padding(.horizontal, 8).padding(.vertical, 4)
                    .overlay(shape.strokeBorder(Color.white.opacity(0.35), lineWidth: 1))
            }
        }
    }
}
