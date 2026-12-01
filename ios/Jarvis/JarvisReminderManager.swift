import Foundation
import UserNotifications

/// One scheduled reminder, as shown in the UI.
struct PendingReminder: Identifiable, Equatable {
    let id: String
    let title: String
    let body: String
    let fireDate: Date?
}

/// Schedules, cancels and reschedules Jarvis reminders as local notifications.
/// Local notifications are delivered by iOS itself, so they fire on time while the phone is
/// locked, idle, or the app is closed.
final class JarvisReminderManager: NSObject, ObservableObject, UNUserNotificationCenterDelegate {

    static let shared = JarvisReminderManager()

    @Published private(set) var isAuthorized = false
    @Published private(set) var timeSensitiveAllowed = false
    @Published private(set) var pending: [PendingReminder] = []

    private let center = UNUserNotificationCenter.current()

    private enum Action {
        static let category = "JARVIS_REMINDER"
        static let remindLater = "JARVIS_REMIND_LATER"
        static let done = "JARVIS_DONE"
    }
    static let snoozeMinutes = 15

    private override init() {
        super.init()
        center.delegate = self
        let later = UNNotificationAction(
            identifier: Action.remindLater,
            title: "Remind me after \(Self.snoozeMinutes)mins",
            options: []
        )
        let done = UNNotificationAction(identifier: Action.done, title: "Done", options: [.destructive])
        center.setNotificationCategories([
            UNNotificationCategory(identifier: Action.category, actions: [later, done], intentIdentifiers: [], options: [])
        ])
    }

    // MARK: - Permission

    /// Asks for alert / sound / badge. Time Sensitive is NOT an authorization option any more
    /// (`.timeSensitive` is deprecated); it comes from the "Time Sensitive Notifications"
    /// capability in Xcode plus `interruptionLevel = .timeSensitive` on each notification.
    @discardableResult
    func requestAuthorization() async -> Bool {
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        await refreshStatus()
        return granted
    }

    @MainActor
    func refreshStatus() async {
        let settings = await center.notificationSettings()
        isAuthorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        timeSensitiveAllowed = settings.timeSensitiveSetting == .enabled
        await refreshPending()
    }

    // MARK: - Schedule / cancel / reschedule

    /// Schedules a notification at `date`. Returns the id, or nil when the date is in the past.
    @discardableResult
    func schedule(id: String = UUID().uuidString, title: String, body: String = "", at date: Date) async -> String? {
        guard date > Date() else { return nil }

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body.isEmpty ? "Reminder" : body
        content.sound = .default                    // use UNNotificationSound(named:) for a custom tone (max 30 s)
        content.categoryIdentifier = Action.category
        content.userInfo = ["title": title, "body": body]
        content.interruptionLevel = .timeSensitive // breaks through Focus / scheduled summary (iOS 15+)
        content.relevanceScore = 1.0

        let parts = Calendar.current.dateComponents(
            [.year, .month, .day, .hour, .minute, .second], from: date
        )
        let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
        let request = UNNotificationRequest(identifier: id, content: content, trigger: trigger)

        do {
            try await center.add(request)
            await refreshPending()
            return id
        } catch {
            print("Jarvis: could not schedule – \(error)")
            return nil
        }
    }

    func cancel(id: String) async {
        center.removePendingNotificationRequests(withIdentifiers: [id])
        center.removeDeliveredNotifications(withIdentifiers: [id])
        await refreshPending()
    }

    func cancelAll() async {
        center.removeAllPendingNotificationRequests()
        center.removeAllDeliveredNotifications()
        await refreshPending()
    }

    /// Moves an existing reminder to a new time (same id, same text).
    @discardableResult
    func reschedule(id: String, to date: Date) async -> Bool {
        let requests = await center.pendingNotificationRequests()
        let old = requests.first { $0.identifier == id }
        let title = (old?.content.userInfo["title"] as? String) ?? old?.content.title ?? "Reminder"
        let body = (old?.content.userInfo["body"] as? String) ?? ""
        await cancel(id: id)
        return await schedule(id: id, title: title, body: body, at: date) != nil
    }

    @MainActor
    func refreshPending() async {
        let requests = await center.pendingNotificationRequests()
        pending = requests.map { r in
            let fire = (r.trigger as? UNCalendarNotificationTrigger)?.nextTriggerDate()
            return PendingReminder(
                id: r.identifier,
                title: (r.content.userInfo["title"] as? String) ?? r.content.title,
                body: (r.content.userInfo["body"] as? String) ?? "",
                fireDate: fire
            )
        }
        .sorted { ($0.fireDate ?? .distantFuture) < ($1.fireDate ?? .distantFuture) }
    }

    // MARK: - UNUserNotificationCenterDelegate

    /// Show the banner + sound even while the app is open.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }

    /// Buttons on the notification: "Remind me after 15mins" / "Done".
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let info = response.notification.request.content.userInfo
        let title = (info["title"] as? String) ?? response.notification.request.content.title
        let body = (info["body"] as? String) ?? ""
        if response.actionIdentifier == Action.remindLater {
            let later = Date().addingTimeInterval(Double(Self.snoozeMinutes) * 60)
            _ = await schedule(id: response.notification.request.identifier, title: title, body: body, at: later)
        }
        await refreshPending()
    }
}
