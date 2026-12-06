// Handles the buttons on the shield. A shield cannot open an app directly, so
// "Open EarnIt" posts a notification that opens the app when tapped.

import ManagedSettings
import UserNotifications

final class EarnItShieldAction: ShieldActionDelegate {
    override func handle(action: ShieldAction, for application: ApplicationToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        respond(to: action, completionHandler)
    }

    override func handle(action: ShieldAction, for webDomain: WebDomainToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        respond(to: action, completionHandler)
    }

    override func handle(action: ShieldAction, for category: ActivityCategoryToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        respond(to: action, completionHandler)
    }

    private func respond(to action: ShieldAction, _ completionHandler: @escaping (ShieldActionResponse) -> Void) {
        switch action {
        case .primaryButtonPressed:
            let content = UNMutableNotificationContent()
            content.title = "Earn your time"
            content.body = "Tap to open EarnIt and spend or earn Reward Time."
            let request = UNNotificationRequest(identifier: "earnit.open", content: content, trigger: nil)
            UNUserNotificationCenter.current().add(request) { _ in completionHandler(.close) }
        case .secondaryButtonPressed:
            completionHandler(.close)
        @unknown default:
            completionHandler(.close)
        }
    }
}
