import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var model: AppModel
    @State private var editing: Rule?

    private var totalBalance: Int { model.ledger.balanceSeconds.values.reduce(0, +) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    walletCard
                    HStack {
                        Text("Rules").font(.title3.bold()).foregroundStyle(Theme.text)
                        Spacer()
                        Button {
                            editing = Rule(name: "", kind: .earnRewardTime)
                        } label: {
                            Label("New rule", systemImage: "plus")
                        }
                    }
                    if model.rules.isEmpty {
                        Text("No rules yet. Make one to start earning your screen time.")
                            .foregroundStyle(Theme.secondary)
                            .card()
                    }
                    ForEach(model.rules) { rule in
                        RuleCard(rule: rule) { editing = rule }
                    }
                }
                .padding(20)
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("EarnIt")
            .refreshable { model.refresh() }
            .sheet(item: $editing) { rule in
                RuleEditorView(rule: rule, isNew: !model.rules.contains { $0.id == rule.id })
            }
            .alert("Heads up", isPresented: .constant(model.errorMessage != nil)) {
                Button("OK") { model.errorMessage = nil }
            } message: {
                Text(model.errorMessage ?? "")
            }
        }
    }

    private var walletCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Reward Time today").font(.subheadline).foregroundStyle(Theme.secondary)
            Text(formatMinutes(totalBalance))
                .font(.system(size: 44, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text("Earned time resets at midnight.").font(.footnote).foregroundStyle(Theme.secondary)
        }
        .card(stroke: Theme.accent.opacity(0.5))
    }
}

private struct RuleCard: View {
    @EnvironmentObject private var model: AppModel
    let rule: Rule
    let onEdit: () -> Void

    private var accent: Color { Theme.color(for: rule.kind) }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label(rule.name.isEmpty ? rule.kind.title : rule.name, systemImage: Theme.icon(for: rule.kind))
                    .font(.headline)
                    .foregroundStyle(accent)
                Spacer()
                Toggle("", isOn: Binding(get: { rule.enabled }, set: { _ in model.toggle(rule) }))
                    .labelsHidden()
            }
            Text(status).font(.subheadline).foregroundStyle(statusColor)
            if rule.kind == .earnRewardTime && rule.enabled && !model.isSpending(rule) {
                spendButtons
            }
            Button("Edit rule", action: onEdit).font(.footnote)
        }
        .card(stroke: rule.enabled ? accent.opacity(0.6) : Theme.border)
    }

    private var status: String {
        guard rule.enabled else { return "Paused" }
        switch rule.kind {
        case .earnRewardTime:
            if model.isSpending(rule) { return "Unlocked: spending Reward Time now" }
            return "\(formatMinutes(model.balance(for: rule))) to spend · every 10 min earns \(rule.rewardPerTenMinutes) min"
        case .completeToUnlock:
            return model.isUnlockedToday(rule)
                ? "Done for today. Apps are open."
                : "Locked until you finish \(rule.requiredMinutes) min in your earn apps"
        case .scheduledBlock:
            return "Locked \(formatClock(rule.startMinute)) to \(formatClock(rule.endMinute))"
        }
    }

    private var statusColor: Color {
        guard rule.enabled else { return Theme.rose }
        return Theme.secondary
    }

    private var spendButtons: some View {
        let balanceMinutes = model.balance(for: rule) / 60
        return HStack {
            ForEach([5, 15, 30], id: \.self) { minutes in
                Button("Use \(minutes) min") { model.spend(minutes: minutes, of: rule) }
                    .buttonStyle(.bordered)
                    .disabled(balanceMinutes < minutes)
            }
        }
        .font(.footnote)
    }
}
