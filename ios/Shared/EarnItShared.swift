// Code shared by the app and all three extensions.
// Mirrors the Android EarnItV2 rule model (EarnItRuleStore.kt / RewardLedger.kt):
// three rule types, "every 10 min of earn apps earns 1, 2 or 5 min of Reward Time",
// and a ledger that resets each day.

import DeviceActivity
import FamilyControls
import Foundation
import ManagedSettings

// MARK: - App Group storage

enum AppGroup {
    /// Must match the App Group in every target's entitlements and in the Apple Developer portal.
    static let id = "group.com.kaleel.earnit"
    static var defaults: UserDefaults { UserDefaults(suiteName: id) ?? .standard }
}

// MARK: - Rules

enum RuleKind: String, Codable, CaseIterable, Identifiable {
    /// Use earn apps to bank Reward Time, then spend it on blocked apps.
    case earnRewardTime
    /// Blocked apps stay locked until you finish N minutes in earn apps today.
    case completeToUnlock
    /// Blocked apps are locked during a time window.
    case scheduledBlock

    var id: String { rawValue }

    var title: String {
        switch self {
        case .earnRewardTime: return "Earn Reward Time"
        case .completeToUnlock: return "Complete to Unlock"
        case .scheduledBlock: return "Scheduled Block"
        }
    }

    var summary: String {
        switch self {
        case .earnRewardTime: return "Time in good apps earns time in the apps you block."
        case .completeToUnlock: return "Finish your minutes first, then the apps open for the day."
        case .scheduledBlock: return "Apps stay locked during the hours you pick."
        }
    }
}

struct Rule: Codable, Identifiable {
    var id = UUID()
    var name: String
    var kind: RuleKind
    /// Productive apps that earn time (not used by scheduledBlock).
    var earnSelection = FamilyActivitySelection()
    /// Apps, categories and sites that stay blocked.
    var blockedSelection = FamilyActivitySelection()
    /// earnRewardTime: minutes of Reward Time earned per 10 minutes in earn apps (1, 2 or 5, as on Android).
    var rewardPerTenMinutes: Int = 2
    /// completeToUnlock: minutes in earn apps needed before the blocked apps open.
    var requiredMinutes: Int = 20
    /// scheduledBlock: window in minutes after midnight.
    var startMinute: Int = 9 * 60
    var endMinute: Int = 17 * 60
    var enabled = true

    static let allowedRatios = [1, 2, 5]
    static let stepMinutes = 10
    /// Earning is tracked in 10-minute steps, up to this many per day (8 hours).
    static let maxStepsPerDay = 48
}

// MARK: - Activity and event names

/// DeviceActivity names encode the rule they belong to: "<prefix>.<rule uuid>".
enum ActivityPrefix: String {
    case earn, spend, unlock, window
}

extension DeviceActivityName {
    static func earnit(_ prefix: ActivityPrefix, _ id: UUID) -> DeviceActivityName {
        DeviceActivityName("\(prefix.rawValue).\(id.uuidString)")
    }

    var earnitParts: (prefix: ActivityPrefix, ruleID: UUID)? {
        let parts = rawValue.split(separator: ".", maxSplits: 1).map(String.init)
        guard parts.count == 2, let prefix = ActivityPrefix(rawValue: parts[0]), let id = UUID(uuidString: parts[1]) else {
            return nil
        }
        return (prefix, id)
    }
}

extension DeviceActivityEvent.Name {
    static func step(_ n: Int) -> DeviceActivityEvent.Name { .init("step.\(n)") }
    static let done = DeviceActivityEvent.Name("done")

    var stepNumber: Int? {
        guard rawValue.hasPrefix("step.") else { return nil }
        return Int(rawValue.dropFirst("step.".count))
    }
}

// MARK: - Shared store (rules + daily ledger)

struct Ledger: Codable {
    var day: String = Ledger.todayKey()
    /// Reward Time left today, per rule.
    var balanceSeconds: [UUID: Int] = [:]
    /// Highest 10-minute earn step already credited today, per rule.
    var creditedSteps: [UUID: Int] = [:]
    /// completeToUnlock rules finished today.
    var unlockedToday: Set<UUID> = []
    /// When an active spend session started, per rule.
    var spendingSince: [UUID: Date] = [:]

    static func todayKey(_ date: Date = Date()) -> String {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: date)
    }
}

enum SharedStore {
    private static let rulesKey = "earnit.rules.v1"
    private static let ledgerKey = "earnit.ledger.v1"

    static func loadRules() -> [Rule] {
        guard let data = AppGroup.defaults.data(forKey: rulesKey) else { return [] }
        return (try? JSONDecoder().decode([Rule].self, from: data)) ?? []
    }

    static func saveRules(_ rules: [Rule]) {
        if let data = try? JSONEncoder().encode(rules) {
            AppGroup.defaults.set(data, forKey: rulesKey)
        }
    }

    static func rule(id: UUID) -> Rule? { loadRules().first { $0.id == id } }

    /// The ledger resets at the start of each day, like RewardLedger on Android.
    static func loadLedger() -> Ledger {
        guard let data = AppGroup.defaults.data(forKey: ledgerKey),
              let ledger = try? JSONDecoder().decode(Ledger.self, from: data),
              ledger.day == Ledger.todayKey() else {
            return Ledger()
        }
        return ledger
    }

    static func updateLedger(_ change: (inout Ledger) -> Void) {
        var ledger = loadLedger()
        change(&ledger)
        if let data = try? JSONEncoder().encode(ledger) {
            AppGroup.defaults.set(data, forKey: ledgerKey)
        }
    }

    static func balance(for id: UUID) -> Int { loadLedger().balanceSeconds[id] ?? 0 }

    static var totalBalance: Int { loadLedger().balanceSeconds.values.reduce(0, +) }

    /// Credits every 10-minute step reached since the last credit. Steps can arrive out of
    /// order or more than once, so only the highest step counts.
    static func creditEarnStep(_ step: Int, for rule: Rule) {
        updateLedger { ledger in
            let previous = ledger.creditedSteps[rule.id] ?? 0
            guard step > previous else { return }
            let earned = (step - previous) * rule.rewardPerTenMinutes * 60
            ledger.creditedSteps[rule.id] = step
            ledger.balanceSeconds[rule.id, default: 0] += earned
        }
    }
}

// MARK: - Shields

enum Shields {
    static func store(for id: UUID) -> ManagedSettingsStore {
        ManagedSettingsStore(named: ManagedSettingsStore.Name("rule.\(id.uuidString)"))
    }

    static func block(_ rule: Rule) {
        let selection = rule.blockedSelection
        let store = store(for: rule.id)
        store.shield.applications = selection.applicationTokens.isEmpty ? nil : selection.applicationTokens
        store.shield.applicationCategories = selection.categoryTokens.isEmpty
            ? nil : .specific(selection.categoryTokens)
        store.shield.webDomains = selection.webDomainTokens.isEmpty ? nil : selection.webDomainTokens
        store.shield.webDomainCategories = selection.categoryTokens.isEmpty
            ? nil : .specific(selection.categoryTokens)
    }

    static func unblock(_ id: UUID) {
        store(for: id).clearAllSettings()
    }
}

// MARK: - Monitoring

enum Monitoring {
    static let center = DeviceActivityCenter()

    static var allDay: DeviceActivitySchedule {
        DeviceActivitySchedule(
            intervalStart: DateComponents(hour: 0, minute: 0),
            intervalEnd: DateComponents(hour: 23, minute: 59),
            repeats: true
        )
    }

    /// Starts everything a rule needs and applies its shield. Safe to call again after edits.
    static func start(_ rule: Rule) throws {
        stop(rule.id)
        guard rule.enabled else { return }

        switch rule.kind {
        case .earnRewardTime:
            // One event per 10-minute step in the earn apps; the monitor extension credits each.
            var events: [DeviceActivityEvent.Name: DeviceActivityEvent] = [:]
            for step in 1...Rule.maxStepsPerDay {
                events[.step(step)] = DeviceActivityEvent(
                    applications: rule.earnSelection.applicationTokens,
                    categories: rule.earnSelection.categoryTokens,
                    webDomains: rule.earnSelection.webDomainTokens,
                    threshold: DateComponents(minute: step * Rule.stepMinutes)
                )
            }
            try center.startMonitoring(.earnit(.earn, rule.id), during: allDay, events: events)
            // A restarted monitor counts usage from zero again, so start the step count over too.
            SharedStore.updateLedger { $0.creditedSteps[rule.id] = 0 }
            Shields.block(rule)

        case .completeToUnlock:
            let done = DeviceActivityEvent(
                applications: rule.earnSelection.applicationTokens,
                categories: rule.earnSelection.categoryTokens,
                webDomains: rule.earnSelection.webDomainTokens,
                threshold: DateComponents(minute: rule.requiredMinutes)
            )
            try center.startMonitoring(.earnit(.unlock, rule.id), during: allDay, events: [.done: done])
            if SharedStore.loadLedger().unlockedToday.contains(rule.id) {
                Shields.unblock(rule.id)
            } else {
                Shields.block(rule)
            }

        case .scheduledBlock:
            let schedule = DeviceActivitySchedule(
                intervalStart: DateComponents(hour: rule.startMinute / 60, minute: rule.startMinute % 60),
                intervalEnd: DateComponents(hour: rule.endMinute / 60, minute: rule.endMinute % 60),
                repeats: true
            )
            try center.startMonitoring(.earnit(.window, rule.id), during: schedule)
            if isInsideWindow(rule) { Shields.block(rule) } else { Shields.unblock(rule.id) }
        }
    }

    static func stop(_ id: UUID) {
        center.stopMonitoring([.earnit(.earn, id), .earnit(.spend, id), .earnit(.unlock, id), .earnit(.window, id)])
        Shields.unblock(id)
    }

    /// Lifts the shield and lets the blocked apps run for `minutes` of actual use.
    /// The balance is taken up front; the monitor re-blocks when the minutes are used or
    /// when the session window (minutes + 60, at least 15 as iOS requires) runs out.
    static func spend(minutes: Int, of rule: Rule) throws {
        let seconds = minutes * 60
        guard SharedStore.balance(for: rule.id) >= seconds else { throw SpendError.notEnoughTime }

        let now = Date()
        let end = now.addingTimeInterval(TimeInterval(max(minutes + 60, 15) * 60))
        let calendar = Calendar.current
        let parts: Set<Calendar.Component> = [.year, .month, .day, .hour, .minute, .second]
        let schedule = DeviceActivitySchedule(
            intervalStart: calendar.dateComponents(parts, from: now),
            intervalEnd: calendar.dateComponents(parts, from: end),
            repeats: false
        )
        let used = DeviceActivityEvent(
            applications: rule.blockedSelection.applicationTokens,
            categories: rule.blockedSelection.categoryTokens,
            webDomains: rule.blockedSelection.webDomainTokens,
            threshold: DateComponents(minute: minutes)
        )
        center.stopMonitoring([.earnit(.spend, rule.id)])
        try center.startMonitoring(.earnit(.spend, rule.id), during: schedule, events: [.done: used])

        SharedStore.updateLedger {
            $0.balanceSeconds[rule.id, default: 0] -= seconds
            $0.spendingSince[rule.id] = now
        }
        Shields.unblock(rule.id)
    }

    static func isInsideWindow(_ rule: Rule, at date: Date = Date()) -> Bool {
        let c = Calendar.current.dateComponents([.hour, .minute], from: date)
        let minute = (c.hour ?? 0) * 60 + (c.minute ?? 0)
        if rule.startMinute <= rule.endMinute {
            return minute >= rule.startMinute && minute < rule.endMinute
        }
        return minute >= rule.startMinute || minute < rule.endMinute // window crosses midnight
    }

    enum SpendError: LocalizedError {
        case notEnoughTime
        var errorDescription: String? { "You haven't earned that much time yet." }
    }
}
