// Orloj service worker: owns all state, credits focused time, and gates sites.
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
} from "./core/rules.js";

const BLOCKED_PAGE = chrome.runtime.getURL("src/ui/blocked.html");
const MAX_TICK_SECONDS = 10; // never credit more than this for one heartbeat
const IDLE_SECONDS = 180; // no input for 3 min = idle: stop earning (spending still counts)
const DEFAULT_STATE = { rules: [], ledger: {}, pauses: {}, commitments: {}, blockedAttempts: {}, onboarded: false };

// ---------- Storage, serialised so concurrent ticks never overwrite each other ----------

let queue = Promise.resolve();
function withState(fn) {
  const run = queue.then(async () => {
    const state = { ...DEFAULT_STATE, ...(await chrome.storage.local.get(Object.keys(DEFAULT_STATE))) };
    const now = Date.now();
    let pausesChanged = false;
    for (const [id, until] of Object.entries(state.pauses)) {
      if (until <= now) {
        delete state.pauses[id];
        pausesChanged = true;
      }
    }
    const { result, save } = (await fn(state)) || {};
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

function evaluateUrl(state, url, now = new Date()) {
  const host = hostFromUrl(url);
  if (!host) return { host: null, allowed: true };
  const live = state.rules.filter((r) => r.enabled && !state.pauses[r.id]);
  const rs = runtimeStateFor(state.ledger, todayKey(now), state.commitments);
  const result = evaluateHost(live, host, orlojDay(now), minuteOfDay(now), rs);
  return { host, ...result, runtime: rs };
}

function blockedUrlFor(url) {
  return `${BLOCKED_PAGE}?url=${encodeURIComponent(url)}`;
}

function summarise(state, url, result) {
  const spend = result.spendRule ? result.runtime(result.spendRule).remainingRewardSeconds : null;
  return {
    host: result.host,
    allowed: result.allowed,
    gated: Boolean(result.matchingRules && result.matchingRules.length),
    remainingSeconds: spend,
    reason: result.primaryDenial?.reason || null,
    ruleId: result.primaryDenial?.rule.id || result.spendRule?.id || null,
  };
}

async function redirectIfBlocked(tabId, url) {
  if (!url || url.startsWith(BLOCKED_PAGE)) return;
  const verdict = await withState((state) => {
    const r = evaluateUrl(state, url);
    if (r.allowed) return { result: null };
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
});

chrome.runtime.onStartup.addListener(() => chrome.idle.setDetectionInterval(IDLE_SECONDS));

chrome.webNavigation.onBeforeNavigate.addListener(({ tabId, frameId, url }) => {
  if (frameId === 0) redirectIfBlocked(tabId, url);
});

chrome.webNavigation.onHistoryStateUpdated.addListener(({ tabId, frameId, url }) => {
  if (frameId === 0) redirectIfBlocked(tabId, url);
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
  if (changes.rules || changes.pauses) recheckAllTabs();
});

chrome.alarms.create("orloj-recheck", { periodInMinutes: 1 });
chrome.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === "orloj-recheck") recheckAllTabs();
});

async function recheckAllTabs() {
  const tabs = await chrome.tabs.query({});
  for (const tab of tabs) if (tab.id != null && tab.url) redirectIfBlocked(tab.id, tab.url);
}

// ---------- Messages from the content script and extension pages ----------

const handlers = {
  async tick({ url, elapsedMs }, sender) {
    const tabId = sender.tab?.id;
    const seconds = Math.min(MAX_TICK_SECONDS, Math.max(0, Math.round((elapsedMs || 0) / 1000)));
    const idle = await chrome.idle.queryState(IDLE_SECONDS);
    const host = hostFromUrl(url);
    if (!host) return { allowed: true };
    const out = await withState((state) => {
      let earnSeconds = seconds;
      if (idle !== "active") earnSeconds = 0; // away from keyboard: no earning
      if (idle === "locked") return { result: summarise(state, url, evaluateUrl(state, url)) };
      // Idle time still spends reward (e.g. a video playing) but never earns it.
      const result = applyActivity({
        ...ctx(state),
        host,
        seconds,
        earnSeconds,
      });
      const enriched = { ...result, host, runtime: runtimeStateFor(state.ledger, todayKey(), state.commitments) };
      return { result: summarise(state, url, enriched), save: ["ledger"] };
    });
    if (!out.allowed && tabId != null) {
      try {
        await chrome.tabs.update(tabId, { url: blockedUrlFor(url) });
      } catch {
        /* ignore */
      }
    }
    return out;
  },

  async check({ url }) {
    return withState((state) => ({ result: summarise(state, url, evaluateUrl(state, url)) }));
  },

  async blockInfo({ url }) {
    return withState((state) => {
      const r = evaluateUrl(state, url);
      const dayKey = todayKey();
      const rules = (r.matchingRules || []).map((rule) => ruleView(state, rule, dayKey));
      return {
        result: {
          host: r.host,
          allowed: r.allowed,
          reason: r.primaryDenial?.reason || null,
          primaryRuleId: r.primaryDenial?.rule.id || null,
          rules,
          commitmentToday: state.commitments[dayKey] || null,
        },
      };
    });
  },

  async getState() {
    return withState((state) => {
      const dayKey = todayKey();
      return {
        result: {
          rules: state.rules.map((rule) => ruleView(state, rule, dayKey)),
          commitmentToday: state.commitments[dayKey] || null,
          blockedAttemptsToday: state.blockedAttempts[dayKey] || 0,
          onboarded: state.onboarded,
        },
      };
    });
  },

  async saveRule({ rule }) {
    return withState((state) => {
      const clean = makeRule(rule);
      if (clean.blockedDomains.length === 0) return { result: { ok: false, error: "Add at least one site to block." } };
      if (clean.type === RuleType.EarnRewardTime && clean.earnDomains.length === 0) {
        return { result: { ok: false, error: "Add at least one site that earns time." } };
      }
      if (clean.type === RuleType.CompleteToUnlock && clean.requirements.length === 0) {
        return { result: { ok: false, error: "Add at least one site and how long to spend on it." } };
      }
      const i = state.rules.findIndex((r) => r.id === clean.id);
      if (i >= 0) state.rules[i] = { ...clean, createdAtMillis: state.rules[i].createdAtMillis };
      else state.rules.push({ ...clean, lastActivatedAtMillis: Date.now() });
      state.onboarded = true;
      return { result: { ok: true, rule: clean }, save: ["rules", "onboarded"] };
    });
  },

  async deleteRule({ id }) {
    return withState((state) => {
      state.rules = state.rules.filter((r) => r.id !== id);
      delete state.ledger[id];
      delete state.pauses[id];
      return { result: { ok: true }, save: ["rules", "ledger", "pauses"] };
    });
  },

  async setEnabled({ id, enabled }) {
    return withState((state) => {
      const rule = state.rules.find((r) => r.id === id);
      if (!rule) return { result: { ok: false } };
      rule.enabled = Boolean(enabled);
      if (rule.enabled) rule.lastActivatedAtMillis = Date.now();
      return { result: { ok: true }, save: ["rules"] };
    });
  },

  async pause({ ruleId, minutes }) {
    const mins = Math.min(60, Math.max(1, Number(minutes) || 5));
    return withState((state) => {
      state.pauses[ruleId] = Date.now() + mins * 60_000;
      return { result: { ok: true, until: state.pauses[ruleId] }, save: ["pauses"] };
    });
  },

  async resume({ ruleId }) {
    return withState((state) => {
      delete state.pauses[ruleId];
      return { result: { ok: true }, save: ["pauses"] };
    });
  },

  async setCommitment({ text }) {
    const clean = String(text || "").trim().slice(0, 280);
    if (!clean) return { ok: false, error: "Write what you will get done today." };
    return withState((state) => {
      state.commitments[todayKey()] = { text: clean, createdAtMillis: Date.now() };
      const keys = Object.keys(state.commitments).sort();
      while (keys.length > 90) delete state.commitments[keys.shift()];
      return { result: { ok: true }, save: ["commitments"] };
    });
  },
};

function ctx(state) {
  return { rules: state.rules, ledger: state.ledger, pausedRuleIds: pausedIds(state), commitments: state.commitments };
}

function ruleView(state, rule, dayKey) {
  const snap = snapshot(currentEntry(state.ledger, rule, dayKey), rule);
  const now = new Date();
  return {
    rule,
    snapshot: snap,
    pausedUntil: state.pauses[rule.id] || null,
    activeNow: isActiveAt(rule, orlojDay(now), minuteOfDay(now)),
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
