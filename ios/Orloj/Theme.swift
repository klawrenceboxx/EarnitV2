import SwiftUI

/// Colours from docs/DESIGN_SYSTEM.md (shared with the Android app).
enum Theme {
    static let background = Color(hex: 0x1A1210)
    static let card = Color(hex: 0x1F1815)
    static let border = Color(hex: 0x3A2E28)
    static let text = Color(hex: 0xF5EDE4)
    static let secondary = Color(hex: 0xA89A8E)
    static let accent = Color(hex: 0xF5B8A8)
    static let green = Color(hex: 0x8FCB8F)
    static let blue = Color(hex: 0x5B9BD5)
    static let amber = Color(hex: 0xD4A24C)
    static let rose = Color(hex: 0xE8A79C)

    static func color(for kind: RuleKind) -> Color {
        switch kind {
        case .earnRewardTime: return green
        case .completeToUnlock: return blue
        case .scheduledBlock: return amber
        }
    }

    static func icon(for kind: RuleKind) -> String {
        switch kind {
        case .earnRewardTime: return "timer"
        case .completeToUnlock: return "checkmark.circle"
        case .scheduledBlock: return "clock"
        }
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}

struct CardStyle: ViewModifier {
    var stroke: Color = Theme.border
    func body(content: Content) -> some View {
        content
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18).stroke(stroke, lineWidth: 1))
    }
}

extension View {
    func card(stroke: Color = Theme.border) -> some View { modifier(CardStyle(stroke: stroke)) }
}

func formatMinutes(_ seconds: Int) -> String {
    let minutes = max(seconds, 0) / 60
    if minutes < 60 { return "\(minutes) min" }
    return "\(minutes / 60) h \(minutes % 60) min"
}

func formatClock(_ minuteOfDay: Int) -> String {
    var c = DateComponents()
    c.hour = minuteOfDay / 60
    c.minute = minuteOfDay % 60
    let date = Calendar.current.date(from: c) ?? Date()
    return date.formatted(date: .omitted, time: .shortened)
}
