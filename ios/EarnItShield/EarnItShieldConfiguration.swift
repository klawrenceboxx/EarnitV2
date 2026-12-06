// The screen people see when they open a blocked app.

import ManagedSettings
import ManagedSettingsUI
import UIKit

final class EarnItShieldConfiguration: ShieldConfigurationDataSource {
    override func configuration(shielding application: Application) -> ShieldConfiguration {
        shield(for: application.localizedDisplayName)
    }

    override func configuration(shielding application: Application, in category: ActivityCategory) -> ShieldConfiguration {
        shield(for: application.localizedDisplayName)
    }

    override func configuration(shielding webDomain: WebDomain) -> ShieldConfiguration {
        shield(for: webDomain.domain)
    }

    override func configuration(shielding webDomain: WebDomain, in category: ActivityCategory) -> ShieldConfiguration {
        shield(for: webDomain.domain)
    }

    private func shield(for name: String?) -> ShieldConfiguration {
        let minutes = SharedStore.totalBalance / 60
        let subtitle = minutes > 0
            ? "You have \(minutes) min of Reward Time. Open EarnIt to spend it."
            : "\(name ?? "This app") is locked until you earn time in EarnIt."

        return ShieldConfiguration(
            backgroundBlurStyle: .systemUltraThinMaterialDark,
            backgroundColor: UIColor(red: 0x1A / 255, green: 0x12 / 255, blue: 0x10 / 255, alpha: 1),
            icon: UIImage(systemName: "hourglass"),
            title: ShieldConfiguration.Label(text: "Earn it first", color: UIColor(red: 0xF5 / 255, green: 0xED / 255, blue: 0xE4 / 255, alpha: 1)),
            subtitle: ShieldConfiguration.Label(text: subtitle, color: UIColor(red: 0xA8 / 255, green: 0x9A / 255, blue: 0x8E / 255, alpha: 1)),
            primaryButtonLabel: ShieldConfiguration.Label(text: "Open EarnIt", color: UIColor(red: 0x1A / 255, green: 0x12 / 255, blue: 0x10 / 255, alpha: 1)),
            primaryButtonBackgroundColor: UIColor(red: 0xF5 / 255, green: 0xB8 / 255, blue: 0xA8 / 255, alpha: 1),
            secondaryButtonLabel: ShieldConfiguration.Label(text: "Not now", color: UIColor(red: 0xA8 / 255, green: 0x9A / 255, blue: 0x8E / 255, alpha: 1))
        )
    }
}
