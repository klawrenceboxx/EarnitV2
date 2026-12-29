// EarnIt rule engine for the browser.
// Pure functions with no chrome.* calls, so they run in Node tests too.
// Ported from the Android app: EarnItRuleStore.kt, RuleAccessEvaluator.kt,
// BlockedDomain.kt and RewardLedger.kt. Keep the behaviour in step with them.

export const RuleType = Object.freeze({
  EarnRewardTime: "EarnRewardTime",
  CompleteToUnlock: "CompleteToUnlock",
  ScheduledBlock: "ScheduledBlock",
});

export const DenialReason = Object.freeze({
  ScheduledBlockActive: "ScheduledBlockActive",
  DailyCommitmentMissing: "DailyCommitmentMissing",
  CompleteToUnlockIncomplete: "CompleteToUnlockIncomplete",
  OutOfRewardTime: "OutOfRewardTime",
});

const DENIAL_PRIORITY = {
  ScheduledBlockActive: 0,
  DailyCommitmentMissing: 1,
  CompleteToUnlockIncomplete: 2,
  OutOfRewardTime: 3,
};

// "10 minutes of productive use earns N minutes" — same choices as Android.
export const ALLOWED_RATIOS = [1, 2, 5];
// 1 = Monday ... 7 = Sunday (NOT JavaScript's getDay order).
export const ALL_DAYS = [1, 2, 3, 4, 5, 6, 7];

// ---------- Domains (BlockedDomain.kt) ----------

const LABEL = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;

export function normalizeDomain(input) {
  if (typeof input !== "string") return null;
  const raw = input.trim();
  if (!raw) return null;
  if (/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(raw) && !/^https?:\/\//i.test(raw)) return null;
  if (/\s/.test(raw)) return null;
  let url;
  try {
    url = new URL(raw.includes("://") ? raw : `https://${raw}`);
  } catch {
    return null;
  }
  if (!["http:", "https:"].includes(url.protocol) || url.username || url.password) return null;
  let host = url.hostname.replace(/\.$/, "").toLowerCase();
  while (host.startsWith("www.") || host.startsWith("m.")) host = host.slice(host.indexOf(".") + 1);
  if (host.length < 1 || host.length > 253 || host.includes("..") || !host.includes(".")) return null;
  const labels = host.split(".");
  const tld = labels[labels.length - 1];
  if (labels.some((l) => !LABEL.test(l)) || tld.length < 2 || /^\d+$/.test(tld)) return null;
  return host;
}

export function hostFromUrl(url) {
  try {
    const u = new URL(url);
    if (!["http:", "https:"].includes(u.protocol)) return null;
    return u.hostname.replace(/\.$/, "").toLowerCase();
  } catch {
    return null;
  }
}

/** Sites that moved to a new address. Either name on a rule covers both. Keep in step with DomainMatcher (Kotlin). */
const RENAMED_SITES = [
  ["notion.so", "notion.com"],
  ["threads.net", "threads.com"],
  ["twitter.com", "x.com"],
];

export function domainMatches(ruleDomain, host) {
  const d = normalizeDomain(ruleDomain);
  if (!d || !host) return false;
  const h = host.toLowerCase().replace(/\.$/, "");
  const names = RENAMED_SITES.find((s) => s.includes(d)) || [d];
  return names.some((n) => h === n || h.endsWith(`.${n}`));
}

export function normalizeDomainList(list) {
  return [...new Set((list || []).map(normalizeDomain).filter(Boolean))].sort();
}

// ---------- Phone apps (shared rules) ----------

/** Synced rule entries whose id starts with this are websites; anything else is a phone app id. */
export const WEB_ID_PREFIX = "web:";

/** The phone's "check off my to-dos" requirement. Only the phone can finish it; it isn't time. */
export const TODOS_ID = "todo:daily";
export const isTodos = (requirement) => requirement.id === TODOS_ID;

/**
 * Web equivalents of common Android apps, so a rule made on the phone ("block Instagram",
 * "earn with Duolingo") also works in Chrome without re-entering anything.
 */
export const APP_WEB_DOMAINS = Object.freeze({
  "com.instagram.android": "instagram.com",
  "com.instagram.barcelona": "threads.com",
  "com.google.android.youtube": "youtube.com",
  "com.zhiliaoapp.musically": "tiktok.com",
  "com.ss.android.ugc.trill": "tiktok.com",
  "com.facebook.katana": "facebook.com",
  "com.twitter.android": "x.com",
  "com.reddit.frontpage": "reddit.com",
  "com.snapchat.android": "snapchat.com",
  "com.netflix.mediaclient": "netflix.com",
  "tv.twitch.android.app": "twitch.tv",
  "com.pinterest": "pinterest.com",
  "com.linkedin.android": "linkedin.com",
  "com.discord": "discord.com",
  "com.tumblr": "tumblr.com",
  "com.duolingo": "duolingo.com",
  "org.lichess.mobileV2": "lichess.org",
  "org.lichess.mobileapp": "lichess.org",
  "com.chess": "chess.com",
  "org.khanacademy.android": "khanacademy.org",
  "notion.id": "notion.com",
  "com.google.android.apps.docs.editors.docs": "docs.google.com",
  "com.github.android": "github.com",
  "com.leetcode.app": "leetcode.com",
});

export function webDomainForApp(appId) {
  return APP_WEB_DOMAINS[appId] || null;
}

/**
 * The website that stands in for a phone app on this rule. `appSites` holds the answers given on the
 * phone to "include the website too?": a domain, or "" for the app only. Without an answer, the
 * known web version is used.
 */
export function siteForApp(appSites, appId) {
  return Object.hasOwn(appSites || {}, appId) ? appSites[appId] || null : webDomainForApp(appId);
}

function normalizeAppSites(appSites) {
  return Object.fromEntries(
    Object.entries(appSites || {})
      .map(([id, site]) => [id, site === "" ? "" : normalizeDomain(site)])
      .filter(([id, site]) => id && site !== null)
      .sort(([a], [b]) => (a < b ? -1 : 1))
  );
}

export function isWebId(id) {
  return typeof id === "string" && id.startsWith(WEB_ID_PREFIX);
}

function cleanApps(list) {
  const seen = new Set();
  return (list || [])
    .filter((a) => a && typeof a.id === "string" && a.id.trim() && !isWebId(a.id))
    .map((a) => ({ id: a.id.trim(), name: String(a.name || a.id).slice(0, 80) }))
    .filter((a) => (seen.has(a.id) ? false : seen.add(a.id)));
}

/** Sites a rule blocks in Chrome: its own sites plus the web versions of its phone apps. */
export function effectiveBlockedDomains(rule) {
  const fromApps = (rule.phoneApps?.blocked || []).map((a) => siteForApp(rule.appSites, a.id)).filter(Boolean);
  return [...new Set([...rule.blockedDomains, ...fromApps])].sort();
}

/** Sites that earn time in Chrome: its own sites plus the web versions of its phone earn apps. */
export function effectiveEarnDomains(rule) {
  const fromApps = (rule.phoneApps?.earn || []).map((a) => siteForApp(rule.appSites, a.id)).filter(Boolean);
  return [...new Set([...rule.earnDomains, ...fromApps])].sort();
}

// ---------- Rules (EarnItRuleStore.kt) ----------

export function newRuleId() {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID();
  return `r_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 10)}`;
}

/**
 * Build a rule with defaults. Field names follow the Android Rule data class so a
 * future sync backend can share one schema. Websites take the place of apps:
 *  - blockedDomains  = Android blockedDomains (sites that are gated)
 *  - earnDomains     = Android productiveApps (sites that earn reward time)
 *  - requirements    = [{ domain, requiredSeconds }] (Android: { app, requiredSeconds })
 */
export function makeRule(partial = {}) {
  const appSites = normalizeAppSites(partial.appSites);
  const rule = {
    id: partial.id || newRuleId(),
    name: partial.name || "",
    type: partial.type || RuleType.EarnRewardTime,
    enabled: partial.enabled !== false,
    blockedDomains: normalizeDomainList(partial.blockedDomains),
    earnDomains: normalizeDomainList(partial.earnDomains),
    rewardSecondsPerProductiveSecond: ALLOWED_RATIOS.includes(partial.rewardSecondsPerProductiveSecond)
      ? partial.rewardSecondsPerProductiveSecond
      : 2,
    // Phone apps from a synced rule. Chrome can't see them but keeps them so the rule
    // round-trips unchanged, and gates/earns on their web versions (APP_WEB_DOMAINS).
    phoneApps: { earn: cleanApps(partial.phoneApps?.earn), blocked: cleanApps(partial.phoneApps?.blocked) },
    appSites,
    requirements: normalizeRequirements(partial.requirements, appSites),
    activeDays: [...new Set((partial.activeDays || ALL_DAYS).filter((d) => d >= 1 && d <= 7))].sort(),
    timeWindows: normalizeTimeWindows(partial.timeWindows || [{ startMinute: 0, endMinute: 1440 }]),
    requiresDailyCommitment: Boolean(partial.requiresDailyCommitment) && partial.type === RuleType.CompleteToUnlock,
    createdAtMillis: partial.createdAtMillis || Date.now(),
    lastActivatedAtMillis: partial.lastActivatedAtMillis || 0,
  };
  return rule;
}

/**
 * Requirements carry an id shared with the phone: "web:<domain>" for a site, the Android
 * package name for a phone app. Progress is keyed by that id on every device.
 * A phone-app requirement also counts time on its web version when one is known.
 */
export function normalizeRequirements(list, appSites = {}) {
  const seen = new Set();
  return (list || [])
    .map((r) => {
      const requiredSeconds = Math.max(0, Math.round(r.requiredSeconds || 0));
      if (r.id && !isWebId(r.id)) {
        const domain = siteForApp(appSites, r.id);
        return { id: r.id, name: String(r.name || r.id).slice(0, 80), domain, requiredSeconds };
      }
      const domain = normalizeDomain(r.domain) || normalizeDomain(isWebId(r.id) ? r.id.slice(WEB_ID_PREFIX.length) : null);
      return domain ? { id: WEB_ID_PREFIX + domain, name: domain, domain, requiredSeconds } : null;
    })
    .filter((r) => r && r.requiredSeconds > 0 && (seen.has(r.id) ? false : seen.add(r.id)));
}

export function normalizeTimeWindows(windows) {
  const clean = (windows || [])
    .map((w) => ({
      startMinute: clamp(Math.round(w.startMinute), 0, 1439),
      endMinute: clamp(Math.round(w.endMinute), 1, 1440),
    }))
    .filter((w) => w.startMinute !== w.endMinute);
  return clean.length ? clean : [{ startMinute: 0, endMinute: 1440 }];
}

function clamp(v, lo, hi) {
  if (!Number.isFinite(v)) return lo;
  return Math.min(hi, Math.max(lo, v));
}

function previousDay(day) {
  return day === 1 ? 7 : day - 1;
}

export function isActiveAt(rule, day, minuteOfDay) {
  const m = clamp(minuteOfDay, 0, 1439);
  const days = new Set(rule.activeDays);
  return rule.timeWindows.some((w) => {
    if (w.startMinute === 0 && w.endMinute === 1440) return days.has(day);
    if (w.startMinute < w.endMinute) return days.has(day) && m >= w.startMinute && m < w.endMinute;
    // Overnight window, e.g. 22:00 → 06:00.
    return (days.has(day) && m >= w.startMinute) || (days.has(previousDay(day)) && m < w.endMinute);
  });
}

export function orlojDay(date) {
  const js = date.getDay(); // 0 = Sunday
  return js === 0 ? 7 : js;
}

export function minuteOfDay(date) {
  return date.getHours() * 60 + date.getMinutes();
}

export function blockedDomainFor(rule, host) {
  return effectiveBlockedDomains(rule).find((d) => domainMatches(d, host)) || null;
}

export function earnDomainFor(rule, host) {
  return effectiveEarnDomains(rule).find((d) => domainMatches(d, host)) || null;
}

export function requirementFor(rule, host) {
  return rule.requirements.find((r) => r.domain && domainMatches(r.domain, host)) || null;
}

// ---------- Evaluation (RuleAccessEvaluator.kt) ----------

export function requirementsComplete(rule, progressSeconds) {
  return (
    rule.requirements.length > 0 &&
    rule.requirements.every((r) => (progressSeconds[r.id] || 0) >= r.requiredSeconds)
  );
}

export function evaluateRule(rule, day, minute, state) {
  if (!rule.enabled || effectiveBlockedDomains(rule).length === 0) return null;
  const active = isActiveAt(rule, day, minute);
  switch (rule.type) {
    case RuleType.ScheduledBlock:
      return active ? { rule, reason: DenialReason.ScheduledBlockActive } : null;
    case RuleType.CompleteToUnlock:
      if (active && rule.requiresDailyCommitment && !state.hasDailyCommitment) {
        return { rule, reason: DenialReason.DailyCommitmentMissing };
      }
      if (active && !requirementsComplete(rule, state.requirementProgressSeconds || {})) {
        return { rule, reason: DenialReason.CompleteToUnlockIncomplete };
      }
      return null;
    case RuleType.EarnRewardTime:
      return active && (state.remainingRewardSeconds || 0) <= 0
        ? { rule, reason: DenialReason.OutOfRewardTime }
        : null;
    default:
      return null;
  }
}

/**
 * Decide whether `host` may be shown right now.
 * runtimeState(rule) → { remainingRewardSeconds, requirementProgressSeconds, hasDailyCommitment }
 * Returns { allowed, denials, primaryDenial, spendRule }.
 */
export function evaluateHost(rules, host, day, minute, runtimeState) {
  const matching = rules.filter((r) => r.enabled && blockedDomainFor(r, host));
  const denials = matching.map((r) => evaluateRule(r, day, minute, runtimeState(r))).filter(Boolean);
  const spendRule =
    denials.length === 0
      ? matching.find(
          (r) =>
            r.type === RuleType.EarnRewardTime &&
            isActiveAt(r, day, minute) &&
            (runtimeState(r).remainingRewardSeconds || 0) > 0
        ) || null
      : null;
  const primaryDenial = denials.reduce(
    (best, d) => (!best || DENIAL_PRIORITY[d.reason] < DENIAL_PRIORITY[best.reason] ? d : best),
    null
  );
  return { allowed: denials.length === 0, denials, primaryDenial, spendRule, matchingRules: matching };
}

// ---------- Ledger (RewardLedger.kt) ----------

export function todayKey(date = new Date()) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}${m}${d}`;
}

/** Changing what a rule earns from or blocks resets today's balance, as on Android. */
export function ruleSignature(rule) {
  return [
    rule.type,
    effectiveEarnDomains(rule).join(","),
    effectiveBlockedDomains(rule).join(","),
    rule.rewardSecondsPerProductiveSecond,
    rule.activeDays.join(","),
    rule.timeWindows.map((w) => `${w.startMinute}-${w.endMinute}`).join(","),
    rule.requirements.map((r) => `${r.id}:${r.requiredSeconds}`).join(","),
  ].join("|");
}

export function emptyEntry(day, signature) {
  return {
    accountingDay: day,
    signature,
    productiveCreditedSeconds: 0,
    bonusIssuedSeconds: 0,
    rewardConsumedSeconds: 0,
    requirementProgressSeconds: {},
  };
}

/**
 * Returns today's ledger entry for a rule. Only a new day resets it: an edit must not give back time already
 * spent, and time earned before a new rate keeps its old value.
 */
export function currentEntry(ledger, rule, day = todayKey()) {
  const sig = ruleSignature(rule);
  const existing = ledger[rule.id];
  if (!existing || existing.accountingDay !== day) {
    ledger[rule.id] = emptyEntry(day, sig);
  } else if (existing.signature !== sig) {
    const oldRate = Number(existing.signature?.split("|")[3]) || rule.rewardSecondsPerProductiveSecond;
    const issued = rewardIssuedSeconds(existing, { rewardSecondsPerProductiveSecond: oldRate });
    existing.signature = sig;
    existing.bonusIssuedSeconds = 0;
    existing.bonusIssuedSeconds = issued - rewardIssuedSeconds(existing, rule);
  }
  return ledger[rule.id];
}

/**
 * Reward issued is derived from the productive total (10 min × ratio/10), so
 * crediting one second at a time never loses fractions.
 */
export function rewardIssuedSeconds(entry, rule) {
  const ratio = Math.max(1, rule.rewardSecondsPerProductiveSecond);
  return Math.floor((entry.productiveCreditedSeconds * ratio) / 10) + (entry.bonusIssuedSeconds || 0);
}

/** This browser's own counters for a rule today, as pushed to the shared ledger. */
export function localCounters(entry, rule) {
  return {
    issued: rewardIssuedSeconds(entry, rule),
    consumed: entry.rewardConsumedSeconds,
    progress: { ...entry.requirementProgressSeconds },
  };
}

/**
 * Balance for a rule: this browser's entry plus `remote`, the summed counters of the user's
 * other devices for the same rule and day ({ issued, consumed, progress }).
 */
export function snapshot(entry, rule, remote = null) {
  const issued = rewardIssuedSeconds(entry, rule) + (remote?.issued || 0);
  const consumed = entry.rewardConsumedSeconds + (remote?.consumed || 0);
  const progress = { ...entry.requirementProgressSeconds };
  for (const [k, v] of Object.entries(remote?.progress || {})) progress[k] = (progress[k] || 0) + v;
  return {
    productiveCreditedSeconds: entry.productiveCreditedSeconds,
    rewardIssuedSeconds: issued,
    rewardConsumedSeconds: consumed,
    remainingRewardSeconds: Math.max(0, issued - consumed),
    requirementProgressSeconds: progress,
  };
}

/** Other devices' counters for `rule` on `dayKey`, from the synced remote ledger. */
export function remoteFor(remoteLedger, rule, dayKey) {
  if (!remoteLedger || remoteLedger.day !== dayKey) return null;
  return remoteLedger.rules?.[rule.id] || null;
}

export function creditProductive(entry, seconds) {
  entry.productiveCreditedSeconds += Math.max(0, seconds);
}

export function creditRequirement(entry, requirementId, seconds) {
  entry.requirementProgressSeconds[requirementId] = (entry.requirementProgressSeconds[requirementId] || 0) + Math.max(0, seconds);
}

export function consumeReward(entry, rule, seconds, remote = null) {
  const remaining = snapshot(entry, rule, remote).remainingRewardSeconds;
  const take = Math.min(Math.max(0, seconds), remaining);
  entry.rewardConsumedSeconds += take;
  return take;
}

// ---------- Activity accounting ----------

/**
 * Apply `seconds` of focused time on `host` to every rule:
 *  - earns reward time on Earn rules whose earn sites match (only inside the rule's schedule)
 *  - adds progress on Complete rules whose requirement sites match
 *  - spends reward time when the host is a gated site and an Earn rule is paying for it
 * Mutates `ledger`. Returns the evaluation after the time is applied.
 */
export function applyActivity({
  rules,
  ledger,
  host,
  seconds,
  earnSeconds = seconds, // time that counts toward earning (0 while the person is idle)
  unpaidSeconds = () => seconds, // the part of it no other tab has already paid this rule for
  now = new Date(),
  pausedRuleIds = new Set(),
  commitments = {},
  remoteLedger = null,
  spend = true, // false on pages that are free to use (No-feed mode, signing in)
}) {
  const day = orlojDay(now);
  const minute = minuteOfDay(now);
  const dayKey = todayKey(now);
  const live = rules.filter((r) => r.enabled && !pausedRuleIds.has(r.id));

  for (const rule of live) {
    if (!isActiveAt(rule, day, minute)) continue;
    const entry = currentEntry(ledger, rule, dayKey);
    if (rule.type === RuleType.EarnRewardTime && earnDomainFor(rule, host)) {
      creditProductive(entry, earnSeconds);
    }
    if (rule.type === RuleType.CompleteToUnlock) {
      const req = requirementFor(rule, host);
      if (req) creditRequirement(entry, req.id, earnSeconds);
    }
  }

  const state = runtimeStateFor(ledger, dayKey, commitments, remoteLedger);
  let result = evaluateHost(live, host, day, minute, state);
  if (spend && result.allowed && result.spendRule) {
    const entry = currentEntry(ledger, result.spendRule, dayKey);
    consumeReward(entry, result.spendRule, unpaidSeconds(result.spendRule), remoteFor(remoteLedger, result.spendRule, dayKey));
    result = evaluateHost(live, host, day, minute, state);
  }
  return result;
}

export function runtimeStateFor(ledger, dayKey, commitments = {}, remoteLedger = null) {
  return (rule) => {
    const snap = snapshot(currentEntry(ledger, rule, dayKey), rule, remoteFor(remoteLedger, rule, dayKey));
    return {
      remainingRewardSeconds: snap.remainingRewardSeconds,
      requirementProgressSeconds: snap.requirementProgressSeconds,
      hasDailyCommitment: Boolean(commitments[dayKey]),
    };
  };
}

// ---------- Labels ----------

export function ratioLabel(rule) {
  return `10:${rule.rewardSecondsPerProductiveSecond}`;
}

export function formatDuration(totalSeconds) {
  const s = Math.max(0, Math.floor(totalSeconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = s % 60;
  if (h > 0) return `${h}h ${String(m).padStart(2, "0")}m`;
  if (m > 0) return `${m}m ${String(sec).padStart(2, "0")}s`;
  return `${sec}s`;
}

export function formatMinute(minute) {
  if (minute === 1440) return "midnight";
  const h = Math.floor(minute / 60);
  const m = minute % 60;
  const suffix = h < 12 ? "AM" : "PM";
  const h12 = h % 12 === 0 ? 12 : h % 12;
  return `${h12}:${String(m).padStart(2, "0")} ${suffix}`;
}

const DAY_NAMES = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

export function scheduleLabel(rule) {
  const days = rule.activeDays;
  let dayText;
  if (days.length === 7) dayText = "Every day";
  else if (days.join() === "1,2,3,4,5") dayText = "Weekdays";
  else if (days.join() === "6,7") dayText = "Weekends";
  else dayText = days.map((d) => DAY_NAMES[d - 1]).join(", ");
  const windows = rule.timeWindows
    .map((w) => (w.startMinute === 0 && w.endMinute === 1440 ? "all day" : `${formatMinute(w.startMinute)}–${formatMinute(w.endMinute)}`))
    .join(", ");
  return `${dayText}, ${windows}`;
}

export function ruleTitle(rule) {
  if (rule.name) return rule.name;
  const apps = rule.phoneApps?.blocked || [];
  const items = [...rule.blockedDomains, ...apps.filter((a) => !rule.blockedDomains.includes(webDomainForApp(a.id))).map((a) => a.name)];
  if (items.length === 1) return items[0];
  return apps.length ? `${items.length} sites and apps` : `${items.length} sites`;
}

export const RULE_TYPE_META = {
  EarnRewardTime: { label: "Earn Reward Time", accent: "earn" },
  CompleteToUnlock: { label: "Complete to Unlock", accent: "complete" },
  ScheduledBlock: { label: "Scheduled Block", accent: "schedule" },
};
