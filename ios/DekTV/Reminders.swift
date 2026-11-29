import Foundation
import UserNotifications

/// "Remind me" for upcoming shows: a phone notification five minutes before it starts.
@MainActor
final class Reminders: ObservableObject {
    static let shared = Reminders()
    @Published private(set) var ids: Set<String>
    private let key = "reminders"

    private init() { ids = Set(UserDefaults.standard.stringArray(forKey: key) ?? []) }

    private func id(_ c: Channel, _ p: Program) -> String { "rem-\(c.streamId)-\(Int(p.start.timeIntervalSince1970))" }

    func isSet(_ c: Channel, _ p: Program) -> Bool { ids.contains(id(c, p)) }

    func toggle(_ c: Channel, _ p: Program) {
        let rid = id(c, p)
        let center = UNUserNotificationCenter.current()
        if ids.contains(rid) {
            center.removePendingNotificationRequests(withIdentifiers: [rid])
            ids.remove(rid); save(); return
        }
        ids.insert(rid); save()
        Task {
            let ok = (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
            guard ok else { await MainActor.run { self.ids.remove(rid); self.save() }; return }
            let content = UNMutableNotificationContent()
            content.title = p.title
            content.body = "Starts at \(p.start.timeText) on \(cleanTitle(c.name))"
            content.sound = .default
            let fire = max(p.start.addingTimeInterval(-300), Date().addingTimeInterval(5))
            let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: fire)
            let req = UNNotificationRequest(identifier: rid, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: false))
            try? await center.add(req)
        }
    }

    private func save() {
        // Drop reminders for shows that have already started.
        let now = Date().timeIntervalSince1970
        ids = ids.filter { Double($0.split(separator: "-").last ?? "") ?? 0 > now - 300 }
        UserDefaults.standard.set(Array(ids), forKey: key)
    }
}
