import { RULE_TYPE_META, formatDuration, formatMinute, ratioLabel, ruleTitle, scheduleLabel, RuleType, effectiveBlockedDomains, isTodos } from "../core/rules.js";

export function send(type, payload = {}) {
  return chrome.runtime.sendMessage({ type, ...payload });
}

/** Tiny element builder: h("div", { class: "card" }, child, "text") */
export function h(tag, attrs = {}, ...children) {
  const svg = tag === "svg" || attrs?.__svg;
  const node = svg ? document.createElementNS("http://www.w3.org/2000/svg", tag) : document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false || k === "__svg") continue;
    if (k.startsWith("on") && typeof v === "function") node.addEventListener(k.slice(2), v);
    else if (k === "html") node.innerHTML = v; // only ever used with our own static SVG strings
    else node.setAttribute(k, v === true ? "" : v);
  }
  for (const c of children.flat()) {
    if (c == null || c === false) continue;
    node.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return node;
}

/** The EarnIt glasses logo (two clock faces). `simple` drops the hands for tiny sizes. */
export function logo(width = 40, simple = false) {
  const hands = simple ? "" : '<g stroke="#1a1210" stroke-width="8" stroke-linecap="round" fill="none"><path d="M48 64V40M48 64l13-8M152 64l17-17M152 64l-12-9"/></g>';
  const ticks = width >= 90 ? '<g stroke="#1a1210" stroke-width="6" stroke-linecap="round"><path d="M48 30v4M48 94v4M14 64h4M78 64h4M152 30v4M152 94v4M118 64h4M182 64h4"/></g>' : "";
  return h("span", {
    class: "logo",
    "aria-hidden": "true",
    style: `display:inline-flex;width:${width}px`,
    html: `<svg viewBox="0 0 200 110" width="${width}"><path d="M80 52q20-18 40 0" fill="none" stroke="#f5b8a8" stroke-width="9"/><circle cx="48" cy="64" r="40" fill="#f5b8a8"/><circle cx="152" cy="64" r="40" fill="#f5b8a8"/>${hands}${ticks}</svg>`,
  });
}

const svg = (body, size = 22, sw = 2) =>
  `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="${sw}" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${body}</svg>`;

export const ICON = {
  // Same metaphors as the phone: arrow up = earn, lock = complete, clock = schedule.
  EarnRewardTime: (s) => svg('<path d="M12 19V5M5 12l7-7 7 7"/>', s, 2.2),
  CompleteToUnlock: (s) => svg('<rect x="5" y="11" width="14" height="10" rx="2.5"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>', s),
  ScheduledBlock: (s) => svg('<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l-3 2"/>', s),
  chevron: (s = 18) => svg('<path d="M9 6l6 6-6 6"/>', s),
  back: (s = 18) => svg('<path d="M15 6l-6 6 6 6"/>', s, 2.2),
  plus: (s = 16) => svg('<path d="M12 5v14M5 12h14"/>', s, 2.4),
  close: (s = 16) => svg('<path d="M6 6l12 12M18 6L6 18"/>', s),
  external: (s = 18) => svg('<path d="M7 17L17 7M9 7h8v8"/>', s, 2.2),
  check: (s = 16) => svg('<path d="M5 12l5 5 9-10"/>', s, 2.6),
  updown: (s = 14) => svg('<path d="M8 9l4-4 4 4M8 15l4 4 4-4"/>', s, 2.2),
  pause: (s = 22) => `<svg width="${s}" height="${s}" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><rect x="6" y="5" width="4" height="14" rx="1.2"/><rect x="14" y="5" width="4" height="14" rx="1.2"/></svg>`,
  shield: (s = 20) => svg('<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/>', s),
  shieldLock: (s = 40) => svg('<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><rect x="9" y="11" width="6" height="5" rx="1"/><path d="M10 11V9.5a2 2 0 0 1 4 0V11"/>', s),
  sync: (s = 18) => svg('<path d="M4 12a8 8 0 0 1 14-5.3M20 12a8 8 0 0 1-14 5.3"/><path d="M18 3v4h-4M6 21v-4h4"/>', s),
  gear: (s = 18) => svg('<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>', s),
};

const TYPE_CLASS = { EarnRewardTime: "c-earn", CompleteToUnlock: "c-complete", ScheduledBlock: "c-schedule" };
export const typeClass = (type) => TYPE_CLASS[type] || "c-muted";

export function typeIcon(type, small = false) {
  return h("span", { class: `type-icon ${small ? "sm" : ""} ${typeClass(type)}`, html: ICON[type](small ? 18 : 22) });
}

/** Chrome's stand-in icon for sites it has no favicon for is a grey globe: every pixel is grey. */
function looksLikeDefaultGlobe(img) {
  try {
    const c = document.createElement("canvas");
    c.width = c.height = 16;
    const ctx = c.getContext("2d", { willReadFrequently: true });
    ctx.drawImage(img, 0, 0, 16, 16);
    const d = ctx.getImageData(0, 0, 16, 16).data;
    for (let i = 0; i < d.length; i += 4) {
      if (d[i + 3] > 40 && Math.max(d[i], d[i + 1], d[i + 2]) - Math.min(d[i], d[i + 1], d[i + 2]) > 24) return false;
    }
    return true;
  } catch {
    return false;
  }
}

/** Site icon from Chrome's favicon cache, with a lettered tile underneath while it loads or if there is none. */
const FAV_COLORS = ["#7fb0f0", "#8fcb8f", "#f08a7e", "#c9a2e0", "#e8c28a", "#e8e2dc", "#6fa8dc"];
export function favicon(domain) {
  const letter = (domain || "?").replace(/^www\./, "")[0]?.toUpperCase() || "?";
  const color = FAV_COLORS[[...(domain || "")].reduce((a, c) => a + c.charCodeAt(0), 0) % FAV_COLORS.length];
  const tile = h("span", { class: "fav", style: `background:${color}` }, letter);
  if (domain && chrome.runtime?.getURL) {
    const img = h("img", { alt: "", src: `${chrome.runtime.getURL("/_favicon/")}?pageUrl=${encodeURIComponent("https://" + domain)}&size=32` });
    // Chrome returns a grey globe for unknown sites; keep the letter tile unless a real icon loads.
    img.addEventListener("load", () => {
      if (img.naturalWidth >= 16 && !looksLikeDefaultGlobe(img)) { tile.textContent = ""; tile.style.background = "#fff"; tile.append(img); }
    });
  }
  return tile;
}

/** "1:35" style balance (hours:minutes), as on the phone's Today screen. */
export function formatBalance(seconds) {
  const m = Math.floor(Math.max(0, seconds) / 60);
  return `${Math.floor(m / 60)}:${String(m % 60).padStart(2, "0")}`;
}

/** "1 h 35 min", "12 min", "45 s". */
export function formatLong(seconds) {
  const s = Math.max(0, Math.floor(seconds));
  if (s < 60) return `${s} s`;
  const m = Math.floor(s / 60);
  const hh = Math.floor(m / 60);
  return hh ? `${hh} h ${m % 60} min` : `${m} min`;
}

export const timeOfDay = (ms) => new Date(ms).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });

function list(items) {
  if (items.length <= 1) return items.join("");
  if (items.length === 2) return `${items[0]} and ${items[1]}`;
  return `${items.slice(0, -1).join(", ")} and ${items[items.length - 1]}`;
}

export function blockedLabel(rule) {
  const sites = effectiveBlockedDomains(rule);
  return sites.length > 3 ? `${sites.slice(0, 2).join(", ")} and ${sites.length - 2} more` : list(sites) || "no sites yet";
}

function windowLabel(rule) {
  const w = rule.timeWindows[0];
  if (!w || (w.startMinute === 0 && w.endMinute === 1440)) return "";
  return ` ${formatMinute(w.startMinute)} to ${formatMinute(w.endMinute)}`;
}

/** One plain sentence per rule, like the phone's rule cards. */
export function ruleSentence(rule) {
  switch (rule.type) {
    case RuleType.EarnRewardTime:
      return `Every 10 min on your earn sites adds ${rule.rewardSecondsPerProductiveSecond} min to ${blockedLabel(rule)}`;
    case RuleType.CompleteToUnlock: {
      const reqs = rule.requirements.map((r) => (isTodos(r) ? "your to-dos" : `${Math.round(r.requiredSeconds / 60)} min on ${r.domain || r.name}`));
      return `${list(reqs)} ${reqs.length > 1 ? "unlock" : "unlocks"} ${blockedLabel(rule)} for the rest of today`;
    }
    case RuleType.ScheduledBlock: {
      const days = scheduleLabel(rule).split(",")[0];
      return `${blockedLabel(rule)} locked${windowLabel(rule) || " all day"}, ${days.toLowerCase()}`;
    }
  }
  return "";
}

/** What's left of one requirement, in words: minutes for sites and apps, never for to-dos. */
export function requirementLeft(r, got) {
  return isTodos(r) ? "On your phone" : `${Math.floor(got / 60)} / ${Math.round(r.requiredSeconds / 60)} min`;
}

/** Minutes done and needed (to-dos aren't minutes), and how many requirements are done. */
export function requirementTotals(view) {
  const { rule, snapshot } = view;
  let got = 0;
  let need = 0;
  let done = 0;
  let todosLeft = false;
  for (const r of rule.requirements) {
    const p = Math.min(r.requiredSeconds, snapshot.requirementProgressSeconds[r.id] || 0);
    const complete = p >= r.requiredSeconds;
    if (complete) done += 1;
    if (isTodos(r)) {
      todosLeft = !complete;
      continue;
    }
    got += p;
    need += r.requiredSeconds;
  }
  return { got, need, done, count: rule.requirements.length, todosLeft };
}

/** Status chip for a rule: { text, cls, kind }. */
export function ruleStatus(view) {
  const { rule, snapshot, pausedUntil, activeNow } = view;
  if (!rule.enabled) return { text: "Off", cls: "c-muted", kind: "off" };
  if (pausedUntil) return { text: `Paused · back at ${timeOfDay(pausedUntil)}`, cls: "c-paused", kind: "paused" };
  if (!activeNow) return { text: "Not active right now", cls: "c-muted", kind: "idle" };
  switch (rule.type) {
    case RuleType.EarnRewardTime:
      return snapshot.remainingRewardSeconds > 0
        ? { text: `Earn · ${formatBalance(snapshot.remainingRewardSeconds)} ready`, cls: "c-earn", kind: "ok" }
        : { text: "Earn · none ready yet", cls: "c-earn", kind: "empty" };
    case RuleType.CompleteToUnlock: {
      const t = requirementTotals(view);
      return t.done === t.count
        ? { text: "Unlocked for today", cls: "c-complete", kind: "ok" }
        : { text: `Locked · ${Math.floor(t.got / 60)} of ${Math.round(t.need / 60)} min${t.todosLeft ? " + to-dos" : ""}`, cls: "c-complete", kind: "locked" };
    }
    case RuleType.ScheduledBlock:
      return { text: lockedUntil(rule), cls: "c-schedule", kind: "locked" };
  }
  return { text: "", cls: "c-muted", kind: "idle" };
}

/** "Locked until 5:00 PM" for the time window that is running now, or "Locked all day". */
export function lockedUntil(rule, now = new Date()) {
  const m = now.getHours() * 60 + now.getMinutes();
  const w = (rule.timeWindows || []).find((t) => (t.startMinute <= t.endMinute ? m >= t.startMinute && m < t.endMinute : m >= t.startMinute || m < t.endMinute));
  if (!w || (w.startMinute === 0 && w.endMinute >= 1439)) return "Locked all day";
  return `Locked until ${formatMinute(w.endMinute)}`;
}

/** Short line under a rule in the popup: "1:35 ready · youtube.com, instagram.com". */
export function popupLine(view) {
  const st = ruleStatus(view);
  const sites = effectiveBlockedDomains(view.rule);
  const where = sites.length > 2 ? `${sites.slice(0, 2).join(", ")} +${sites.length - 2}` : sites.join(", ");
  let text = st.text;
  if (st.kind !== "paused" && st.kind !== "off" && st.kind !== "idle") {
    if (view.rule.type === RuleType.EarnRewardTime) {
      text = view.snapshot.remainingRewardSeconds > 0 ? `${formatBalance(view.snapshot.remainingRewardSeconds)} ready` : "Nothing ready yet";
    } else if (view.rule.type === RuleType.CompleteToUnlock && st.kind === "locked") {
      const t = requirementTotals(view);
      text = `${Math.floor(t.got / 60)} of ${Math.round(t.need / 60)} min done${t.todosLeft ? ", to-dos left" : ""}`;
    }
  }
  return where ? `${text} · ${where}` : text;
}

export function statusChip(view) {
  const st = ruleStatus(view);
  const mark = st.kind === "paused" ? h("span", { html: ICON.pause(11), style: "display:inline-flex" }) : h("span", { class: "dot" });
  return h("span", { class: `chip ${st.cls}` }, mark, st.text);
}

/** Reward Time ready across all Earn rules (what the phone's Today card shows). */
export function totalReward(views) {
  return views
    .filter((v) => v.rule.enabled && v.rule.type === RuleType.EarnRewardTime && !v.pausedUntil)
    .reduce((sum, v) => sum + v.snapshot.remainingRewardSeconds, 0);
}

/** Focus time today: the most any Earn or Complete rule has counted (they often share sites). */
export function focusToday(views) {
  return views.reduce((max, v) => {
    const t = v.rule.type === RuleType.CompleteToUnlock ? requirementTotals(v).got : v.snapshot.productiveCreditedSeconds;
    return Math.max(max, t || 0);
  }, 0);
}

export function pageHeader(active) {
  return h("header", { class: "topbar" },
    h("a", { class: "brand", href: "options.html#today" }, logo(40), "EarnIt"),
    h("nav", { class: "tabs", "aria-label": "EarnIt" },
      h("a", { href: "options.html#today", "aria-current": active === "today" ? "page" : null }, "Today"),
      h("a", { href: "options.html#settings", "aria-current": active === "settings" ? "page" : null }, "Settings")),
    h("a", { class: "sync-status", id: "sync-status", href: "options.html#settings", hidden: true }));
}

/** A sync problem worth showing loudly, or null. Sign-outs used to be silent, which hid a broken sync for days. */
export function syncNotice(sync, now = Date.now()) {
  if (!sync?.configured) return null;
  if (!sync.email && sync.lastOutcome === "SessionExpired") return { title: "Sync is signed out", text: "Sign in again so your phone and this browser keep sharing rules and time." };
  if (sync.email && sync.lastOutcome && sync.lastOutcome !== "Synced" && (!sync.lastSyncAt || now - sync.lastSyncAt > 60 * 60 * 1000)) {
    const since = sync.lastSyncAt ? ` since ${new Date(sync.lastSyncAt).toLocaleString([], { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" })}` : "";
    return { title: `Not synced${since}`, text: sync.lastMessage || "Open Settings and press Sync now." };
  }
  return null;
}

/** Top-bar line that says whether this browser is synced with the phone. Hidden when signed out. */
export function updateSyncStatus(sync) {
  const el = document.getElementById("sync-status");
  if (!el) return;
  const notice = syncNotice(sync);
  if (!sync?.email && !notice) { el.hidden = true; return; }
  const ok = sync.lastOutcome === "Synced" && Date.now() - sync.lastSyncAt < 30 * 60 * 1000;
  el.hidden = false;
  el.classList.toggle("stale", !ok);
  el.textContent = ok ? "Synced with your phone" : sync.lastOutcome === "SessionExpired" ? "Sign in again to sync" : "Not synced lately";
}

export { formatDuration, formatMinute, ratioLabel, ruleTitle, scheduleLabel, RULE_TYPE_META, RuleType, isTodos };
