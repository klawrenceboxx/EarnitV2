# Orloj for Chrome

The Chrome version of Orloj (formerly EarnIt). Distracting sites stay closed until you earn them,
using the same rules as the Android app in this repo.

## Install it (developer mode, about a minute)

1. Download `orloj-chrome.zip` and unzip it (or use this `chrome-extension/` folder directly).
2. Open `chrome://extensions` and switch on **Developer mode** (top right).
3. Click **Load unpacked** and pick the unzipped folder (the one with `manifest.json`).
4. Pin Orloj from the puzzle-piece menu. The rules page opens on first install.

## How it works

Three rule types, matching `EarnItRuleStore.RuleType` on Android:

| Type | On the web |
|---|---|
| **Earn Reward Time** | Focus time on "earn" sites builds a balance for blocked sites at 10:1, 10:2 or 10:5. Blocked sites spend it second by second; a pill in the corner shows what's left, and the site closes at zero. |
| **Complete to Unlock** | Spend N minutes on each listed site; the blocked sites then open for the rest of the day. Optional daily commitment (Benjamin Franklin mode) asks what you'll get done before anything unlocks. |
| **Scheduled Block** | Hard block during the chosen days and hours. |

**Strict Mode** (ported from `StrictModeStore.kt` / `StrictModePolicy.kt`): pick how long it lasts
(1 h, 24 h, 7 days, custom hours up to 30 days, or until you turn it off) and how long turning it off early
takes (10 min to 24 h). After a 30-second grace period to cancel, every rule that's switched on is locked:
no editing, pausing, switching off or deleting (new rules can still be added). Chrome's extensions page is
redirected so Orloj can't be disabled from there. Turning it off early means starting the countdown and
confirming once it reaches zero.

Shared behaviour with Android:
- Days are 1 = Mon … 7 = Sun; time windows can run overnight (22:00 → 06:00).
- Balances reset at midnight and whenever a rule's sites, rate or schedule change (`RewardLedger.signature`).
- Time only earns inside the rule's schedule.
- When several rules match, the denial order is Scheduled → Daily commitment → Complete → Out of time (`RuleAccessEvaluator`).
- Domain normalising/matching follows `BlockedDomain.kt` (`www.`/`m.` stripped, subdomains match).
- Pausing takes a 10-second countdown first, then pauses the rule for 5 minutes.

Web-specific choices:
- Time counts only while a tab is visible **and** its window has focus.
- After 3 minutes with no mouse/keyboard input, earning stops (spending a playing video still counts). A locked screen counts for nothing.
- Earning is derived from total focus seconds (`floor(seconds × rate / 10)`), so 1-second ticks never lose fractions.

## Code layout

```
manifest.json          MV3 manifest
src/core/rules.js      Pure rule engine + ledger (no chrome.* calls; port of the Kotlin logic)
src/core/strict.js     Pure Strict Mode lifecycle
src/background.js      Service worker: state, gating, message API
src/content.js         Heartbeat on each page + remaining-time pill
src/ui/                Popup, rules page (options), blocked page
test/                  Node tests for the engine and Strict Mode
```

State lives in `chrome.storage.local` under `rules`, `ledger`, `pauses`, `commitments`, `blockedAttempts`, `strict`.
Rule JSON keeps Android's field names (`type`, `blockedDomains`, `rewardSecondsPerProductiveSecond`,
`activeDays`, `timeWindows`, `requiresDailyCommitment`, …) with web stand-ins for apps
(`earnDomains` for `productiveApps`, `requirements[].domain` for `requirements[].app`),
so one schema can back cross-device sync later.

## Develop

```bash
npm test        # engine tests (Node 20+)
npm run zip     # builds orloj-chrome.zip for sharing / Web Store upload
```

After editing, hit the reload icon on the Orloj card in `chrome://extensions`.

## Not in this version yet

- Strict Mode limits: Chrome always lets someone right-click the toolbar icon and choose "Remove from Chrome", and Incognito windows skip Orloj unless "Allow in Incognito" is switched on before Strict Mode starts (the setup dialog checks this). A truly unremovable lock needs Chrome enterprise policy or a desktop companion app.
- Deep Work sessions, analytics screens, Pro paywall / sync (no backend exists yet; the Android app is local-only too).
- Chrome Web Store listing.
