import SwiftUI

@main
struct EarnItApp: App {
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            Group {
                if model.isAuthorized {
                    HomeView()
                } else {
                    OnboardingView()
                }
            }
            .environmentObject(model)
            .preferredColorScheme(.dark)
            .tint(Theme.accent)
            .onChange(of: scenePhase) { phase in
                if phase == .active { model.refresh() }
            }
        }
    }
}
