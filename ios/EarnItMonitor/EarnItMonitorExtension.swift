// Runs in the background when a schedule starts or ends, or when usage passes a threshold.
// It has no UI and a small memory budget: read the shared store, change shields, return.

import DeviceActivity
import Foundation
import ManagedSettings

final class EarnItMonitorExtension: DeviceActivityMonitor {
    override func intervalDidStart(for activity: DeviceActivityName) {
        super.intervalDidStart(for: activity)
        guard let (prefix, id) = activity.earnitParts, let rule = SharedStore.rule(id: id), rule.enabled else { return }

        switch prefix {
        case .earn:
            // New day: the ledger resets itself; make sure the apps are locked again.
            if SharedStore.loadLedger().spendingSince[id] == nil { Shields.block(rule) }
        case .unlock, .window:
            Shields.block(rule)
        case .spend:
            break
        }
    }

    override func intervalDidEnd(for activity: DeviceActivityName) {
        super.intervalDidEnd(for: activity)
        guard let (prefix, id) = activity.earnitParts, let rule = SharedStore.rule(id: id) else { return }

        switch prefix {
        case .window:
            Shields.unblock(id)
        case .spend:
            // The spend window ran out before the minutes were used up.
            finishSpending(rule)
        case .earn, .unlock:
            break
        }
    }

    override func eventDidReachThreshold(_ event: DeviceActivityEvent.Name, activity: DeviceActivityName) {
        super.eventDidReachThreshold(event, activity: activity)
        guard let (prefix, id) = activity.earnitParts, let rule = SharedStore.rule(id: id) else { return }

        switch prefix {
        case .earn:
            if let step = event.stepNumber { SharedStore.creditEarnStep(step, for: rule) }
        case .unlock:
            SharedStore.updateLedger { $0.unlockedToday.insert(id) }
            Shields.unblock(id)
        case .spend:
            finishSpending(rule)
        case .window:
            break
        }
    }

    private func finishSpending(_ rule: Rule) {
        SharedStore.updateLedger { $0.spendingSince[rule.id] = nil }
        DeviceActivityCenter().stopMonitoring([.earnit(.spend, rule.id)])
        if rule.enabled { Shields.block(rule) }
    }
}
