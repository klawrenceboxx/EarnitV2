// EarnIt service worker: owns all state, credits focused time, and gates sites.
import {
  RuleType,
  makeRule,
  hostFromUrl,
  applyActivity,
  evaluateHost,
  runtimeStateFor,
  currentEntry,
  snapshot,
  todayKey,
  orlojDay,
  minuteOfDay,
  isActiveAt,
  remoteFor,
  effectiveBlockedDomains,
  effectiveEarnDomains,
  earnDomainFor,
  requirementFor,
  ruleTitle,
} from "./core/rules.js";
import * as Strict from "./core/strict.js";
import * as Pauses from "./core/pauses.js";
import * as Research from "./core/research.js";
import { isSignInPage } from "./core/signin.js";
import { isValidEmail } from "./core/sync.js";
import { createSync, emptySyncState } from "./sync/engine.js";
import { SupabaseBackend, SyncError } from "./sync/supabase.js";
import { SUPABASE_URL, SUPABASE_ANON_KEY } from "./sync/config.js";

const BLOCKED_PAGE = chrome.runtime.getURL("src/ui/blocked.html");
const STRICT_PAGE = chrome.runtime.getURL("src/ui/strict.html");
const MAX_TICK_SECONDS = 10; // never credit more than this for one heartbeat
const IDLE_SECONDS = 180; // no input for 3 min = idle: stop earning (spending still counts)
const DEFAULT_STATE = {
  rules: [],
  ledger: {},
  pauses: {},
  commitments: {},
  blockedAttempts: {},
  onboarded: false,
  strict: Strict.inactive(),
  settings: Pauses.defaultSettings(), // pause wait and daily pause limit
  pauseLog: {}, // { dayKey: pauses started that day }
  pauseReasons: {}, // { ruleId: reason picked for the running pause }
  sync: emptySyncState(), // account session, rule journal, device id
  remoteLedger: null, // other devices' earned/spent time today: { day, rules: { id: { issued, consumed, progress } } }
  remoteStrict: null, // Strict Mode from the phone: { protecting, since, platforms }
};

// ---------- Storage, serialised so concurrent ticks never overwrite each other ----------

let queue = Promise.resolve();
function withState(fn) {
  const run = queue.then(async () => {
    const state = { ...structuredClone(DEFAULT_STATE), ...(await chrome.storage.local.get(Object.keys(DEFAULT_STATE))) };
    const now = Date.now();
    let pausesChanged = false;
    for (const [id, until] of Object.entries(state.pauses)) {
      if (until <= now) {
        delete state.pauses[id];
        pausesChanged = true;
      }
    }
    const normalizedStrict = Strict.normalize(state.strict, now);
    const strictChanged = JSON.stringify(normalizedStrict) !== JSON.stringify(state.strict);
    state.strict = normalizedStrict;
    const { result, save } = (await fn(state)) || {};
    if (strictChanged) {
      await chrome.storage.local.set({ strict: state.strict });
    }
    if (save || pausesChanged) {
      await chrome.storage.local.set(pick(state, save === true || !save ? Object.keys(DEFAULT_STATE) : save));
    }
    return result;
  });
  queue = run.catch(() => {});
  return run;
}

function pick(obj, keys) {
  return Object.fromEntries(keys.map((k) => [k, obj[k]]));
}

function pausedIds(state) {
  return new Set(Object.keys(state.pauses));
}

// ---------- Evaluation ----------

/** `trail` is the tab's run of videos on a research site. */
function evaluateUrl(state, url, trail, now = new Date()) {
  const host = hostFromUrl(url);
  if (!host) return { host: null, allowed: true };
  const live = state.rules.filter((r) => r.enabled && !state.pauses[r.id]);
  const rs = runtimeStateFor(state.ledger, todayKey(now), state.commitments, state.remoteLedger);
  const result = evaluateHost(live, host, orlojDay(now), minuteOfDay(now), rs);
  return withOpenPages(state, url, trail, { host, ...result, runtime: rs }, now);
}

/** The rules' verdict is about a whole site. Some of its pages stay open: signing in always, others in No-feed mode. */
function withOpenPages(state, url, trail, result, now = new Date()) {
  if (isSignInPage(url)) return { ...result, allowed: true, primaryDenial: null, spendRule: null };
  return withResearch(state, url, trail, result, now);
}

/** Is No-feed mode switched on for this site ("instagram", "youtube", "linkedin")? */
function researchOn(state, site) {
  return Boolean(site) && Pauses.normalizeSettings(state.settings)[Research.RESEARCH_SITES[site].setting];
}

/** No-feed mode decides which pages of a site are open, as long as a rule is limiting that site right now. */
function withResearch(state, url, trail, result, now = new Date()) {
  if (!researchOn(state, Research.researchPlace(url)?.site)) return result;
  const limited = result.matchingRules.some((r) => r.type !== RuleType.ScheduledBlock && isActiveAt(r, orlojDay(now), minuteOfDay(now)));
  return limited ? Research.applyResearch(result, url, trail) : result;
}

// Each tab's run of videos on a research site. Kept in session storage because Chrome stops this worker when idle.
const trails = new Map();
const trailsLoaded = chrome.storage.session.get("researchTrails").then(({ researchTrails }) => {
  for (const [id, trail] of Object.entries(researchTrails || {})) trails.set(Number(id), trail);
});

function saveTrails() {
  return chrome.storage.session.set({ researchTrails: Object.fromEntries(trails) });
}

async function trailFor(tabId) {
  await trailsLoaded;
  return trails.get(tabId) || Research.emptyTrail();
}

/** Record that a tab is showing `url` (`fresh`: loading it as a new page), and return the trail for judging that page. */
async function visit(tabId, url, fresh = false) {
  const before = await trailFor(tabId);
  const after = Research.followTrail(before, url, fresh);
  if (after !== before) {
    trails.set(tabId, after);
    await saveTrails();
  }
  return after;
}

chrome.tabs.onRemoved.addListener(async (tabId) => {
  await trailsLoaded;
  if (trails.delete(tabId)) await saveTrails();
});

function blockedUrlFor(url) {
  return `${BLOCKED_PAGE}?url=${encodeURIComponent(url)}`;
}

function summarise(state, url, result, now = new Date()) {
  const spend = result.spendRule ? result.runtime(result.spendRule).remainingRewardSeconds : null;
  const host = result.host;
  const earning = Boolean(host) && state.rules.some((r) => r.enabled && !state.pauses[r.id]
    && isActiveAt(r, orlojDay(now), minuteOfDay(now))
    && ((r.type === RuleType.EarnRewardTime && earnDomainFor(r, host)) || (r.type === RuleType.CompleteToUnlock && requirementFor(r, host))));
  return {
    earning,
    ruleName: result.spendRule ? ruleTitle(result.spendRule) : null,
    earnHint: result.spendRule ? effectiveEarnDomains(result.spendRule)[0] || null : null,
    host: result.host,
    allowed: result.allowed,
    research: Boolean(result.research),
    overFeed: Boolean(result.overFeed), // a post is being written on top of the feed: hide the feed
    gated: Boolean(result.matchingRules && result.matchingRules.length),
    remainingSeconds: spend,
    reason: result.primaryDenial?.reason || null,
    ruleId: result.primaryDenial?.rule.id || result.spendRule?.id || null,
  };
}

/** Small dot on the toolbar icon: green while this tab earns, rose while it spends Reward Time. */
function setBadge(tabId, mode) {
  try {
    chrome.action.setBadgeText({ tabId, text: mode ? " " : "" });
    if (mode) chrome.action.setBadgeBackgroundColor({ tabId, color: mode === "earning" ? "#8fcb8f" : "#e8a79c" });
  } catch {
    /* tab gone */
  }
}

async function redirectIfBlocked(tabId, url, { fresh = false } = {}) {
  if (!url || url.startsWith(BLOCKED_PAGE)) return;
  if (Strict.isGuardedBrowserPage(url)) {
    const protecting = await withState((state) => ({ result: Strict.isProtectingAnywhere(state.strict, state.remoteStrict) }));
    if (protecting) {
      try {
        await chrome.tabs.update(tabId, { url: STRICT_PAGE });
      } catch {
        /* tab closed */
      }
    }
    return;
  }
  const trail = await visit(tabId, url, fresh);
  const verdict = await withState((state) => {
    const r = evaluateUrl(state, url, trail);
    if (r.allowed) {
      if (r.overFeed) chrome.tabs.sendMessage(tabId, { type: "overFeed" }).catch(() => {}); // before the page's next report
      return { result: null };
    }
    const day = todayKey();
    state.blockedAttempts[day] = (state.blockedAttempts[day] || 0) + 1;
    pruneAttempts(state.blockedAttempts);
    return { result: r, save: ["blockedAttempts"] };
  });
  if (verdict) {
    try {
      await chrome.tabs.update(tabId, { url: blockedUrlFor(url) });
    } catch {
      /* tab closed */
    }
  }
}

function pruneAttempts(attempts) {
  const keys = Object.keys(attempts).sort();
  while (keys.length > 60) delete attempts[keys.shift()];
}

// ---------- Events ----------

chrome.runtime.onInstalled.addListener(async ({ reason }) => {
  chrome.idle.setDetectionInterval(IDLE_SECONDS);
  if (reason === "install") {
    chrome.tabs.create({ url: chrome.runtime.getURL("src/ui/options.html?welcome=1") });
  }
  await startInOpenTabs();
});

/** Tabs that were already open have no content script after an install, and a cut-off one after an update. */
async function startInOpenTabs() {
  const open = await chrome.tabs.query({ url: ["http://*/*", "https://*/*"], discarded: false });
  await Promise.all(open.map(({ id }) =>
    chrome.scripting.executeScript({ target: { tabId: id }, files: ["src/content.js"] }).catch(() => {}) // e.g. the Web Store
  ));
}

chrome.runtime.onStartup.addListener(() => chrome.idle.setDetectionInterval(IDLE_SECONDS));

chrome.webNavigation.onBeforeNavigate.addListener(({ tabId, frameId, url }) => {
  if (frameId === 0) openAlone(tabId, url).then((moved) => moved || redirectIfBlocked(tabId, url, { fresh: true }));
});

/** In No-feed mode, open a reel link as a single video before Instagram turns it into the Reels feed. */
async function openAlone(tabId, url) {
  const alone = Research.singleVideoUrl(url);
  if (!alone || !Research.isResearchPage(url)) return false;
  const trail = await visit(tabId, url);
  const research = await withState((state) => ({ result: Boolean(evaluateUrl(state, url, trail).research) }));
  if (!research) return false;
  try {
    await chrome.tabs.update(tabId, { url: alone });
  } catch {
    /* tab closed */
  }
  return true;
}

// ---------- Posting in No-feed mode ----------

// What LinkedIn and Instagram send when a post is published. Only these addresses are watched, never what's in them.
const PUBLISH_REQUESTS = [
  "https://www.linkedin.com/voyager/api/contentcreation/normShares*",
  "https://www.linkedin.com/voyager/api/graphql?*voyagerContentcreationDashShares*",
  "https://www.instagram.com/api/v1/media/configure*",
];
const AFTER_PUBLISH_MS = 2000; // the site's own finishing touches
const publishing = new Set(); // tabs in that wait

chrome.webRequest.onCompleted.addListener(({ tabId, method, statusCode }) => {
  // Instagram answers 202 while a video isn't ready yet, then asks again.
  if (method !== "POST" || statusCode !== 200 || tabId < 0) return;
  publishing.add(tabId);
  setTimeout(() => showPosted(tabId), AFTER_PUBLISH_MS);
}, { urls: PUBLISH_REQUESTS });

/** Go to the "Posted" screen from the site, or from the lock screen if the site moved on to its feed, in No-feed mode. */
async function showPosted(tabId) {
  publishing.delete(tabId);
  try {
    const shown = (await chrome.tabs.get(tabId)).url;
    const url = shown.startsWith(BLOCKED_PAGE) ? new URL(shown).searchParams.get("url") : shown;
    const trail = await trailFor(tabId);
    const { research, researchLock } = await withState((state) => ({ result: evaluateUrl(state, url, trail) }));
    if (!research && !researchLock) return;
    // The trail still says a post is being written: the page reports once more as it closes, and must not be locked then.
    await chrome.tabs.update(tabId, { url: `${BLOCKED_PAGE}?posted=${Research.researchPlace(url).site}` });
  } catch {
    /* tab closed */
  }
}

chrome.webNavigation.onHistoryStateUpdated.addListener(({ tabId, frameId, url }) => {
  if (frameId === 0) redirectIfBlocked(tabId, url);
});

// chrome:// pages don't fire webNavigation events for extensions, so watch tab URLs too.
chrome.tabs.onUpdated.addListener((tabId, changeInfo) => {
  if (changeInfo.url && Strict.isGuardedBrowserPage(changeInfo.url)) redirectIfBlocked(tabId, changeInfo.url);
});

chrome.tabs.onActivated.addListener(async ({ tabId }) => {
  try {
    const tab = await chrome.tabs.get(tabId);
    redirectIfBlocked(tabId, tab.url);
  } catch {
    /* ignore */
  }
});

// When rules change, pauses end, or reward runs out elsewhere, re-check every open tab.
chrome.storage.onChanged.addListener((changes, area) => {
  if (area !== "local") return;
  if (changes.rules || changes.pauses || changes.strict || changes.settings || changes.remoteLedger || changes.remoteStrict) recheckAllTabs();
});

chrome.alarms.create("orloj-recheck", { periodInMinutes: 1 });
chrome.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === "orloj-recheck") {
    recheckAllTabs();
    syncIfSignedIn();
  }
});

// ---------- Sync with the phone (and other browsers) ----------

const sync = createSync({ withState, backend: new SupabaseBackend(SUPABASE_URL, SUPABASE_ANON_KEY) });

async function syncIfSignedIn() {
  const signedIn = await withState((state) => ({ result: Boolean(state.sync.session) }));
  if (signedIn) return sync.syncNow();
}

let syncTimer = null;
/** Sync shortly after a local rule change, so the phone sees it within seconds. */
function syncSoon() {
  clearTimeout(syncTimer);
  syncTimer = setTimeout(() => syncIfSignedIn().catch(() => {}), 1500);
}

async function recheckAllTabs() {
  const tabs = await chrome.tabs.query({});
  for (const tab of tabs) {
    if (tab.id == null || !tab.url) continue;
    redirectIfBlocked(tab.id, tab.url);
    if (tab.audible) heardSound(tab.id); // a rule or a pause may have changed whether it costs time
  }
}

// ---------- Sound playing out of focus ----------

/** Pages can't tell that their tab is playing sound, so tell them. Only one that isn't in focus acts on it. */
function heardSound(tabId) {
  chrome.tabs.sendMessage(tabId, { type: "sound" }).catch(() => {}); // e.g. a page extensions can't run in
}

chrome.tabs.onUpdated.addListener((tabId, changeInfo) => {
  if (changeInfo.audible) heardSound(tabId);
});

// Up to when each rule's Reward Time has been paid, so two tabs playing at once don't both pay for the same second.
const paidUntil = new Map();
const CLOCK_MOVED_MS = 60_000;

/** How many of the `seconds` ending at `at` (the page's clock) nobody has paid this rule for yet. */
function unpaidSeconds(rule, seconds, at) {
  if (!at) return seconds; // a page still running the script from before an update
  const until = paidUntil.get(rule.id) ?? 0;
  if (until - at > CLOCK_MOVED_MS || until <= at - seconds * 1000) {
    paidUntil.set(rule.id, at); // nothing paid in this stretch, or the clock was set back
    return seconds;
  }
  paidUntil.set(rule.id, Math.max(until, at));
  return Math.min(seconds, Math.max(0, Math.round((at - until) / 1000)));
}

// ---------- Messages from the content script and extension pages ----------

const handlers = {
  async tick({ url, elapsedMs, at, unfocused }, sender) {
    // Chrome loads likely next pages out of sight. Judging one here would replace the tab being used.
    if (sender.documentLifecycle === "prerender") return { allowed: true };
    const tabId = sender.tab?.id;
    const audible = Boolean(sender.tab?.audible);
    // Out of focus, only sound costs time.
    const seconds = unfocused && !audible ? 0 : Math.min(MAX_TICK_SECONDS, Math.max(0, Math.round((elapsedMs || 0) / 1000)));
    const idle = await chrome.idle.queryState(IDLE_SECONDS);
    const host = hostFromUrl(url);
    if (!host) return { allowed: true };
    const trail = tabId != null ? await visit(tabId, url) : Research.emptyTrail();
    const out = await withState((state) => {
      let earnSeconds = seconds;
      if (idle !== "active" || unfocused) earnSeconds = 0; // away from the keyboard or from this page: no earning
      if (idle === "locked" && !audible) return { result: summarise(state, url, evaluateUrl(state, url, trail)) };
      // Idle time still spends reward (e.g. a video playing) but never earns it.
      const result = applyActivity({
        ...ctx(state),
        host,
        seconds,
        earnSeconds,
        unpaidSeconds: (rule) => unpaidSeconds(rule, seconds, at),
        spend: !isSignInPage(url) && !researchOn(state, Research.researchPlace(url)?.site),
      });
      const runtime = runtimeStateFor(state.ledger, todayKey(), state.commitments, state.remoteLedger);
      const enriched = withOpenPages(state, url, trail, { ...result, host, runtime });
      return { result: summarise(state, url, enriched), save: ["ledger"] };
    });
    out.playing = audible && out.allowed && out.remainingSeconds != null;
    if (tabId != null) setBadge(tabId, out.allowed && out.remainingSeconds != null ? "spending" : out.earning ? "earning" : null);
    if (!out.allowed && tabId != null) {
      try {
        await chrome.tabs.update(tabId, { url: blockedUrlFor(url) });
      } catch {
        /* ignore */
      }
    }
    return out;
  },

  /** The person is done with the composer over the feed, or it never opened. Without it, that page is only the feed. */
  async composerClosed({ posted, missing }, sender) {
    const tabId = sender.tab?.id;
    const { composing } = await trailFor(tabId);
    if (!composing) return;
    if (posted || publishing.has(tabId)) return showPosted(tabId);
    const feed = `https://www.${Research.RESEARCH_SITES[composing].domain}/`;
    await chrome.tabs.update(tabId, { url: blockedUrlFor(feed) + (missing ? "&missing=composer" : "") });
  },

  async check({ url, tabId }) {
    const trail = await trailFor(tabId);
    return withState((state) => ({ result: summarise(state, url, evaluateUrl(state, url, trail)) }));
  },

  async blockInfo({ url }, sender) {
    const trail = Research.stopComposing(await trailFor(sender.tab?.id)); // the lock screen is up, so nobody is writing
    return withState((state) => {
      const r = evaluateUrl(state, url, trail);
      const dayKey = todayKey();
      const rules = (r.matchingRules || []).map((rule) => ruleView(state, rule, dayKey));
      return {
        result: {
          host: r.host,
          allowed: r.allowed,
          reason: r.primaryDenial?.reason || null,
          research: r.allowed ? Boolean(r.research) : null,
          // What the locked page offers instead, when No-feed mode is on for this site.
          lookup: r.researchLock
            ? { ...r.researchLock, spendRule: null, earnedSeconds: r.researchLock.spendRule ? r.runtime(r.researchLock.spendRule).remainingRewardSeconds : null }
            : null,
          primaryRuleId: r.primaryDenial?.rule.id || null,
          rules,
          commitmentToday: state.commitments[dayKey] || null,
          commitmentYesterday: state.commitments[todayKey(new Date(Date.now() - 86400000))] || null,
          strictProtecting: Strict.isProtectingAnywhere(state.strict, state.remoteStrict),
          strictFromPhone: Strict.isRemoteProtecting(state.remoteStrict),
        },
      };
    });
  },

  async getState() {
    return withState(async (state) => {
      const dayKey = todayKey();
      return {
        result: {
          rules: state.rules.map((rule) => ruleView(state, rule, dayKey)),
          commitmentToday: state.commitments[dayKey] || null,
          blockedAttemptsToday: state.blockedAttempts[dayKey] || 0,
          onboarded: state.onboarded,
          strict: state.strict,
          strictProtecting: Strict.isProtectingAnywhere(state.strict, state.remoteStrict),
          strictFromPhone: Strict.isRemoteProtecting(state.remoteStrict),
          incognitoAllowed: await chrome.extension.isAllowedIncognitoAccess(),
          settings: Pauses.normalizeSettings(state.settings),
          pausesUsedToday: state.pauseLog[dayKey] || 0,
          pausesLeftToday: Pauses.pausesLeft(state.settings, state.pauseLog[dayKey] || 0),
          sync: syncSummary(state),
        },
      };
    });
  },

  async saveRule({ rule }) {
    return withState((state) => {
      const clean = makeRule(rule);
      if (clean.blockedDomains.length === 0 && clean.phoneApps.blocked.length === 0) {
        return { result: { ok: false, error: "Add at least one site to block." } };
      }
      if (clean.type === RuleType.EarnRewardTime && clean.earnDomains.length === 0 && clean.phoneApps.earn.length === 0) {
        return { result: { ok: false, error: "Add at least one site that earns time." } };
      }
      if (clean.type === RuleType.CompleteToUnlock && clean.requirements.length === 0) {
        return { result: { ok: false, error: "Add at least one site and how long to spend on it." } };
      }
      const i = state.rules.findIndex((r) => r.id === clean.id);
      if (i >= 0 && Strict.isRuleProtected(state.strict, state.rules[i], state.pauses, state.remoteStrict)) {
        return { result: { ok: false, error: LOCKED } };
      }
      if (i >= 0) state.rules[i] = { ...clean, createdAtMillis: state.rules[i].createdAtMillis };
      else state.rules.push({ ...clean, lastActivatedAtMillis: Date.now() });
      state.onboarded = true;
      syncSoon();
      return { result: { ok: true, rule: clean }, save: ["rules", "onboarded"] };
    });
  },

  async deleteRule({ id }) {
    return withState((state) => {
      const rule = state.rules.find((r) => r.id === id);
      if (Strict.isRuleProtected(state.strict, rule, state.pauses, state.remoteStrict)) return { result: { ok: false, error: LOCKED } };
      state.rules = state.rules.filter((r) => r.id !== id);
      delete state.ledger[id];
      delete state.pauses[id];
      syncSoon();
      return { result: { ok: true }, save: ["rules", "ledger", "pauses"] };
    });
  },

  async setEnabled({ id, enabled }) {
    return withState((state) => {
      const rule = state.rules.find((r) => r.id === id);
      if (!rule) return { result: { ok: false } };
      if (!enabled && Strict.isRuleProtected(state.strict, rule, state.pauses, state.remoteStrict)) return { result: { ok: false, error: LOCKED } };
      rule.enabled = Boolean(enabled);
      if (rule.enabled) rule.lastActivatedAtMillis = Date.now();
      return { result: { ok: true }, save: ["rules"] };
    });
  },

  async pause({ ruleId, length, reason }) {
    return withState((state) => {
      const rule = state.rules.find((r) => r.id === ruleId);
      if (!rule) return { result: { ok: false, error: "That rule no longer exists." } };
      if (Strict.isRuleProtected(state.strict, rule, state.pauses, state.remoteStrict)) return { result: { ok: false, error: LOCKED } };
      const until = Pauses.pauseEndsAt(length, new Date());
      if (!until) return { result: { ok: false, error: "Pick how long to pause for." } };
      const day = todayKey();
      const left = Pauses.pausesLeft(state.settings, state.pauseLog[day] || 0);
      if (left === 0) return { result: { ok: false, error: "You've used all your pauses for today. They reset at midnight." } };
      state.pauses[ruleId] = until;
      state.pauseReasons[ruleId] = String(reason || "").slice(0, 80);
      state.pauseLog[day] = (state.pauseLog[day] || 0) + 1;
      Pauses.prunePauseLog(state.pauseLog);
      return { result: { ok: true, until }, save: ["pauses", "pauseLog", "pauseReasons"] };
    });
  },

  async saveSettings({ settings }) {
    return withState((state) => {
      const next = Pauses.normalizeSettings({ ...state.settings, ...settings });
      const current = Pauses.normalizeSettings(state.settings);
      // Strict Mode only allows making pausing harder: a longer wait or fewer pauses.
      if (Strict.isProtectingAnywhere(state.strict, state.remoteStrict)) {
        const limit = (v) => (v == null ? Infinity : v);
        if (next.pauseWaitSeconds < current.pauseWaitSeconds || limit(next.pausesPerDay) > limit(current.pausesPerDay)) {
          return { result: { ok: false, error: "Strict Mode is on, so pausing can only get stricter until it ends." } };
        }
        // No-feed mode opens part of a locked site, so it can be switched off here but not on.
        if (Object.values(Research.RESEARCH_SITES).some(({ setting }) => next[setting] && !current[setting])) {
          return { result: { ok: false, error: "Strict Mode is on, so No-feed mode can't be turned on until it ends." } };
        }
      }
      state.settings = next;
      return { result: { ok: true, settings: next }, save: ["settings"] };
    });
  },

  async resume({ ruleId }) {
    return withState((state) => {
      delete state.pauses[ruleId];
      return { result: { ok: true }, save: ["pauses"] };
    });
  },

  async strictBegin({ config }) {
    return withState((state) => {
      if (state.strict.lifecycle !== Strict.StrictLifecycle.Inactive) return { result: { ok: false, error: "Strict Mode is already on." } };
      if (!state.rules.some((r) => r.enabled)) return { result: { ok: false, error: "Turn on at least one rule first." } };
      try {
        state.strict = Strict.beginActivation(config, Date.now());
      } catch (e) {
        return { result: { ok: false, error: e.message } };
      }
      return { result: { ok: true, strict: state.strict }, save: ["strict"] };
    });
  },

  async strictCancelActivation() {
    return strictStep((s) => Strict.cancelActivation(s));
  },

  async strictBeginDeactivation() {
    return strictStep((s) => Strict.beginDeactivation(s, Date.now()));
  },

  async strictKeepOn() {
    return strictStep((s) => Strict.cancelDeactivation(s));
  },

  async strictConfirmOff() {
    return strictStep((s) => Strict.confirmDeactivation(s));
  },

  async setCommitment({ text }) {
    const clean = String(text || "").trim().slice(0, 280);
    if (!clean) return { ok: false, error: "Write what you will get done today." };
    return withState((state) => {
      state.commitments[todayKey()] = { text: clean, createdAtMillis: Date.now() };
      const keys = Object.keys(state.commitments).sort();
      while (keys.length > 90) delete state.commitments[keys.shift()];
      return { result: { ok: true }, save: ["commitments"] };
    }).then((res) => {
      syncSoon(); // so the phone sees it within seconds
      return res;
    });
  },
};

const LOCKED = "Strict Mode is on, so this rule is locked until it ends.";

function syncSummary(state) {
  return {
    configured: Boolean(SUPABASE_URL && SUPABASE_ANON_KEY),
    email: state.sync.session?.email || null,
    lastSyncAt: state.sync.lastSyncAt || 0,
    lastOutcome: state.sync.lastOutcome,
    lastMessage: state.sync.lastMessage,
  };
}

function syncFailure(e) {
  return { ok: false, error: e instanceof SyncError ? e.message : "Something went wrong. Try again." };
}

Object.assign(handlers, {
  async syncRequestCode({ email }) {
    if (!isValidEmail(email)) return { ok: false, error: "Enter a valid email address." };
    try {
      await sync.requestCode(email);
      return { ok: true };
    } catch (e) {
      return syncFailure(e);
    }
  },

  async syncVerifyCode({ email, code }) {
    if (!/^\d{6,10}$/.test(String(code || "").trim())) return { ok: false, error: "Enter the code from the email." };
    try {
      const report = await sync.verifyCode(email, code);
      return { ok: true, report };
    } catch (e) {
      return syncFailure(e?.kind === "unauthorized" ? new SyncError("rejected", "That code didn't work. Request a new one.") : e);
    }
  },

  async syncNow() {
    const report = await sync.syncNow();
    return { ok: report.outcome === "Synced", report };
  },

  async syncSignOut() {
    await sync.signOut();
    return { ok: true };
  },
});

function strictStep(fn) {
  return withState((state) => {
    state.strict = fn(state.strict);
    return { result: { ok: true, strict: state.strict }, save: ["strict"] };
  });
}

function ctx(state) {
  return { rules: state.rules, ledger: state.ledger, pausedRuleIds: pausedIds(state), commitments: state.commitments, remoteLedger: state.remoteLedger };
}

function ruleView(state, rule, dayKey) {
  const snap = snapshot(currentEntry(state.ledger, rule, dayKey), rule, remoteFor(state.remoteLedger, rule, dayKey));
  const now = new Date();
  return {
    rule,
    snapshot: snap,
    pausedUntil: state.pauses[rule.id] || null,
    locked: Strict.isRuleProtected(state.strict, rule, state.pauses, state.remoteStrict),
    activeNow: isActiveAt(rule, orlojDay(now), minuteOfDay(now)),
    effectiveBlockedDomains: effectiveBlockedDomains(rule),
    effectiveEarnDomains: effectiveEarnDomains(rule),
  };
}

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  const handler = handlers[msg?.type];
  if (!handler) return false;
  handler(msg, sender)
    .then(sendResponse)
    .catch((err) => sendResponse({ ok: false, error: String(err?.message || err) }));
  return true;
});
