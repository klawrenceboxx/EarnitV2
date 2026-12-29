# EarnIt for Chrome

The Chrome version of EarnIt. Distracting sites stay closed until you earn them,
using the same rules as the Android app in this repo.

## Install it (developer mode, about a minute)

1. Download `orloj-chrome.zip` and unzip it (or use this `chrome-extension/` folder directly).
2. Open `chrome://extensions` and switch on **Developer mode** (top right).
3. Click **Load unpacked** and pick the unzipped folder (the one with `manifest.json`).
4. Pin EarnIt from the puzzle-piece menu. The rules page opens on first install.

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
redirected so EarnIt can't be disabled from there. Turning it off early means starting the countdown and
confirming once it reaches zero.

**Sync with your phone** (v0.3): on the rules page, sign in with the same email as the EarnIt app on
your Android phone (Settings → Cloud Sync). Rules and today's earned time are then shared:

- A rule made on the phone shows up here. Its phone apps are kept and, for common apps, enforced on
  their websites too (Instagram → instagram.com, YouTube → youtube.com, Duolingo → duolingo.com; see
  `APP_WEB_DOMAINS` in `src/core/rules.js`). Sites added here are kept on the phone.
- Time earned on the phone can be spent here, and the other way round. Complete-to-Unlock progress
  adds up across devices (Lichess on the phone + lichess.org here count toward the same target).
- Your daily commitment and its evening answer are shared too, and the phone tells Chrome whether its Strict Mode is on.
- Syncs every minute and right after a rule changes. On/off and pauses stay per device;
  while Strict Mode locks a rule, edits or deletes from the other device don't apply to it.
- Needs the Supabase URL and publishable key in `src/sync/config.js`. Contract: `docs/CLOUD_SYNC.md`.

**No-feed mode** for Instagram, YouTube and LinkedIn (Settings, one switch each, off by default; called research mode up to
0.4.8 and still in the code and saved settings). "Search, post and view profiles for free. The feed stays locked." While an
Earn Reward Time or Complete to Unlock rule is active for the site:

- Open, without spending Reward Time: search, profiles or channels, single posts and videos, writing and publishing a post,
  comments under a post, and YouTube Studio.
- Locked, even with Reward Time left or the requirements done: the home feed, Reels, Shorts, Explore, notifications, stories,
  messages, subscriptions, and on LinkedIn My Network and jobs. To use that time, switch No-feed mode off.
- After 5 videos or posts in a row in one tab, the next has to be picked from a profile, channel or search.
- YouTube: suggested videos are hidden and a video stops at its end instead of playing the next; a Short can be opened on its
  own in the ordinary player. Instagram: reel links open as `/p/<id>/`, because `/reel/<id>/` leads on to the endless Reels feed.
- Notifications open in a panel on Instagram and YouTube, so the button is hidden. On Instagram it's found by its English label.
- LinkedIn's composer opens on top of the feed (`/feed/?shareActive=true`, then plain `/feed/`). Everything but the site's own
  windows is hidden there, and loading `/feed/` again locks it.
- After publishing on LinkedIn or Instagram the tab goes to a "Posted" screen. EarnIt knows from the address of the publish
  request (`webRequest`; it doesn't read or keep what's in it) or from LinkedIn's own success message. These addresses aren't
  documented and can change; then the feed stays hidden and a button leads on.

Scheduled Blocks and an unanswered daily commitment still lock everything, and a paused rule or one outside its schedule
leaves the site alone. It can be turned off but not on while Strict Mode is on. The settings are per browser and don't sync.
See `src/core/research.js`.

**Signing in** to LinkedIn, Instagram and Facebook always works, whatever the rules, No-feed mode or a Scheduled Block say:
sign-in, security-check and "allow this app" pages are open and don't spend Reward Time. A rule covers a whole domain, so
these used to be locked too, which stopped connecting an account to another app. The exact pages are in `src/core/signin.js`;
where they lead next is judged as usual.

Shared behaviour with Android:
- Days are 1 = Mon … 7 = Sun; time windows can run overnight (22:00 → 06:00).
- Balances reset at midnight. Editing a rule keeps the time already earned and spent today.
- Time only earns inside the rule's schedule.
- When several rules match, the denial order is Scheduled → Daily commitment → Complete → Out of time (`RuleAccessEvaluator`).
- Domain normalising/matching follows `BlockedDomain.kt` (`www.`/`m.` stripped, subdomains match).
- Pausing takes a 10-second countdown first, then pauses the rule for 5 minutes.

Web-specific choices:
- Earning counts only while a tab is visible **and** its window has focus.
- Spending counts then too, and whenever the tab is playing sound: behind another window, in a hidden tab, or with the
  screen locked. Two tabs playing at once cost one second per second. A silent page out of focus costs nothing.
- After 3 minutes with no mouse/keyboard input, earning stops (spending a playing video still counts). A locked screen counts for nothing unless the tab is playing sound.
- Earning is derived from total focus seconds (`floor(seconds × rate / 10)`), so 1-second ticks never lose fractions.

## Code layout

```
manifest.json          MV3 manifest
src/core/rules.js      Pure rule engine + ledger (no chrome.* calls; port of the Kotlin logic)
src/core/strict.js     Pure Strict Mode lifecycle
src/core/research.js   Pure No-feed mode (Instagram, YouTube, LinkedIn): which pages stay open, videos in a row
src/core/signin.js     Pure list of the sign-in pages that are always open
src/core/sync.js       Pure sync parts: rule payload codec, merge planner, shared ledger sums
src/sync/              Supabase client, sync pass, config (URL + publishable key)
src/background.js      Service worker: state, gating, message API
src/content.js         Heartbeat on each page + remaining-time pill
src/ui/                Popup, rules page (options), blocked page
test/                  Node tests for the engine and Strict Mode
```

State lives in `chrome.storage.local` under `rules`, `ledger`, `pauses`, `commitments`, `blockedAttempts`, `strict`,
`sync` (account, rule journal, device id) and `remoteLedger` (other devices' time today).
Rule JSON keeps Android's field names (`type`, `blockedDomains`, `rewardSecondsPerProductiveSecond`,
`activeDays`, `timeWindows`, `requiresDailyCommitment`, …) with web stand-ins for apps
(`earnDomains` for `productiveApps`, `requirements[].domain` for `requirements[].app`),
so one schema can back cross-device sync later.

## Develop

```bash
npm test        # engine tests (Node 20+)
npm run zip     # builds orloj-chrome.zip for sharing / Web Store upload
```

After editing, hit the reload icon on the EarnIt card in `chrome://extensions`.

## Not in this version yet

- Strict Mode limits: Chrome always lets someone right-click the toolbar icon and choose "Remove from Chrome", and Incognito windows skip EarnIt unless "Allow in Incognito" is switched on before Strict Mode starts (the setup dialog checks this). A truly unremovable lock needs Chrome enterprise policy or a desktop companion app.
- Deep Work sessions, analytics screens, Pro paywall. Chrome's Strict Mode doesn't reach the phone.
- Chrome Web Store listing.
