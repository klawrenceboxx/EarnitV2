import SwiftUI

struct OnboardingView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        ZStack {
            Theme.background.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 24) {
                Spacer()
                Image(systemName: "hourglass")
                    .font(.system(size: 44, weight: .semibold))
                    .foregroundStyle(Theme.accent)
                Text("Screen time you earn.")
                    .font(.largeTitle.bold())
                    .foregroundStyle(Theme.text)
                Text("EarnIt keeps your distracting apps locked. Time in the apps that move you forward earns minutes you can spend on them.")
                    .font(.body)
                    .foregroundStyle(Theme.secondary)
                VStack(alignment: .leading, spacing: 12) {
                    step("1", "Allow Screen Time access, so EarnIt can lock apps.")
                    step("2", "Pick the apps that earn time and the apps to lock.")
                    step("3", "Earn minutes, then spend them when you want.")
                }
                Spacer()
                Button {
                    Task { await model.requestAuthorization() }
                } label: {
                    Text("Allow Screen Time access")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 16)
                        .background(Theme.accent, in: Capsule())
                        .foregroundStyle(Theme.background)
                }
                Text("Your app choices stay on this device. Apple never shows EarnIt which apps you use.")
                    .font(.footnote)
                    .foregroundStyle(Theme.secondary)
            }
            .padding(24)
        }
        .alert("Something went wrong", isPresented: .constant(model.errorMessage != nil)) {
            Button("OK") { model.errorMessage = nil }
        } message: {
            Text(model.errorMessage ?? "")
        }
    }

    private func step(_ number: String, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Text(number)
                .font(.subheadline.bold())
                .frame(width: 26, height: 26)
                .background(Theme.card, in: Circle())
                .overlay(Circle().stroke(Theme.border))
                .foregroundStyle(Theme.accent)
            Text(text).foregroundStyle(Theme.text)
        }
    }
}
