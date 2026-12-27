# Feature review, December 2026

**Works** means it does what it says, apart from the smaller bugs in [BUGS.md](BUGS.md). **Half-built** means part of it is missing. **Broken** means it can't do its job.

iOS is an early version on the `ios-app` branch. It builds in CI, but I only read its code: Screen Time blocking needs a real iPhone, so nothing in the iOS column has been seen working.

## Features by platform

| Feature | Android | iOS (from code) | Chrome extension |
|---|---|---|---|
| Earn Reward Time | Works, second by second | Built, in 10-minute steps. Unused minutes of a session are lost | Works |
| Complete to Unlock | Works | Built, one shared total for all apps | Works. A rule with an app and its own website can't finish |
| Scheduled Block | Works, several windows and chosen days | Built, one window, every day | Works, but editing drops extra windows |
| Blocking apps | Works | Built | Not possible |
| Blocking websites | **Half-built:** Chrome only, and the app doesn't say so | Built, through Screen Time | Works. Embedded players aren't covered |
| "All adult sites" | Works | Possible through app categories | **Broken:** a rule synced from the phone doesn't block them |
| Pausing a rule | Works, with a wait | Missing. A switch turns rules off at once | Works, 10 s wait, 5 minutes only |
| Turning off or deleting a rule | Works, 10 s wait to delete | No wait | No wait to turn off. Two clicks to delete |
| Strict Mode | Works. Can't be bought yet | Missing | Works, with its own timer. The phone's reaches Chrome, but not the other way |
| Deep Work | Works, with gaps for websites. Can't be bought yet | Missing | Missing |
| Benjamin Franklin Mode | Works | Missing | Half-built: you can set a commitment, but not answer in the evening |
| Plan My Tomorrow | Works | Missing | Missing |
| No-feed mode (Instagram, YouTube, LinkedIn) | Not possible | Missing | Works. The 5-video limit is per tab. Posting on LinkedIn was only tested on a stand-in page |
| Analytics | Works for today and the week. No website time | Missing | Missing |
| Insights | **Half-built:** 5 of 13 kinds never appear, and tapping one does nothing | Missing | Missing |
| Cloud Sync | Works | Missing | Works |
| Pro and payments | **Half-built:** prices and screens, but nothing can be bought | Missing | Missing |
| Feedback | Works in the app. The live service wasn't tested | Missing | Missing |
| Home screen widget | Works | Missing | Not possible |
| Setup | Works | Works | Works |

**The biggest gap:** in a release build, nobody can reach Strict Mode, Deep Work, 7-day Analytics or a third active rule, because Pro can't be bought.

## Confusing screens

- **Plan My Tomorrow and Benjamin Franklin Mode are separate**, though both are about planning your day. If a plan is missed, the default is the harshest option: it locks everything.
- **Editing a rule says "Set up your rule"**, as if it were new.
- **Long pauses show as "1440:00".** A 24-hour pause doesn't say which day it ends.
- **"Count Deep Work toward earning" does nothing when switched off.**
- **"7 Days" shows Monday to Sunday**, so on a Tuesday most of it is empty.
- **Analytics says "Today overview" on past days.**
- **The feedback screenshot button stays grey** until a message is written, with no reason given.
- **A PIN-protected rule says "Charger required".**
- **The app is called "EarnitV2"** under its icon, "EarnIt" inside, and the extension was "Orloj" in a few documents.

## Missing basics

- No warning when Android switches off blocking. It just stops.
- No way to delete a Cloud Sync account in the app. Google Play asks for this when an app creates accounts.
- No privacy policy link in the app, and no way to turn off usage statistics, though the policy offers one by email.
- A half-made rule is lost when the phone rotates.
- An app you've uninstalled can't be removed from a rule.

## Worth cutting

| Feature | Why |
|---|---|
| Shake to report | Off by default, and the feedback form already does this |
| Crash follow-up question | The crash has already been reported by then |
| Gemini tracking | About 400 lines to guess when Gemini is open inside the Google app, and it has a bug that pays for hours not spent |
| Unlock count milestones | Not linked to earning or blocking |
| Old time-block screens, the old setup flow, leftovers from countdown protection and unused rule-builder steps | Replaced, but still in the code |
| Firebase Analytics | Unused, adds the advertising ID permission, and makes the app bigger |

## Top 5 recommendations

Ranked by value to users against effort. None are built.

| # | Change | Why | Effort |
|---|---|---|---|
| 1 | **Warn when blocking stops.** A notification if Accessibility or Usage Access is switched off | The app's one promise can fail silently. Phone makers and updates do switch these off | Small |
| 2 | **Same 10-second wait in Chrome** when turning off or deleting a rule | On the phone it takes a wait. In Chrome it takes one click | Small |
| 3 | **Account deletion, a privacy policy link and a usage statistics switch** | Likely needed before a Play Store release, and the policy already promises some of it | Small to medium |
| 4 | **Block websites in other browsers**, or offer to lock them | Opening Firefox or Samsung Internet gets past every website rule | Medium |
| 5 | **Real payments with Google Play** | Until then, nobody can use the Pro features or pay for them | Large |

Payments are last only because of the effort. If a paid launch is the goal, start there.
