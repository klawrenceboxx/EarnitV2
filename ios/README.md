# EarnIt for iOS

SwiftUI port of the Android EarnItV2 app, built on Apple's Screen Time API
(FamilyControls, ManagedSettings, DeviceActivity). Same three rule types as Android:

| Rule | How it works on iOS |
| --- | --- |
| Earn Reward Time | A DeviceActivity monitor fires every 10 min of earn-app use and credits 1, 2 or 5 min. "Use N min" lifts the shield until N min of blocked-app use, then re-locks. |
| Complete to Unlock | Blocked apps stay shielded until the earn apps reach the required minutes today. |
| Scheduled Block | Blocked apps are shielded during a daily window. |

Targets: `EarnIt` (app), `EarnItMonitor` (DeviceActivity monitor), `EarnItShield` (blocked screen),
`EarnItShieldAction` (blocked-screen buttons). They share rules and the daily ledger through the
App Group `group.com.kaleel.earnit`.

## Build

Needs a Mac with Xcode 16+. CI (`.github/workflows/ios.yml`) checks that it compiles on every push.

```sh
brew install xcodegen
cd ios && xcodegen && open EarnIt.xcodeproj
```

Team ID (WZWAP9BGY4) is already set in `project.yml`. Run on a real iPhone or iPad.
Screen Time blocking does not work in the simulator.

## Before TestFlight

1. In the Apple Developer portal, register the four bundle IDs and the App Group.
2. Request the **Family Controls (Distribution)** entitlement for each of the four bundle IDs
   (developer.apple.com/contact/request/family-controls-distribution). Development builds work
   without it; TestFlight and App Store builds do not. Approval has taken days to weeks.
3. Create the app in App Store Connect, archive in Xcode, upload, add yourself as an internal tester.

## Known gaps

- Unused minutes from a spend session are lost if the 60-minute grace window ends first.
- Earned time resets at midnight (same as Android).
- No subscription/paywall yet (StoreKit 2 is the next step).
