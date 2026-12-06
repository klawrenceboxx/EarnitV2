import FamilyControls
import Foundation
import SwiftUI
import UserNotifications

@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var rules: [Rule] = []
    @Published private(set) var ledger = Ledger()
    @Published private(set) var authorization: AuthorizationStatus = AuthorizationCenter.shared.authorizationStatus
    @Published var errorMessage: String?

    var isAuthorized: Bool { authorization == .approved }

    init() { refresh() }

    func refresh() {
        rules = SharedStore.loadRules()
        ledger = SharedStore.loadLedger()
        authorization = AuthorizationCenter.shared.authorizationStatus
    }

    func requestAuthorization() async {
        do {
            try await AuthorizationCenter.shared.requestAuthorization(for: .individual)
            _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
        } catch {
            errorMessage = "Screen Time access is needed to block apps. (\(error.localizedDescription))"
        }
        refresh()
    }

    func balance(for rule: Rule) -> Int { ledger.balanceSeconds[rule.id] ?? 0 }
    func isSpending(_ rule: Rule) -> Bool { ledger.spendingSince[rule.id] != nil }
    func isUnlockedToday(_ rule: Rule) -> Bool { ledger.unlockedToday.contains(rule.id) }

    func save(_ rule: Rule) {
        var all = SharedStore.loadRules()
        if let index = all.firstIndex(where: { $0.id == rule.id }) {
            all[index] = rule
        } else {
            all.append(rule)
        }
        SharedStore.saveRules(all)
        do {
            try Monitoring.start(rule)
        } catch {
            errorMessage = "Couldn't start the rule: \(error.localizedDescription)"
        }
        refresh()
    }

    func delete(_ rule: Rule) {
        Monitoring.stop(rule.id)
        SharedStore.saveRules(SharedStore.loadRules().filter { $0.id != rule.id })
        refresh()
    }

    func toggle(_ rule: Rule) {
        var updated = rule
        updated.enabled.toggle()
        save(updated)
    }

    func spend(minutes: Int, of rule: Rule) {
        do {
            try Monitoring.spend(minutes: minutes, of: rule)
        } catch {
            errorMessage = error.localizedDescription
        }
        refresh()
    }
}
