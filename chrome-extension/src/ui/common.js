import { RULE_TYPE_META, formatDuration, ratioLabel, ruleTitle, scheduleLabel, RuleType } from "../core/rules.js";

export function send(type, payload = {}) {
  return chrome.runtime.sendMessage({ type, ...payload });
}

/** Tiny element builder: h("div", { class: "card" }, child, "text") */
export function h(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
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

export const ICONS = {
  // sprout = earn, lock = complete, clock = schedule (same metaphors as the Android app)
  EarnRewardTime:
    '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 21v-9"/><path d="M12 12c0-4 3-7 8-7 0 4-3 7-8 7z"/><path d="M12 14c0-3-2.5-5.5-7-5.5 0 3 2.5 5.5 7 5.5z"/></svg>',
  CompleteToUnlock:
    '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="11" width="16" height="10" rx="2.5"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/></svg>',
  ScheduledBlock:
    '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>',
};

export function typeIcon(type) {
  return h("div", { class: `icon-dot type-${RULE_TYPE_META[type].accent}`, html: ICONS[type] });
}

export function typeBadge(type) {
  return h("span", { class: `badge type-${RULE_TYPE_META[type].accent}` }, RULE_TYPE_META[type].label);
}

/** One-line status for a rule, e.g. "4m 30s available" or "Blocking now". */
export function ruleStatus(view) {
  const { rule, snapshot, pausedUntil, activeNow } = view;
  if (!rule.enabled) return { text: "Off", tone: "warn" };
  if (pausedUntil) return { text: `Paused until ${new Date(pausedUntil).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" })}`, tone: "warn" };
  if (!activeNow) return { text: "Not blocking now (outside schedule)", tone: "warn" };
  switch (rule.type) {
    case RuleType.EarnRewardTime:
      return snapshot.remainingRewardSeconds > 0
        ? { text: `${formatDuration(snapshot.remainingRewardSeconds)} available`, tone: "ok" }
        : { text: snapshot.rewardIssuedSeconds > 0 ? "Out of earned time" : "No time earned yet", tone: "warn" };
    case RuleType.CompleteToUnlock: {
      const done = rule.requirements.filter((r) => (snapshot.requirementProgressSeconds[r.id] || 0) >= r.requiredSeconds).length;
      return done === rule.requirements.length
        ? { text: "Unlocked for today", tone: "ok" }
        : { text: `${done} of ${rule.requirements.length} done`, tone: "warn" };
    }
    case RuleType.ScheduledBlock:
      return { text: "Blocking now", tone: "warn" };
  }
  return { text: "", tone: "ok" };
}

export function requirementBars(view) {
  const { rule, snapshot } = view;
  return rule.requirements.map((r) => {
    const got = snapshot.requirementProgressSeconds[r.id] || 0;
    const pct = Math.min(100, Math.round((got / r.requiredSeconds) * 100));
    return h(
      "div",
      { class: "stack", style: "--c: var(--complete)" },
      h("div", { class: "row between small" }, h("span", {}, requirementLabel(r)), h("span", { class: "muted" }, `${formatDuration(Math.min(got, r.requiredSeconds))} / ${formatDuration(r.requiredSeconds)}`)),
      h("div", { class: "bar" }, h("span", { style: `width:${pct}%` }))
    );
  });
}

/** "leetcode.com", or "Duolingo (phone app)" for a requirement from the phone. */
export function requirementLabel(r) {
  if (r.id && !r.id.startsWith("web:")) return r.domain ? `${r.name} (app or ${r.domain})` : `${r.name} (phone app)`;
  return r.domain;
}

export function siteLink(domain) {
  return h("a", { href: `https://${domain}`, target: "_blank", rel: "noopener", class: "btn secondary small" }, `Open ${domain}`);
}

export { formatDuration, ratioLabel, ruleTitle, scheduleLabel, RULE_TYPE_META, RuleType };
