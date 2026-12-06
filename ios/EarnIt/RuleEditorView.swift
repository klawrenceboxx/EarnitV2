import FamilyControls
import SwiftUI

struct RuleEditorView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss

    @State var rule: Rule
    let isNew: Bool

    @State private var pickingEarn = false
    @State private var pickingBlocked = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Name (optional)", text: $rule.name)
                    Picker("Type", selection: $rule.kind) {
                        ForEach(RuleKind.allCases) { Text($0.title).tag($0) }
                    }
                } footer: {
                    Text(rule.kind.summary)
                }

                if rule.kind != .scheduledBlock {
                    Section("Apps that earn time") {
                        Button("Choose earn apps") { pickingEarn = true }
                        Text(summary(rule.earnSelection)).foregroundStyle(.secondary)
                    }
                }

                Section("Apps to lock") {
                    Button("Choose apps to lock") { pickingBlocked = true }
                    Text(summary(rule.blockedSelection)).foregroundStyle(.secondary)
                }

                switch rule.kind {
                case .earnRewardTime:
                    Section("Exchange") {
                        Picker("Every 10 min earns", selection: $rule.rewardPerTenMinutes) {
                            ForEach(Rule.allowedRatios, id: \.self) { Text("\($0) min").tag($0) }
                        }
                        .pickerStyle(.segmented)
                    }
                case .completeToUnlock:
                    Section("Requirement") {
                        Stepper("\(rule.requiredMinutes) min in earn apps", value: $rule.requiredMinutes, in: 5...180, step: 5)
                    }
                case .scheduledBlock:
                    Section("Locked hours") {
                        DatePicker("From", selection: minuteBinding(\.startMinute), displayedComponents: .hourAndMinute)
                        DatePicker("Until", selection: minuteBinding(\.endMinute), displayedComponents: .hourAndMinute)
                    }
                }

                if !isNew {
                    Section {
                        Button("Delete rule", role: .destructive) {
                            model.delete(rule)
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle(isNew ? "New rule" : "Edit rule")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        model.save(rule)
                        dismiss()
                    }
                    .disabled(!canSave)
                }
            }
            .familyActivityPicker(isPresented: $pickingEarn, selection: $rule.earnSelection)
            .familyActivityPicker(isPresented: $pickingBlocked, selection: $rule.blockedSelection)
        }
    }

    private var canSave: Bool {
        let hasBlocked = !isEmpty(rule.blockedSelection)
        if rule.kind == .scheduledBlock { return hasBlocked && rule.startMinute != rule.endMinute }
        return hasBlocked && !isEmpty(rule.earnSelection)
    }

    private func isEmpty(_ s: FamilyActivitySelection) -> Bool {
        s.applicationTokens.isEmpty && s.categoryTokens.isEmpty && s.webDomainTokens.isEmpty
    }

    private func summary(_ s: FamilyActivitySelection) -> String {
        if isEmpty(s) { return "Nothing chosen yet" }
        var parts: [String] = []
        if !s.applicationTokens.isEmpty { parts.append("\(s.applicationTokens.count) apps") }
        if !s.categoryTokens.isEmpty { parts.append("\(s.categoryTokens.count) categories") }
        if !s.webDomainTokens.isEmpty { parts.append("\(s.webDomainTokens.count) sites") }
        return parts.joined(separator: ", ")
    }

    private func minuteBinding(_ keyPath: WritableKeyPath<Rule, Int>) -> Binding<Date> {
        Binding {
            Calendar.current.date(bySettingHour: rule[keyPath: keyPath] / 60, minute: rule[keyPath: keyPath] % 60, second: 0, of: Date()) ?? Date()
        } set: { date in
            let c = Calendar.current.dateComponents([.hour, .minute], from: date)
            rule[keyPath: keyPath] = (c.hour ?? 0) * 60 + (c.minute ?? 0)
        }
    }
}
