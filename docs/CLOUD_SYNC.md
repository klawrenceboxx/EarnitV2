# Cloud Sync

Opt-in sync of Rules and today's earned time between the Android app, the Orloj Chrome
extension (`chrome-extension/`) and, later, the iOS app. Nothing is uploaded until the person
signs in (Android: Settings → Cloud Sync; Chrome: the rules page, "Sync with your phone") with
the same email on each device.

This file is the contract. Android implements it in `CloudSync*.kt` and `RewardLedger.kt`;
Chrome in `chrome-extension/src/core/sync.js` and `src/sync/`. iOS should implement the same
tables, payload and merge rules.

## What syncs

| Synced | Stays on the device |
|---|---|
| Rule terms: type, earn apps/sites, blocked apps/sites, ratio, schedule, requirements, daily-commitment flag; today's and yesterday's daily commitment and its evening answer | Whether a Rule is on or paused, its Chrome-only name, entitlement state, Strict Mode |
| Today's earned/spent Reward Time and Complete-to-Unlock progress, per device | Usage history, analytics, Deep Work, monthly/weekly goals, blocked-attempt counts |

On/off and pauses are deliberately local: a second device must never be able to switch a Rule off.

## One Rule, every device

Rules are shared across platforms. App lists hold ids, and the id says what it is:

| Id | Meaning | Who enforces it |
|---|---|---|
| `com.instagram.android` (any id without a prefix) | Android app package | Android. Chrome keeps it untouched and, where `APP_WEB_DOMAINS` in `rules.js` knows the app, also gates/earns on its website (Instagram → instagram.com, Duolingo → duolingo.com …) |
| `web:duolingo.com` | Website, added in Chrome | Chrome. Android keeps it untouched; its progress reaches the phone through the ledger |

`blockedDomains` are enforced by both (Android already blocks sites in mobile Chrome).
iOS should prefix its FamilyControls tokens (for example `ios:<token>`) so other platforms keep
them untouched.

A client must round-trip every entry it does not understand: decode, keep, re-encode unchanged.

## Accounts

Supabase Auth, email one-time code. No password, no SDK:

1. `POST /auth/v1/otp` `{ "email", "create_user": true }`
2. `POST /auth/v1/verify` `{ "type": "email", "email", "token" }` → `access_token`, `refresh_token`, `user.id`
3. `POST /auth/v1/token?grant_type=refresh_token` `{ "refresh_token" }` when the access token is within a minute of expiry

Android keeps tokens in the `earnit_cloud_sync` SharedPreferences file (excluded from backup);
Chrome in `chrome.storage.local` under `sync`.

## Tables

See `supabase/migrations/202612070001_cloud_sync.sql`. Row-level security limits every row to its owner.

### `sync_records` (Rules)

Primary key `(user_id, collection, record_id)`.

| Column | Meaning |
|---|---|
| `collection` | `rules` |
| `record_id` | The Rule id |
| `platform` | `android`, `web` or `ios`: who wrote it last. Informational; every client merges every row |
| `payload` | The Rule as JSON (below). Kept on tombstones for recovery |
| `updated_at_ms` | Client clock of the last write. Last writer wins |
| `deleted` | Tombstone. Rows are never hard-deleted by clients |
| `device_id` | Random per-install id, breaks timestamp ties |

### `reward_ledger` (earned time)

Primary key `(user_id, rule_id, day, device_id)`. Each device writes only its own row, so rows never conflict.

| Column | Meaning |
|---|---|
| `day` | Local calendar day, `yyyyMMdd` (Android `RewardLedger` accounting day, Chrome `todayKey()`) |
| `issued_seconds` | Reward Time this device issued for the Rule today |
| `consumed_seconds` | Reward Time this device spent today |
| `progress` | `{ requirementId: seconds }` for Complete-to-Unlock, keyed by the requirement id (package or `web:domain`) |
| `updated_at_ms` | Client clock; an older write never replaces a newer one |

A device's balance for a Rule = its own counters + the sum of every other device's row for the
same Rule and day. Spending is capped at that combined balance. A Complete-to-Unlock requirement
is met when its progress summed over all devices reaches the target, so 10 minutes of Lichess on
the phone and 5 on lichess.org count together.

Clients delete their own rows older than seven days once a day.

## Rule payload (versions 1 and 2)

```json
{
  "v": 1,
  "type": "EarnRewardTime | CompleteToUnlock | ScheduledBlock",
  "earnApps": [{ "id": "com.duolingo", "name": "Duolingo" }, { "id": "web:leetcode.com", "name": "leetcode.com" }],
  "blockedApps": [{ "id": "com.instagram.android", "name": "Instagram" }],
  "blockedDomains": ["youtube.com"],
  "ratio": 2,
  "activeDays": [1, 2, 3, 4, 5],
  "windows": [{ "start": 540, "end": 1020 }],
  "requirements": [{ "id": "org.lichess.mobileV2", "name": "Lichess", "seconds": 600 }],
  "requiresDailyCommitment": false
}
```

- `appSites` (version 2, optional) holds the answers to "include the website too?", asked on the phone when an app is added:
  `{ "com.duolingo": "duolingo.com", "com.instagram.android": "" }`. A domain means time on that site counts as the app;
  `""` means the app only, so Chrome must not use its `APP_WEB_DOMAINS` default. No entry means nobody was asked and the
  default applies. A website that should be blocked is simply in `blockedDomains`. Write `v: 2` only when `appSites` is
  not empty; otherwise write `v: 1`, so clients that haven't updated keep syncing the Rule.
- `ratio` is reward minutes per 10 productive minutes.
- Days are 1 = Monday … 7 = Sunday. Minutes are 0–1439 for `start`, 1–1440 for `end`; `start > end` is an overnight window.
- A client ignores a payload whose `v` is higher than it understands and does not overwrite it. Any change to this shape must bump `v`.
- Content is compared as canonical JSON (object keys sorted), because Postgres `jsonb` does not preserve key order. Each client normalises remote payloads through its own codec before comparing, so harmless differences (array order) never cause a ping-pong.

## Strict Mode (`strict` collection)

Each phone publishes one `sync_records` row: `collection = 'strict'`, `record_id = 'android:<device id>'`,
payload `{ "protecting": true|false, "v": 1 }`. It is pushed when it changes and once a day.
Chrome reads every `strict` row on each sync; while any non-deleted v1 row that the server received in the
last three days says `protecting` (so a lost or reinstalled phone can't lock Chrome forever), Chrome
treats Strict Mode as on (rules locked, pauses only stricter, chrome://extensions guarded). Chrome
never writes these rows and can't switch it off: turning Strict Mode off on the phone does. Chrome
keeps the last known state while offline or signed out, so signing out doesn't lift it.

## Daily commitment (`commitment` collection)

One row per day, shared by every device: `collection = 'commitment'`, `record_id` = the day as
`yyyyMMdd` (the device's local date, same key as the ledger). Payload:

```json
{ "v": 1, "text": "Finish the pitch deck", "status": "pending", "createdAtMs": 1766592000000,
  "minutes": 45, "importance": "Launch", "reflection": "…", "answeredAtMs": 1766620800000 }
```

`text`, `status` (`pending` | `done` | `missed`) and `createdAtMs` are always there; the rest only
when known (Chrome doesn't ask for minutes; Android uses 30 for tonight's check-in when missing).
`updated_at_ms` is `answeredAtMs`, or else `createdAtMs`.

Each pass looks at today and yesterday (so a check-in answered after midnight still travels):
an answered copy beats an unanswered one, then the newer one wins; the winner is pushed or
stored locally. A commitment written on any device clears `DailyCommitmentMissing` on all of them,
and an answer on any device clears the evening check-in. An iPad uses the same row and rules.

## Merge rules (Rules)

One pass (`CloudSyncEngine.sync` / `src/sync/engine.js`):

1. Diff local Rules against the journal (what this device last knew). A changed payload is a local edit stamped `now`; a Rule that disappeared is a tombstone stamped `now`.
2. Fetch the server's rows.
3. Per record, the higher `updated_at_ms` wins; ties go to the higher `device_id`. Identical content is a no-op.
4. Push local winners, apply remote winners locally, save the journal.

The journal is kept when someone signs out and is used again only if the same account signs back in. Without it, every
local Rule would look newly edited and overwrite what changed on the other device in the meantime.

The server repeats rule 3 in a trigger, so a stale push can never replace a newer row.

Strict Mode: while Strict Mode protects a Rule on a device, a remote edit or delete of it is not
applied there. The local Rule is re-pushed as the newest write, so the protected device wins
everywhere. New Rules from other devices are still accepted.

A Rule pulled from the server arrives switched on; on Android the free-plan active-Rule limit then applies.

## When sync runs

| | Android | Chrome |
|---|---|---|
| Sign-in, "Sync now" | yes | yes |
| Activity | on app switches, at most once a minute; right after a commitment is written or answered | every minute (alarm), and 1.5 s after a rule is saved or deleted or a commitment is written |
| Background | every 15 minutes (WorkManager) | — |
| App opened | if the last sync is older than 15 minutes | — |
| After activity inside the one-minute gap | one trailing sync when the minute is up | — |
| Block screen waiting on another device (Complete to Unlock, out of Reward Time, daily commitment, evening check-in) | right away, then every 30 s while it is on screen; opens the app or site once allowed | right away, then every 30 s while the page is visible; reloads once allowed |

## Known limits

- Earned time is near-live, not instant: up to about a minute between devices. Spending the same
  balance on two devices inside that minute can overspend it slightly; the balance never goes below zero.
- Clocks: last-writer-wins for Rules trusts each device's clock.
- Changing a Rule's terms resets that device's own balance for the day (as before); other devices' rows for the day still count.
- Strict Mode syncs one way, phone to Chrome (below). Chrome's own Strict Mode stays local.
- Daily commitment: if two devices write one for the same day before either syncs, the newer
  text wins on both. Chrome has no evening check-in, so it only takes the answer.
- There is no in-app account deletion yet. Deleting the user in Supabase Auth cascades to their rows.

## Backend setup

1. Apply the migration: `npx supabase db push` (or paste the SQL into the Supabase SQL editor).
2. Dashboard → Authentication → Email Templates → Magic Link: include `{{ .Token }}` so the email carries the code.
3. Android reads `FEEDBACK_SUPABASE_URL` / `FEEDBACK_SUPABASE_ANON_KEY` from `local.properties`. Chrome reads `SUPABASE_URL` / `SUPABASE_ANON_KEY` in `chrome-extension/src/sync/config.js`. Same project and key for both.
