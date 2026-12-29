# Privacy Policy — EarnIt

**Effective date:** August 6, 2026
**Last updated:** December 26, 2026

---

## Overview

EarnIt is a productivity app that helps you manage your screen time by requiring productive app usage before accessing distracting apps. This policy explains what data EarnIt collects, why, and how it is handled.

**The short version:** Almost everything EarnIt does stays on your device. We do not sell your data. An account is needed only for Cloud Sync. What leaves your device is crash reports, product analytics, feedback you choose to submit and, only if you turn on Cloud Sync, your Rules, daily Reward Time totals, daily commitments and whether Strict Mode is on. If Android backup is on, Android also keeps a copy of most of the app's data in your own Google account.

---

## 1. Data We Collect

### 1.1 Data stored on your device only

The following data is created and stored entirely on your device. EarnIt does not send it to us, except for what Cloud Sync uploads if you turn it on (section 1.6). If Android backup is on, Android copies it to your own Google account, apart from Cloud Sync sign-in details and Strict Mode settings.

| Data | Purpose |
|---|---|
| Your Rules (earn apps, blocked apps, schedules) | Core app functionality — blocking and unblocking apps |
| Reward time balances | Tracking how much reward time you have earned and used |
| App usage duration (via Android Usage Access) | Calculating productive time earned; powering the Analytics screen |
| Daily commitments (Benjamin Franklin Mode) | Storing the commitments you write for yourself each day |
| Deep Work session state | Managing Deep Work focus sessions |
| Onboarding and setup progress | Remembering whether you have completed setup |
| Analytics history | Populating the Today and 7-day analytics views |

**We do not upload your app usage history. Your Rules, daily Reward Time totals and commitments are uploaded only if you turn on Cloud Sync.**

### 1.2 Anonymous installation identifier

When you first open EarnIt, a random UUID is generated and stored on your device. This identifier:

- Is not linked to your name, email or Google account, unless you give us your email in a feedback form: that form also includes this identifier
- Is used only to de-duplicate crash reports and analytics events from the same device across sessions
- Is shared with PostHog (analytics) and Firebase Crashlytics (crash reporting) as described below

You can reset this identifier by clearing the app's data in Android Settings.

### 1.3 Anonymous product analytics (PostHog)

EarnIt uses [PostHog](https://posthog.com) to collect anonymous usage events. These events help us understand how the app is used so we can improve it.

Examples of events collected:
- App opened, screens viewed
- Rule created or deleted
- Feedback submitted
- Onboarding steps completed
- A Deep Work session finished, and how long it lasted
- A Rule paused, and for how many minutes
- A blocked app or website was opened, and the type of Rule that blocked it (not which app or website)

**What is NOT collected in analytics:** the names of your apps or websites, the content of your commitments, how long you use each app, or any content you type.

PostHog also records standard device details with each event: device model, Android version, language, time zone, network type and carrier, and an approximate location worked out from your IP address.

PostHog's privacy policy: [https://posthog.com/privacy](https://posthog.com/privacy)

Data is associated only with your anonymous installation ID. PostHog is configured with `captureScreenViews = true` and automatic error tracking.

### 1.4 Crash reports (Firebase Crashlytics)

EarnIt uses [Firebase Crashlytics](https://firebase.google.com/products/crashlytics) to automatically report app crashes. Crash reports include:

- The exception type, its message and a stack trace. PostHog receives these too
- Your anonymous installation ID
- Device model, Android version, and app version
- The screen or route where the crash occurred

Crash reports do **not** include your Rules, usage data, commitments, or any other personal content.

Firebase's privacy policy: [https://firebase.google.com/support/privacy](https://firebase.google.com/support/privacy)

### 1.5 Feedback you voluntarily submit

If you choose to submit feedback through the in-app feedback form, we collect:

- Your feedback category (Bug, Suggestion, or Other)
- The message you write
- Your email address, if you choose to provide it (optional)
- A screenshot, if you choose to attach one (optional)
- Technical diagnostics: app version, Android version, device model, language, the screen you were on, how many Rules of each type are active (not their content), whether Strict Mode is on, permission status, whether the device was online, how long the app had been running, a session ID, and your anonymous installation ID

Feedback is submitted to our backend (Supabase) and used only to understand and respond to your report. If you provide an email address, we may reply to your feedback. We will not use your email for marketing.

Feedback data is stored securely and deleted when no longer needed for support purposes.

### 1.6 Cloud Sync (optional, off by default)

Cloud Sync keeps your Rules and today's Reward Time matched across your devices, including the Orloj Chrome extension. It is off until you sign in from Settings > Cloud Sync (or the extension's rules page). If you never sign in, nothing in this section applies to you.

When Cloud Sync is on, we store on our backend (Supabase):

- Your email address, used only to sign you in with a one-time code
- Your Rules: the apps you earn with, the apps and websites you block (app identifiers, app names, and website domains), exchange rate, schedule, and requirements
- A random device identifier and the time each Rule was last changed, used to merge changes between devices
- Per Rule, per day and per device: how many seconds of Reward Time were earned and spent, and how many seconds of each Complete-to-Unlock requirement were done. Each device deletes its own totals after seven days
- Your daily commitment (Benjamin Franklin Mode): what you wrote, why it matters, and your evening answer and reflection. These are kept until your account is deleted
- Whether Strict Mode is on, so the Chrome extension can follow it

Cloud Sync does **not** upload your app usage history (which apps you opened and when), analytics, or Deep Work sessions.

Only your signed-in account can read or change your synced Rules. We do not use your email for marketing. Signing out stops syncing and leaves your Rules on your device. To have your account and synced Rules deleted, contact us at the email below.

---

## 2. Permissions We Request

| Permission | Why we need it |
|---|---|
| **Accessibility Service** | Required to detect which app is in the foreground so EarnIt can enforce your Rules. EarnIt reads which app is in the foreground. In Chrome it also reads the address bar, to know which website is open. It keeps no history of the sites you visit and does not collect the content of pages or apps. |
| **Usage Access** (`PACKAGE_USAGE_STATS`) | Required to measure how long you spend in your productive (Earn) apps, so we can calculate Reward Time earned. This data stays on your device. |
| **Do Not Disturb access** | Optional. Used to silence notifications during a Deep Work session, and to turn them back on afterwards. |
| **Post Notifications** | Used to send optional daily commitment reminders for Benjamin Franklin Mode. You can disable these at any time in your device's notification settings. |
| **Receive Boot Completed** | Used to reschedule Benjamin Franklin Mode notification reminders after your device restarts. |
| **Schedule Exact Alarm** | Used to deliver Benjamin Franklin Mode reminders at your chosen times. |
| **Internet** | Used to submit feedback, send anonymous analytics events and crash reports, and sync the data in section 1.6 if you turn on Cloud Sync. |

---

## 3. Data Sharing

We do not sell your data. We do not share your data with advertisers or data brokers.

Data is shared only with the following service providers, and only to the extent described in this policy:

| Provider | Purpose | Data shared |
|---|---|---|
| PostHog | Anonymous product analytics | Anonymous events, installation ID |
| Firebase (Google) | Crash reporting | Crash diagnostics, installation ID |
| Supabase | Feedback storage; optional Cloud Sync | Feedback submissions (only when you submit feedback); your email and the data in section 1.6 (only if you turn on Cloud Sync) |

All providers are used solely to operate and improve EarnIt.

---

## 4. Data Retention

| Data type | Retention |
|---|---|
| On-device data (Rules, usage, commitments) | Kept until you clear the app's data or uninstall. A copy may stay in your Google account's Android backup |
| Anonymous analytics events | Retained by PostHog per their data retention settings |
| Crash reports | Retained by Firebase Crashlytics per their data retention settings |
| Feedback submissions | Retained as long as needed for support purposes, then deleted |
| Cloud Sync account, synced Rules and commitments | Kept until you ask us to delete your account |

---

## 5. Children's Privacy

EarnIt is not directed at children under the age of 13. We do not knowingly collect personal information from children under 13. If you believe a child under 13 has submitted personal information through the feedback form, please contact us and we will delete it promptly.

---

## 6. Your Choices and Controls

- **Analytics:** Anonymous analytics are enabled by default. If you wish to opt out, contact us at the email below and we will provide instructions.
- **Crash reports:** Crash reporting is enabled by default to help us fix bugs. If you wish to opt out, contact us.
- **Feedback:** Submitting feedback is entirely optional. Email and screenshot fields are optional within the form.
- **Cloud Sync:** Off by default. Sign out at any time in Settings > Cloud Sync; contact us to delete your account and synced Rules.
- **Notifications:** You can disable Benjamin Franklin Mode reminders at any time in Android Settings > Apps > EarnIt > Notifications.
- **App data:** You can clear all on-device data by going to Android Settings > Apps > EarnIt > Storage > Clear Data.

---

## 7. Security

We take reasonable technical measures to protect the data we process:

- Feedback submissions are transmitted over HTTPS
- Analytics and crash reporting services use encrypted transport
- On-device data is protected by Android's standard app sandboxing

---

## 8. Changes to This Policy

We may update this policy from time to time. When we do, we will update the "Last updated" date at the top. If changes are significant, we will note them in the app's release notes. Continued use of EarnIt after changes constitutes your acceptance of the updated policy.

---

## 9. Contact

If you have questions about this privacy policy or want to make a data request, contact us at:

**Email:** [kaleellawrenceboxx@gmail.com]

---

*EarnIt is built by an independent developer. This policy applies to the EarnIt Android application.*
