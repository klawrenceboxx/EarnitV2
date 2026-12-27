# Bug review, December 2026

Covers the Android app, the Chrome extension and what they share. The iOS app lives on its own branch and was not reviewed.
All Critical and High bugs are fixed here, and one Medium bug that needed a decision. The other Medium and Low bugs are listed, not fixed.

**How each bug was shown**

| Mark | Meaning |
|---|---|
| Test | An automated test shows it. For fixed bugs, that test is in the project and passes now |
| New test | The test uses code the fix added, so it can't run on the old code. The old behaviour was shown another way or read in the code |
| Emulator | Seen on Android 16 before the fix and gone after it |
| Chrome | Seen in real Chrome before the fix and gone after it |
| Read | Followed in the code, not reproduced |

**Run the checks**

- `./gradlew test`: 584 tests, all pass. One failed before this work.
- `node --test chrome-extension/test/*.test.js`: 81 tests, all pass.
- `node scripts/blocking-checks.mjs`: 18 blocking checks on an emulator. All pass now. Of the first 15, 11 failed on the old build.
- Tests that need an emulator (`connectedAndroidTest`): 29 run, 6 fail. The same 6 failed before; they look for wording and layouts that have since changed. They are in `AnalyticsScreenTest`, `FeedbackScreenTest`, `PremiumScreenTest` (2) and `WebsitePickerTest` (2).

## What was reviewed

| Area | Flows |
|---|---|
| Blocking apps | open, reopen, keyboard, notification shade, sleep, schedule start and end, pause end, restart, process killed, update, permission lost, clock changed |
| Blocking websites | Chrome, in-app tabs, scrolled and full-screen pages, adult category, extension redirect and block page, preloading |
| Earning and spending | earn apps, Complete to Unlock, Deep Work credit, editing rules, midnight, crashes, several devices |
| Rules | create, edit, pause, delete, conflicts between rules, free limit |
| Strict Mode | PIN, charger, chosen length, turning off, backup and restore |
| Deep Work, Benjamin Franklin Mode, Plan My Tomorrow | start, finish, reminders, lock, calls and alarms during a lock |
| Cloud Sync | sign in and out, conflicts, deleted rules, Strict Mode signal, offline |
| Everything else | setup, analytics, feedback, Pro screens, privacy, backups, secrets in the project |

Payments: none exist yet. The Pro screens use a stand-in, so there was nothing to test with a test payment.

## Critical (2, both fixed)

**1. A rule could block the phone app and the call screen.** Emulator, Test. `6f2edee`
Lock Phone in a rule, then open the dialer or take a call: the block screen covered it. Calls, emergency screens, the home screen, the keyboard and Android's own screens can no longer be blocked or picked.

**2. Deep Work left the phone in total silence.** Emulator, Test. `6b59a13`
Allow Do Not Disturb access, start Deep Work with a goal and leave EarnIt. Calls and alarms stayed silent during the session, and after it until EarnIt was opened. Now calls, alarms and priority contacts get through, and the end of the session restores sound by itself.

## High (fixed)

### Getting past a block

| # | Bug and how to see it | Shown by | Fix |
|---|---|---|---|
| 3 | **A blocked app stayed open** if you reopened it within 2 seconds, if EarnIt was updated or switched on while it was open, or after moving the clock back a day | Emulator, Test | `fc8bb93` |
| 4 | **Opening the keyboard or notification shade made a reward app free.** Open one with time left, pull the shade down and close it: spending stopped | Emulator, Test | `fc8bb93` |
| 5 | **An app already open when its schedule started, or its pause ended, was never locked** | Emulator | `981c500` |
| 6 | **A scrolled or full-screen web page was free.** Chrome hides its address bar, and EarnIt lost the site. 10 s cost 0 s | Emulator, New test | `9da0399` |
| 7 | **Blocked sites opened in in-app tabs**, as when tapping a link inside another app. They also stayed open when time ran out on a scrolled page | Emulator | `743c6b8` |
| 8 | **The block screen for "All adult sites" closed itself** | Test | `0b0a1ae` |
| 9 | **Chrome: open tabs were free after the extension updated or was installed**, until reloaded | Chrome, Test | `b18853a` |
| 10 | **Deleting a rule took one tap**, while editing it took a 10-second wait. A leftover "Temporary Rule management" panel on Home skipped every wait | Read, New test | `86087fc` |

### Reward Time that was wrong

| # | Bug and how to see it | Shown by | Fix |
|---|---|---|---|
| 11 | **Editing a rule refunded the day's spent time.** Spend it all, change the ratio, and it was back. In Chrome this happened with time earned on the phone | Test | `ddcf989`, `5b75556` |
| 12 | **Earning lost time to rounding.** Many short visits to an earn app paid less than one long one | Test | `29519c9` |
| 13 | **Reward Time ran down while the phone slept.** 60 s asleep cost 61 s. The first fix still missed a window event that arrives just after the screen goes off | Emulator, Test | `88dbedb`, `6d3e50e` |
| 14 | **A crashed earn app kept earning.** It earned 36 s in the 35 s after it died. The same for an app left open when the phone turns off | Emulator, New test | `78ec457` |

### Strict Mode

| # | Bug and how to see it | Shown by | Fix |
|---|---|---|---|
| 15 | **Charger protection ignored the charger when the battery was full or its charging was limited**, and switching from PIN to charger did nothing. This is Kaleel's own fix from another branch | Test | `04a5ca1` |
| 16 | **Waiting out the PIN delay could count for nothing.** Open EarnIt too late and the wait started again | Test | `3d45a70` |
| 17 | **A restored backup could lock Strict Mode on forever**, because the right PIN no longer matched | Test | `52ee8e9` |
| 18 | **Several changes that loosen a rule needed no unlock:** adding an earn app, turning off the daily commitment, turning off Plan My Tomorrow | Test, New test | `68e9039`, `4c941f2` |
| 19 | **Saving a rule switched off another rule that locks the same app**, even under Strict Mode | Test | `bae6a72` |
| 20 | **The chosen length was ignored.** Strict Mode for 1 hour never ended | New test | `bde722e` |

### Chrome and sync

| # | Bug and how to see it | Shown by | Fix |
|---|---|---|---|
| 21 | **Signing out and back in overwrote newer rules and brought deleted ones back**, on both Android and Chrome | Test | `915b987`, `2f48a7b` |
| 22 | **A lost, wiped or reinstalled phone locked Chrome in Strict Mode forever.** After 3 days without word from it, Chrome now lets go | Test | `0f37ab8` |
| 23 | **Chrome undid rule edits made on the phone right after its Strict Mode ended** | Test | `b5ce326` |
| 24 | **Chrome preloading a blocked page replaced the tab in use** with the block page | Chrome, Test | `269affe` |

### Fixed after a decision

| # | Bug and how to see it | Shown by | Fix |
|---|---|---|---|
| 28 | **Chrome: a video kept playing for free when Chrome wasn't the focused window.** Play one on a reward site and click another program or tab: spending stopped. 15 s cost 0 s, now 15 s. Decision: any tab playing sound costs time | Chrome, Test | `b4618aa` |
| 39 | **Deleting a rule and making it again refunded the day** (Medium). A new rule was paid for all of today's time in its earn apps: 43 s on the emulator, now 0. Decision: a rule earns only from when it is made | Emulator, New test | `7903049` |

### Alarms, privacy and numbers

| # | Bug and how to see it | Shown by | Fix |
|---|---|---|---|
| 25 | **A missed plan covered an alarm ringing on the lock screen.** It kept ringing behind the lock screen | Emulator | `339a0a5` |
| 26 | **The privacy policy said commitments are never uploaded, but Cloud Sync uploads them.** Android's permission page said EarnIt only detects Instagram | Test | `ea02814` |
| 27 | **Analytics showed old numbers when reopened** | Emulator | `5370418` |

Also fixed: the insight that claimed EarnIt caused a change (`f67d78e`), whose test was already failing.

### Things that now behave differently

- Deep Work lets calls, alarms and priority contacts through.
- When two rules lock the same app, both stay on and the app needs time in both. Chrome already worked this way.
- Adding an earn app counts as loosening a rule. Two existing tests said the opposite, so they were changed.
- Editing a rule keeps the time earned and spent that day. The extension used to clear both, and one test expected that.
- A tab playing sound on a reward site costs time even when it is hidden, behind another window or behind a locked screen. It never earns there. A silent video out of focus is still free.
- A new Earn Rule starts at zero, even if its earn apps were already used today. Rules from before this version keep their day. Complete to Unlock rules still count the whole day.
- The extension asks for one more permission, `scripting`, to reach tabs that are already open.

## Medium (not fixed)

### Getting past a block

| # | Bug and how to see it | Shown by |
|---|---|---|
| 29 | Picture-in-picture and split screen: keep a reward video in the corner and it stops costing time | Read |
| 30 | Blocking Chrome itself does nothing on the new tab page, the tab list or installed web apps | Read |
| 31 | A site listed in a switched-off rule opens even when another rule blocks Chrome | Read |
| 32 | Some addresses can't be read, so the site isn't blocked: `reddit.com/?\|`, `reddit.com:8443` | Test for the parsing |
| 33 | Deep Work: websites in rules other than the linked one stay open, and its block screen can close by itself when Reward Time is left | Read |
| 34 | During a call, a missed plan switches the user's normal rules off | Read |
| 35 | Moving the clock forward ends the PIN wait or a timed Strict Mode at once, on the phone and in Chrome | Read |
| 36 | "All adult sites" set on the phone isn't applied in Chrome | Test |
| 37 | Chrome: one failed message from a page stops spending in that tab | Test |

### Reward Time

| # | Bug and how to see it | Shown by |
|---|---|---|
| 38 | Changing the date or time zone and back refunds spent time | Test |
| 40 | Using an earn app during Deep Work is paid twice | Read |
| 41 | A Gemini session saved before a restart is paid for the whole gap, 8 hours in the test | Test |
| 42 | Chrome: a Complete to Unlock rule that lists an app and its own website can never be finished | Test |

### Getting stuck

| # | Bug and how to see it | Shown by |
|---|---|---|
| 43 | "Strict Mode needs attention" has no way out | Read |
| 44 | A pause or delete request that was abandoned stops the charger from turning Strict Mode off, for up to 7 days, with no message | Test |
| 45 | The same app can be both required and locked, which can't be satisfied | Test |
| 46 | An uninstalled app can't be removed from a rule | Read |
| 47 | Locking the phone during Deep Work's 3-second countdown means it never starts | Read |

### Rules, sync and screens

| # | Bug and how to see it | Shown by |
|---|---|---|
| 48 | Nothing tells you when Accessibility or Usage Access is switched off, so blocking stops silently | Read |
| 49 | Rotating the phone while building a rule loses it | Read |
| 50 | Save drops hours or requirements still being typed | Read |
| 51 | If a pause ends while its rule is being edited, the rule stays off | Read |
| 52 | "View rule" on the block screen can open the wrong screen and discard an unfinished rule | Read |
| 53 | Chrome: editing a rule's hours deletes its other time windows | Chrome |
| 54 | Chrome: the rules page redraws while in use and drops clicks | Chrome |
| 55 | Chrome: in Incognito the block page is a Chrome error page. The site is still blocked | Chrome |
| 56 | A device whose clock is ahead wins every sync conflict | Test |
| 57 | An older app version can overwrite a rule saved by a newer one | Test |
| 58 | Sync on the free plan can switch off a rule that was active | Test |
| 59 | The feedback service's limit on repeated messages is too weak. Needs a server update | Read |
| 60 | Reminders stay off after a force-stop until a restart | Read |
| 61 | The streak shows 0 every morning until that day's commitment is done | Read |

### Privacy and Analytics

| # | Bug and how to see it | Shown by |
|---|---|---|
| 62 | Firebase Analytics is included but unused, and adds the advertising ID permission. This affects the Play data form | Read |
| 63 | After a crash EarnIt says "Nothing is sent unless you submit it", but a crash report has already been sent. The policy also offers an opt-out that doesn't exist | Read |
| 64 | Insights disappear after being viewed a few times in a day | Test |
| 65 | Comparisons with last week can use a week Android has partly deleted | Read |
| 66 | On some phone brands the home screen counts as screen time | Read |

## Low (not fixed)

**Blocking and earning:** the block screen can show an old message (Read). Earning across midnight loses the part after midnight (Read). Reinstalling counts today's earned time twice across devices (Read). Chrome: translated and AMP copies of a blocked site open (Test). Chrome: a full disk stops blocking (Test).

**Strict Mode:** unlimited PIN guesses. A Back button that does nothing. A PIN-protected rule says "Charger required" (Test). Chrome: the settings reset page isn't guarded (Chrome).

**Rules:** one damaged rule record crashes the app (Test). A tab in an app's name drops its requirement (Test). "Select all" picks up websites. Editing a rule is titled as if it were new. A Deep Work link is saved before the rule is. An edit can land on the wrong rule if the list changes meanwhile. (All Read unless marked.) The wait countdown runs in the background.

**Commitments and plans:** an evening check-in set after midnight locks in the morning (Read). "Snooze 1h" leaves the notification up. A restored backup can lock a new phone during setup. A lock screen shortcut can do nothing.

**Sync:** emoji cut in half in long names, and a cleared name comes back (Test). Signing out during a refresh signs back in (Test). Syncing fails after about 500 records, roughly 16 months of daily commitments. Moving the clock back pauses syncing. The phone syncs only when you switch apps.

**Chrome screens:** Save needs a second click after typing a site. A half-typed commitment is wiped by a sync. The timer pill can vanish while spending goes on. (All seen in Chrome.)

**Analytics, feedback and building:** nonsense insights on the Today tab (Test). Analytics hangs on Lord Howe Island's half-hour clock change (Test). Beta crash reports arrive empty. Feedback that is refused stays on the phone. Two records grow forever. A fresh copy of the project can't build without the signing key settings.

## Checked and fine

- **Restart:** EarnIt comes back on by itself and keeps blocking (Emulator).
- **Process killed:** Android restarts the service and blocking continues (Emulator).
- **No internet:** all blocking works offline. The emulator had none during these checks.
- **Force-stop:** Android itself switches the service off. No app can prevent that; Home shows the warning (Emulator).
- **Usage Access removed:** blocking continues, and nothing new is earned (Read).
- **Secrets:** no private key was found in the project's history.

Battery saver was not tested.
