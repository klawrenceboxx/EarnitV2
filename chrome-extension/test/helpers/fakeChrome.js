// Shared stubs: a fake chrome.* for the real service worker, and a fake page for the real content script.
import { readFileSync } from "node:fs";
import vm from "node:vm";

const EXT = new URL("../../", import.meta.url);

const event = () => {
  const ls = [];
  return { addListener: (f) => ls.push(f), fire: (...a) => ls.map((f) => f(...a)), ls };
};

export function fakeChrome({ local = {}, tabs = [] } = {}) {
  const c = {
    calls: { get: 0, set: 0, updates: [], injected: [], reloads: [] },
    failSet: false,
    _local: structuredClone(local),
    _session: {},
    _tabs: tabs,
    _pages: {}, // tab id -> startPage()
    runtime: {
      id: "x", getURL: (p) => `chrome-extension://x/${p}`, getManifest: () => ({ version: "0", content_scripts: [{ js: ["src/content.js"] }] }),
      onInstalled: event(), onStartup: event(), onMessage: event(),
    },
    storage: {
      onChanged: event(),
      session: { get: async (k) => ({ [k]: c._session[k] }), set: async (o) => void Object.assign(c._session, structuredClone(o)) },
      local: {
        get: async (keys) => { c.calls.get++; return structuredClone(Object.fromEntries(keys.filter((k) => k in c._local).map((k) => [k, c._local[k]]))); },
        set: async (o) => {
          c.calls.set++;
          if (c.failSet) throw new Error("IO error: no space left on device");
          const changes = {};
          for (const [k, v] of Object.entries(structuredClone(o))) {
            if (JSON.stringify(c._local[k]) !== JSON.stringify(v)) changes[k] = { oldValue: c._local[k], newValue: v };
            c._local[k] = v;
          }
          if (Object.keys(changes).length) c.storage.onChanged.fire(changes, "local");
        },
      },
    },
    tabs: {
      onRemoved: event(), onUpdated: event(), onActivated: event(),
      get: async (id) => c._tabs.find((t) => t.id === id),
      query: async () => c._tabs,
      update: async (id, p) => { c.calls.updates.push({ id, ...p }); const t = c._tabs.find((x) => x.id === id); if (t && p.url) t.url = p.url; },
      reload: async (id) => void c.calls.reloads.push(id),
      sendMessage: async (id, m) => { if (!c._pages[id]) throw new Error("Could not establish connection."); c._pages[id].receive(m); },
      create: async () => {},
    },
    scripting: { executeScript: async (o) => void c.calls.injected.push(o.target.tabId) },
    webNavigation: { onBeforeNavigate: event(), onHistoryStateUpdated: event(), onCommitted: event() },
    webRequest: { onCompleted: event() },
    alarms: { create: () => {}, onAlarm: event() },
    idle: { state: "active", setDetectionInterval: () => {}, queryState: async () => c.idle.state },
    action: { setBadgeText: async () => {}, setBadgeBackgroundColor: async () => {} },
    extension: { isAllowedIncognitoAccess: async () => true },
  };
  // Fails loudly when a handler throws, so a broken fixture can't pass for a reproduced bug.
  c.message = (msg, sender = {}) => new Promise((res, rej) => c.runtime.onMessage.ls[0](msg, sender, (r) => (r?.ok === false && r.error && !c.failSet ? rej(new Error(r.error)) : res(r))));
  return c;
}

let n = 0;
/** A fresh copy of the real background.js running against `chrome`. */
export async function startWorker(chrome) {
  globalThis.chrome = chrome;
  await import(`${new URL("src/background.js", EXT).href}?n=${n++}`);
  return chrome;
}
export const settle = (ms = 40) => new Promise((r) => setTimeout(r, ms));

/** The real content.js in a fake page. `page` is mutable: { visible, focus, now }. */
export function startPage({ url = "https://www.youtube.com/watch?v=a", reply }) {
  const page = { visible: true, focus: true, now: 1_000_000, prerendering: false, ticks: [], timers: [], dom: [] };
  const node = () => ({ style: {}, setAttribute() {}, append() {}, appendChild() {}, addEventListener() {}, remove() { page.dom = page.dom.filter((x) => x !== this); }, lastChild: {}, firstChild: {}, isConnected: true });
  const on = {};
  const listen = (t, f) => ((on[t] ||= []).push(f));
  const root = { appendChild: (x) => page.dom.push(x) };
  const document = {
    get visibilityState() { return page.visible ? "visible" : "hidden"; }, hasFocus: () => page.focus, get prerendering() { return page.prerendering; },
    addEventListener: listen, removeEventListener() {}, createElement: node, createElementNS: node, body: root, documentElement: root,
    pictureInPictureElement: null, querySelectorAll: () => page.media || [], querySelector: () => (page.media || [])[0] || null,
  };
  const win = { addEventListener: listen };
  const messages = event();
  win.top = win;
  const sandbox = {
    window: win, document, location: new URL(url), console, HTMLVideoElement: class {}, Promise,
    Date: { now: () => page.now },
    setTimeout: (f, ms) => { const t = { f, at: page.now + ms }; page.timers.push(t); return t; },
    clearTimeout: (t) => { page.timers = page.timers.filter((x) => x !== t); },
    chrome: { runtime: { id: "x", onMessage: messages, sendMessage: async (m) => { page.ticks.push({ ...m, at: page.now }); return reply(m, page); } } },
  };
  vm.createContext(sandbox);
  page.inject = () => vm.runInContext(readFileSync(new URL("src/content.js", EXT), "utf8"), sandbox);
  page.inject();
  page.receive = (m) => messages.fire(m, {}, () => {});
  page.fire = async (t) => { for (const f of on[t] || []) f({}); await new Promise((r) => setImmediate(r)); };
  page.advance = async (ms) => {
    const end = page.now + ms;
    for (;;) {
      await new Promise((r) => setImmediate(r));
      const t = page.timers.filter((x) => x.at <= end).sort((a, b) => a.at - b.at)[0];
      if (!t) break;
      page.timers = page.timers.filter((x) => x !== t);
      page.now = Math.max(page.now, t.at);
      t.f();
    }
    page.now = end;
    await new Promise((r) => setImmediate(r));
  };
  page.charged = () => page.ticks.reduce((s, t) => s + Math.min(10, Math.round((t.elapsedMs || 0) / 1000)), 0);
  return page;
}

const ALL = { activeDays: [1, 2, 3, 4, 5, 6, 7], timeWindows: [{ startMinute: 0, endMinute: 1440 }] };
export const earnRule = (over = {}) => ({ id: "e", type: "EarnRewardTime", enabled: true, blockedDomains: ["youtube.com"], earnDomains: ["duolingo.com"], rewardSecondsPerProductiveSecond: 5, requirements: [], appSites: {}, phoneApps: { earn: [], blocked: [] }, ...ALL, ...over });
