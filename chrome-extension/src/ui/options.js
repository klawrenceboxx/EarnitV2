// EarnIt rules and settings page. One page, several views chosen by the URL hash:
//   #today · #rule/<id> · #new · #new/<type> · #edit/<id> · #settings · #pause/<id>
import {
  send, h, ICON, favicon, typeIcon, typeClass, statusChip, ruleStatus, ruleSentence, ruleTitle, scheduleLabel,
  formatBalance, formatLong, formatMinute, totalReward, focusToday, requirementTotals, requirementLeft, isTodos, pageHeader, updateSyncStatus, timeOfDay, RuleType, RULE_TYPE_META,
} from "./common.js";
import { ALLOWED_RATIOS, normalizeDomain, effectiveBlockedDomains, effectiveEarnDomains } from "../core/rules.js";
import { PAUSE_LENGTHS, PAUSE_REASONS, PAUSE_WAIT_CHOICES, PAUSES_PER_DAY_CHOICES } from "../core/pauses.js";
import { RESEARCH_SITES, NO_FEED_NAME, NO_FEED_LINE } from "../core/research.js";
import { renderStrictCard } from "./strict-ui.js";
import { renderSyncCard } from "./sync-ui.js";

const $ = (id) => document.getElementById(id);
const view = $("view");
const DAY_LETTERS = ["M", "T", "W", "T", "F", "S", "S"];
const DAY_NAMES = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];
const BLOCK_PRESETS = ["youtube.com", "instagram.com", "tiktok.com", "x.com", "reddit.com", "netflix.com", "facebook.com"];
const EARN_PRESETS = ["docs.google.com", "notion.com", "duolingo.com", "github.com", "khanacademy.org", "leetcode.com"];
const TYPE_COPY = {
  EarnRewardTime: { blurb: "Time on good sites earns time on the sites you lock.", example: "e.g. 10 min on Duolingo earns 5 min of YouTube" },
  CompleteToUnlock: { blurb: "Finish your minutes first, then the sites open for the day.", example: "e.g. read 30 min before Reddit opens" },
  ScheduledBlock: { blurb: "Sites stay locked during the hours you pick.", example: "e.g. no social sites 9:00 to 17:00" },
};
const PHONE = '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><rect x="7" y="3" width="10" height="18" rx="2"/></svg>';
const welcome = new URLSearchParams(location.search).has("welcome");

let state = null;
let route = { name: "today" };
let draft = null; // rule being edited
let pickedType = RuleType.EarnRewardTime;
let armedDelete = null;
let settingsRoots = null;

// ---------- Routing ----------

function parseRoute() {
  const [name = "today", arg] = location.hash.replace(/^#/, "").split("/");
  return { name: name || "today", arg: arg ? decodeURIComponent(arg) : null };
}

async function go() {
  route = parseRoute();
  state = await send("getState");
  draft = null;
  armedDelete = null;
  settingsRoots = null;
  const tab = route.name === "settings" || route.name === "pause" ? "settings" : "today";
  $("header").replaceChildren(pageHeader(tab));
  updateSyncStatus(state?.sync);
  window.scrollTo(0, 0);
  render();
  if (route.name === "pause") {
    const v = findView(route.arg);
    if (v) openPause(v);
  }
}

function render() {
  switch (route.name) {
    case "rule": return renderDetail();
    case "new": return route.arg ? renderEditor() : renderTypePicker();
    case "edit": return renderEditor();
    case "settings":
    case "pause": return renderSettings();
    default: return renderToday();
  }
}

const findView = (id) => state.rules.find((v) => v.rule.id === id);
const nav = (hash) => { location.hash = hash; };

// ---------- Today ----------

function renderToday() {
  const views = state.rules;
  const content = h("main", { class: "page" },
    h("h1", {}, "Today"),
    welcome && views.length === 0
      ? h("section", { class: "card stack", style: "margin-top:20px" },
          h("h3", {}, "Welcome to EarnIt"),
          h("p", { class: "muted" }, "Distracting sites stay closed until you earn them. Make a rule: choose the sites to lock, then what opens them. Time only counts while a tab is in front and your window is focused."))
      : "",
    h("section", { class: "card", style: "margin-top:20px;padding:26px 28px;display:flex;align-items:flex-end;gap:24px" },
      h("div", { class: "grow" },
        h("p", { class: "label" }, "Reward time"),
        h("p", { class: "num", style: "margin-top:6px;font-size:64px;line-height:68px;font-weight:700" }, formatBalance(totalReward(views))),
        h("p", { class: "muted", style: "margin-top:8px" }, "Earned today. Unused time resets at midnight.")),
      h("div", { style: "display:flex;flex-direction:column;gap:6px;align-items:flex-end;text-align:right" },
        h("span", { class: "label" }, "Focus today"),
        h("span", { class: "num", style: "font-size:22px;font-weight:700;color:var(--earn)" }, formatLong(focusToday(views))),
        h("span", { class: "small muted" }, `${state.blockedAttemptsToday} visit${state.blockedAttemptsToday === 1 ? "" : "s"} stopped`))),
    h("div", { class: "row between", style: "margin-top:34px;margin-bottom:16px" },
      h("h2", {}, "Your rules"),
      h("a", { class: "btn small", href: "#new", style: "padding:11px 18px" }, h("span", { html: ICON.plus(16), style: "display:inline-flex" }), "New rule")),
    views.length === 0
      ? h("div", { class: "card stack" },
          h("h3", {}, "No rules yet"),
          h("p", { class: "muted" }, "Start with one: lock your biggest time sink and pick what earns it back."),
          h("a", { class: "btn", href: "#new" }, "Create a rule"))
      : h("div", { style: "display:flex;flex-direction:column;gap:12px" }, views.map(ruleCard)),
    state.sync?.email ? h("p", { class: "small muted", style: "margin-top:24px;display:flex;align-items:center;gap:8px" }, h("span", { class: "dot", style: "color:var(--earn)" }), "Synced with your phone") : "");
  view.replaceChildren(content);
}

function ruleCard(v) {
  return h("a", { class: "card rule-card", href: `#rule/${encodeURIComponent(v.rule.id)}` },
    typeIcon(v.rule.type),
    h("span", { class: "grow", style: "display:flex;flex-direction:column;gap:6px" },
      h("span", { style: "font-size:18px;font-weight:600" }, ruleTitle(v.rule)),
      h("span", { class: "muted" }, ruleSentence(v.rule)),
      h("span", { class: "row", style: "gap:8px" }, statusChip(v), v.locked ? h("span", { class: "chip c-strict" }, h("span", { class: "dot" }), "Strict Mode") : "")),
    h("span", { style: "color:var(--muted);display:inline-flex", html: ICON.chevron(18) }));
}

// ---------- Rule detail ----------

function siteLines(domains, right) {
  if (!domains.length) return [h("p", { class: "muted small", style: "padding:8px 0" }, "None yet")];
  return domains.map((d) => h("div", { class: "site-line" }, favicon(d), h("span", { class: "grow" }, d), right ? right(d) : ""));
}

const openLink = (d) => h("a", { href: `https://${d}`, target: "_blank", rel: "noopener", class: "small", style: "font-weight:600" }, "Open");

function renderDetail() {
  const v = findView(route.arg);
  if (!v) { view.replaceChildren(h("main", { class: "page" }, h("p", { class: "muted" }, "That rule no longer exists. "), h("a", { href: "#today" }, "Back to your rules"))); return; }
  const { rule, snapshot } = v;
  const st = ruleStatus(v);
  const typeWord = { EarnRewardTime: "Earn rule", CompleteToUnlock: "Unlock rule", ScheduledBlock: "Schedule" }[rule.type];
  const stateWord = !rule.enabled ? "Off" : v.pausedUntil ? `Paused until ${timeOfDay(v.pausedUntil)}` : v.activeNow ? "Active" : "Not active right now";
  const phoneApps = (list) => (list || []).length ? h("p", { class: "small muted", style: "margin-top:6px" }, `Also on your phone: ${list.map((a) => a.name).join(", ")}`) : "";

  let hero;
  if (rule.type === RuleType.EarnRewardTime) {
    hero = h("section", { class: "card", style: "display:flex;gap:28px;align-items:center" },
      h("div", { class: "grow" },
        h("p", { class: "label" }, "Reward time ready"),
        h("p", { class: "num", style: "margin-top:4px;font-size:56px;line-height:62px;font-weight:700;color:var(--earn)" }, formatLong(snapshot.remainingRewardSeconds)),
        h("p", { class: "muted", style: "margin-top:4px" }, "Used up second by second while a locked site is in front.")),
      h("div", { style: "width:200px;display:flex;flex-direction:column;gap:6px" },
        h("span", { class: "label" }, "Focus today"),
        h("span", { class: "num", style: "font-size:20px;font-weight:700" }, formatLong(snapshot.productiveCreditedSeconds)),
        h("span", { class: "small muted" }, `Earned today: ${formatLong(snapshot.rewardIssuedSeconds)}`)));
  } else if (rule.type === RuleType.CompleteToUnlock) {
    const t = requirementTotals(v);
    hero = h("section", { class: "card" },
      h("div", { class: "row between" }, h("p", { class: "label" }, "Today's progress"), h("span", { class: "small", style: "color:var(--complete);font-weight:600" }, t.done === t.count ? "Unlocked for today" : `${t.done} of ${t.count} done`)),
      ...rule.requirements.map((r) => {
        const got = Math.min(r.requiredSeconds, snapshot.requirementProgressSeconds[r.id] || 0);
        const done = got >= r.requiredSeconds;
        return h("div", { style: "margin-top:14px" },
          h("div", { class: "row", style: "gap:10px" }, favicon(r.domain), h("span", { class: "grow" }, r.domain || r.name),
            done ? h("span", { class: "small", style: "color:var(--earn);font-weight:600;display:inline-flex;gap:4px;align-items:center" }, h("span", { html: ICON.check(16), style: "display:inline-flex" }), "Done")
                 : h("span", { class: "small muted num" }, requirementLeft(r, got)),
            r.domain && !done ? openLink(r.domain) : ""),
          h("div", { class: `bar ${done ? "c-earn" : "c-complete"}`, style: "margin-top:8px;height:8px" }, h("span", { style: `width:${Math.round((got / r.requiredSeconds) * 100)}%` })));
      }));
  } else {
    hero = h("section", { class: "card" },
      h("p", { class: "label" }, "Right now"),
      h("p", { style: "margin-top:4px;font-size:28px;font-weight:700;color:var(--schedule)" }, v.activeNow && rule.enabled ? "Locked" : "Open"),
      h("p", { class: "muted", style: "margin-top:4px" }, scheduleLabel(rule)));
  }

  let sites;
  if (rule.type === RuleType.EarnRewardTime) {
    sites = h("div", { class: "two" },
      h("section", { class: "card" }, h("p", { class: "label", style: "margin-bottom:6px" }, "Time here earns time"), ...siteLines(rule.earnDomains, openLink), phoneApps(rule.phoneApps?.earn)),
      h("section", { class: "card" }, h("p", { class: "label", style: "margin-bottom:6px" }, "Spend it on"), ...siteLines(effectiveBlockedDomains(rule)), phoneApps(rule.phoneApps?.blocked)));
  } else {
    sites = h("section", { class: "card" }, h("p", { class: "label", style: "margin-bottom:6px" }, rule.type === RuleType.CompleteToUnlock ? "Then these open" : "Locked sites"), ...siteLines(effectiveBlockedDomains(rule)), phoneApps(rule.phoneApps?.blocked));
  }

  const how = {
    EarnRewardTime: `Every 10 min on your earn sites adds ${rule.rewardSecondsPerProductiveSecond} min.`,
    CompleteToUnlock: `Finish your minutes and the sites open for the rest of the day.${rule.requiresDailyCommitment ? " You also write what you'll get done today." : ""}`,
    ScheduledBlock: "The sites stay locked during these hours. Nothing to earn.",
  }[rule.type];

  const del = h("button", { class: "link-btn danger", style: "padding:0 24px;font-size:16px", disabled: v.locked, onclick: async (e) => {
    if (armedDelete !== rule.id) {
      armedDelete = rule.id;
      e.currentTarget.textContent = "Click again to delete";
      setTimeout(() => { if (armedDelete === rule.id) { armedDelete = null; render(); } }, 4000);
      return;
    }
    const res = await send("deleteRule", { id: rule.id });
    if (res?.ok) nav("#today");
  } }, "Delete rule");

  const enabledSwitch = h("label", { class: "switch", title: rule.enabled ? "Turn this rule off" : "Turn this rule on" },
    h("input", { type: "checkbox", checked: rule.enabled, disabled: v.locked && rule.enabled, "aria-label": "Rule on", onchange: async (e) => { await send("setEnabled", { id: rule.id, enabled: e.target.checked }); refresh(); } }),
    h("span"));

  view.replaceChildren(h("main", { class: "page", style: "display:flex;flex-direction:column;gap:18px" },
    h("div", { class: "row between" },
      h("a", { href: "#today", style: "display:inline-flex;align-items:center;gap:6px;font-size:16px" }, h("span", { html: ICON.back(18), style: "display:inline-flex" }), "Your rules"),
      v.locked ? h("span", { class: "chip c-strict" }, h("span", { class: "dot" }), "Locked by Strict Mode")
               : h("a", { href: `#edit/${encodeURIComponent(rule.id)}`, style: "font-size:16px;font-weight:600" }, "Edit")),
    h("div", { class: "row", style: "gap:18px" },
      h("span", { class: `type-icon ${typeClass(rule.type)}`, style: "width:64px;height:64px;border-radius:16px", html: ICON[rule.type](28) }),
      h("div", { style: "display:flex;flex-direction:column;gap:8px" },
        h("h1", { style: "font-size:34px;line-height:38px" }, ruleTitle(rule)),
        h("span", {}, h("span", { class: `chip ${st.kind === "paused" ? "c-paused" : rule.enabled ? typeClass(rule.type) : "c-muted"}` }, h("span", { class: "dot" }), `${typeWord} · ${stateWord}`)))),
    hero,
    sites,
    h("section", { class: "card", style: "display:flex;gap:24px" },
      h("div", { class: "grow" }, h("p", { class: "label", style: "margin-bottom:6px" }, "How it works"), h("p", { style: "font-size:17px" }, how)),
      h("div", { style: "width:240px" }, h("p", { class: "label", style: "margin-bottom:6px" }, "When"), h("p", { style: "font-size:17px" }, scheduleLabel(rule)))),
    h("div", { class: "group" }, h("div", { class: "gr" }, h("span", { class: "grow", style: "font-size:16px" }, rule.enabled ? "Rule is on" : "Rule is off", h("span", { class: "sub" }, v.locked ? "Strict Mode keeps it on until it ends." : "Turn it off to stop it without deleting it.")), enabledSwitch)),
    h("div", { class: "row", style: "gap:20px;margin-top:4px" },
      v.pausedUntil
        ? h("button", { class: "btn secondary grow", onclick: async () => { await send("resume", { ruleId: rule.id }); refresh(); } }, `End pause (back at ${timeOfDay(v.pausedUntil)})`)
        : h("button", { class: "btn secondary grow", disabled: v.locked || !rule.enabled, onclick: () => openPause(v) }, "Pause rule"),
      del)));
}

// ---------- New rule: pick a type ----------

function renderTypePicker() {
  const opts = Object.keys(RULE_TYPE_META).map((t) =>
    h("button", { type: "button", class: "opt", "aria-pressed": String(pickedType === t), onclick: () => { pickedType = t; renderTypePicker(); } },
      typeIcon(t),
      h("span", { style: "display:flex;flex-direction:column;gap:4px" },
        h("strong", { style: "font-size:19px" }, RULE_TYPE_META[t].label),
        h("span", { class: "muted" }, TYPE_COPY[t].blurb),
        h("span", { class: "small", style: `color:var(--${RULE_TYPE_META[t].accent})` }, TYPE_COPY[t].example))));
  view.replaceChildren(h("div", { class: "sheet-wrap" }, h("div", { class: "sheet" },
    h("a", { href: "#today", style: "font-size:16px" }, "Cancel"),
    h("h1", { style: "font-size:34px;line-height:40px;margin-top:18px" }, "What should unlock your sites?"),
    h("p", { class: "muted", style: "margin-top:8px;font-size:17px" }, "Pick one. You can add more rules later."),
    ...opts,
    h("a", { class: "btn block", href: `#new/${pickedType}`, style: "margin-top:22px;padding:17px" }, `Continue with ${RULE_TYPE_META[pickedType].label}`))));
}

// ---------- Rule editor ----------

function newDraft(type) {
  return {
    type, name: "", blockedDomains: [], earnDomains: [], rewardSecondsPerProductiveSecond: 2, requirements: [],
    activeDays: [1, 2, 3, 4, 5, 6, 7],
    timeWindows: [type === RuleType.ScheduledBlock ? { startMinute: 540, endMinute: 1020 } : { startMinute: 0, endMinute: 1440 }],
    requiresDailyCommitment: false, enabled: true,
  };
}

function renderEditor() {
  if (!draft) {
    if (route.name === "edit") {
      const v = findView(route.arg);
      if (!v || v.locked) { nav(v ? `#rule/${encodeURIComponent(v.rule.id)}` : "#today"); return; }
      draft = structuredClone(v.rule);
    } else {
      draft = newDraft(RULE_TYPE_META[route.arg] ? route.arg : RuleType.EarnRewardTime);
    }
  }
  const editing = route.name === "edit";
  const back = editing ? `#rule/${encodeURIComponent(draft.id)}` : "#new";
  const err = h("p", { class: "error hidden", role: "alert", style: "margin-top:18px" });

  const typeSelect = h("select", { "aria-label": "Rule type", style: "background:transparent;border:0;color:var(--accent);font-size:16px;text-align:right;cursor:pointer", onchange: (e) => { draft.type = e.target.value; renderEditor(); } },
    Object.keys(RULE_TYPE_META).map((t) => h("option", { value: t, selected: draft.type === t }, RULE_TYPE_META[t].label)));

  const parts = [
    h("div", { style: "display:grid;grid-template-columns:1fr auto 1fr;align-items:center;margin-bottom:22px" },
      h("a", { href: back, style: "font-size:16px" }, "Cancel"),
      h("h1", { style: "font-size:19px" }, editing ? "Edit rule" : "Set up your rule"),
      h("span")),
    h("div", { class: "group" },
      h("div", { class: "gr" }, h("input", { class: "bare", type: "text", maxlength: "60", placeholder: "Rule name (optional)", "aria-label": "Rule name", value: draft.name || "", oninput: (e) => (draft.name = e.target.value) })),
      h("div", { class: "gr" }, h("span", { class: "grow" }, "Type"), typeSelect)),
    h("p", { class: "hint" }, TYPE_COPY[draft.type].blurb),
  ];

  if (draft.type === RuleType.EarnRewardTime) {
    parts.push(
      h("p", { class: "section-label" }, "Time on these sites earns time"),
      siteList("earnDomains", EARN_PRESETS, "Add a site, like notion.com", draft.phoneApps?.earn),
      h("p", { class: "section-label" }, "Spend it on"),
      siteList("blockedDomains", BLOCK_PRESETS, "Add a site to lock", draft.phoneApps?.blocked),
      h("p", { class: "section-label" }, "Every 10 min earns"),
      h("div", { class: "group", style: "padding:8px" },
        h("div", { class: "segmented wide", role: "group", "aria-label": "Reward per 10 minutes" },
          ALLOWED_RATIOS.map((r) => h("button", { type: "button", "aria-pressed": String(draft.rewardSecondsPerProductiveSecond === r), onclick: () => { draft.rewardSecondsPerProductiveSecond = r; renderEditor(); } }, `${r} min`)))),
      h("p", { class: "hint" }, `In plain words: 10 min on your earn sites adds ${draft.rewardSecondsPerProductiveSecond} min to spend on the sites you lock.`));
  } else if (draft.type === RuleType.CompleteToUnlock) {
    parts.push(
      h("p", { class: "section-label" }, "Do these first each day"),
      requirementList(),
      h("p", { class: "section-label" }, "Then these open"),
      siteList("blockedDomains", BLOCK_PRESETS, "Add a site to lock", draft.phoneApps?.blocked),
      h("div", { class: "group", style: "margin-top:14px" }, h("div", { class: "gr" },
        h("span", { class: "grow" }, "Ask \"What will you get done today?\"", h("span", { class: "sub" }, "Sites stay locked until you write it each morning.")),
        h("label", { class: "switch" }, h("input", { type: "checkbox", "aria-label": "Daily commitment", checked: draft.requiresDailyCommitment, onchange: (e) => (draft.requiresDailyCommitment = e.target.checked) }), h("span")))));
  } else {
    parts.push(h("p", { class: "section-label" }, "Lock these sites"), siteList("blockedDomains", BLOCK_PRESETS, "Add a site to lock", draft.phoneApps?.blocked));
  }

  const w = draft.timeWindows[0];
  const allDay = w.startMinute === 0 && w.endMinute === 1440;
  const toTime = (m) => `${String(Math.floor(m / 60) % 24).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
  const fromTime = (val) => { const [hh, mm] = (val || "0:0").split(":").map(Number); return hh * 60 + mm; };
  parts.push(
    h("p", { class: "section-label" }, "When"),
    h("div", { class: "group" },
      h("div", { class: "gr", style: "gap:8px;flex-wrap:wrap" },
        DAY_LETTERS.map((l, i) => h("button", { type: "button", class: "day", "aria-label": DAY_NAMES[i], "aria-pressed": String(draft.activeDays.includes(i + 1)), onclick: () => {
          const d = i + 1;
          draft.activeDays = draft.activeDays.includes(d) ? draft.activeDays.filter((x) => x !== d) : [...draft.activeDays, d].sort();
          renderEditor();
        } }, l)),
        h("span", { class: "grow small muted", style: "text-align:right" }, scheduleLabel({ ...draft, activeDays: draft.activeDays.length ? draft.activeDays : [] , timeWindows: [{ startMinute: 0, endMinute: 1440 }] }).split(",")[0] || "No days")),
      h("div", { class: "gr" }, h("span", { class: "grow" }, "All day"),
        h("label", { class: "switch" }, h("input", { type: "checkbox", "aria-label": "All day", checked: allDay, onchange: (e) => { draft.timeWindows = [e.target.checked ? { startMinute: 0, endMinute: 1440 } : { startMinute: 540, endMinute: 1020 }]; renderEditor(); } }), h("span"))),
      allDay ? "" : h("div", { class: "gr" },
        h("label", { class: "grow row" }, "From", h("input", { type: "time", value: toTime(w.startMinute), onchange: (e) => (draft.timeWindows = [{ ...draft.timeWindows[0], startMinute: fromTime(e.target.value) }]) })),
        h("label", { class: "grow row", style: "justify-content:flex-end" }, "Until", h("input", { type: "time", value: toTime(w.endMinute % 1440), onchange: (e) => (draft.timeWindows = [{ ...draft.timeWindows[0], endMinute: fromTime(e.target.value) || 1440 }]) })))),
    err,
    h("button", { class: "btn block", style: "margin-top:26px;padding:17px;font-size:17px", onclick: async () => {
      if (draft.activeDays.length === 0) return showErr(err, "Pick at least one day.");
      const res = await send("saveRule", { rule: draft });
      if (!res?.ok) return showErr(err, res?.error || "Couldn't save the rule.");
      draft = null;
      nav(`#rule/${encodeURIComponent(res.rule.id)}`);
    } }, "Save rule"));

  const focusId = document.activeElement?.dataset?.focus;
  view.replaceChildren(h("div", { class: "sheet-wrap" }, h("div", { class: "sheet" }, ...parts)));
  if (focusId) document.querySelector(`[data-focus="${focusId}"]`)?.focus();
}

function showErr(el, msg) { el.textContent = msg; el.classList.remove("hidden"); }

function removeBtn(label, onclick) {
  return h("button", { type: "button", class: "x", "aria-label": `Remove ${label}`, html: ICON.close(16), onclick });
}

function addRow(field, presets, placeholder, onAdd) {
  const current = new Set(field ? draft[field] : draft.requirements.map((r) => r.domain));
  const input = h("input", { class: "bare", type: "text", placeholder, "aria-label": placeholder, "data-focus": `add-${field || "req"}`, autocomplete: "off" });
  const err = h("span", { class: "error small hidden", style: "width:100%;padding-left:34px" });
  const commit = () => {
    const raw = input.value.trim();
    if (!raw) return;
    const domain = normalizeDomain(raw);
    if (!domain) { err.textContent = `"${raw}" doesn't look like a website.`; err.classList.remove("hidden"); return; }
    onAdd(domain);
  };
  input.addEventListener("keydown", (e) => { if (e.key === "Enter" || e.key === ",") { e.preventDefault(); commit(); } });
  input.addEventListener("blur", () => { if (input.value.trim()) commit(); });
  const sugg = presets.filter((p) => !current.has(p)).slice(0, 4);
  return h("div", { class: "gr", style: "flex-wrap:wrap" },
    h("span", { style: "color:var(--accent);display:inline-flex", html: ICON.plus(20) }), input, err,
    sugg.length ? h("div", { class: "suggest" }, sugg.map((d) => h("button", { type: "button", class: "pill-choice sm", onclick: () => onAdd(d) }, `+ ${d}`))) : "");
}

function siteList(field, presets, placeholder, phoneApps) {
  return h("div", { class: "group" },
    draft[field].map((d) => h("div", { class: "gr site-row" }, favicon(d), h("span", { class: "grow" }, d),
      removeBtn(d, () => { draft[field] = draft[field].filter((x) => x !== d); renderEditor(); }))),
    (phoneApps || []).map((a) => h("div", { class: "gr" }, h("span", { class: "fav", style: "background:var(--surface-raised);color:var(--muted)", html: PHONE }), h("span", { class: "grow" }, a.name, h("span", { class: "sub" }, "Phone app, set on your phone")))),
    addRow(field, presets, placeholder, (d) => { if (!draft[field].includes(d)) draft[field] = [...draft[field], d]; renderEditor(); }));
}

function requirementList() {
  return h("div", { class: "group" },
    draft.requirements.map((r, i) => h("div", { class: "gr site-row" }, favicon(r.domain), h("span", { class: "grow" }, r.domain || r.name),
      isTodos(r) ? h("span", { class: "muted small" }, "Checked off on your phone") : h("input", { type: "number", class: "req-mins", min: "1", max: "600", "aria-label": `Minutes on ${r.domain || r.name}`, value: String(Math.round(r.requiredSeconds / 60)), oninput: (e) => (r.requiredSeconds = Math.max(1, Number(e.target.value) || 0) * 60) }),
      isTodos(r) ? "" : h("span", { class: "muted small" }, "min"),
      removeBtn(r.domain || r.name, () => { draft.requirements.splice(i, 1); renderEditor(); }))),
    addRow(null, EARN_PRESETS, "Add a site, like read.amazon.com", (d) => {
      if (!draft.requirements.some((r) => r.domain === d)) draft.requirements.push({ domain: d, requiredSeconds: 15 * 60 });
      renderEditor();
    }));
}

// ---------- Settings ----------

function renderSettings() {
  if (!settingsRoots) {
    settingsRoots = { pauses: h("div"), research: h("div"), strict: h("div"), sync: h("div"), commit: h("div") };
    const version = chrome.runtime.getManifest().version;
    view.replaceChildren(h("main", { class: "page" },
      h("h1", {}, "Settings"),
      h("p", { class: "section-label" }, "Pauses"), settingsRoots.pauses,
      h("p", { class: "section-label" }, NO_FEED_NAME), h("p", { class: "hint", style: "margin:-4px 4px 12px" }, NO_FEED_LINE), settingsRoots.research,
      h("p", { class: "section-label" }, "Strict Mode"), settingsRoots.strict,
      h("p", { class: "section-label" }, "Sync with your phone"), settingsRoots.sync,
      h("p", { class: "section-label" }, "Daily commitment"), settingsRoots.commit,
      h("p", { class: "small muted", style: "margin:24px 4px 0" }, `EarnIt for Chrome ${version}`)));
  }
  renderPauseSettings(settingsRoots.pauses);
  renderResearchSettings(settingsRoots.research);
  renderStrictCard(settingsRoots.strict, state, refresh);
  renderSyncCard(settingsRoots.sync, state, refresh);
  renderCommitSettings(settingsRoots.commit);
}

function renderPauseSettings(root) {
  const s = state.settings;
  const strictOn = state.strictProtecting;
  const left = state.pausesLeftToday;
  const save = async (patch) => {
    const res = await send("saveSettings", { settings: patch });
    if (!res?.ok) alertRow.replaceChildren(h("span", { class: "error" }, res?.error || "Couldn't save that."));
    refresh();
  };
  const alertRow = h("div");
  const seg = (choices, current, fmt, key, label) =>
    h("span", { class: "segmented", role: "group", "aria-label": label },
      choices.map((c) => h("button", { type: "button", "aria-pressed": String(current === c), onclick: () => save({ [key]: c }) }, fmt(c))));
  const rows = state.rules.map((v) => {
    const action = v.pausedUntil
      ? h("button", { class: "btn secondary small", onclick: async () => { await send("resume", { ruleId: v.rule.id }); refresh(); } }, "End pause now")
      : h("button", { class: "btn secondary small", disabled: v.locked || !v.rule.enabled || left === 0, onclick: () => openPause(v) }, "Pause…");
    const sub = v.pausedUntil ? h("span", { class: "sub", style: "color:var(--paused)" }, `Paused until ${timeOfDay(v.pausedUntil)}`)
      : v.locked ? h("span", { class: "sub" }, "Locked by Strict Mode")
      : !v.rule.enabled ? h("span", { class: "sub" }, "Rule is off") : "";
    return h("div", { class: "gr" }, typeIcon(v.rule.type, true), h("span", { class: "grow", style: "font-size:16px" }, ruleTitle(v.rule), sub), action);
  });
  root.replaceChildren(h("div", { class: "group" },
    h("div", { class: "gr", style: "flex-direction:column;align-items:flex-start;gap:4px" },
      h("strong", { style: "font-size:16px" }, "Pause a rule"),
      h("span", { class: "muted", style: "font-size:14px" }, strictOn ? (state.strictFromPhone ? "Strict Mode is on from your phone, so rules can't be paused until you turn it off there." : "Strict Mode is on, so rules can't be paused until it ends.") : "Opens that rule's sites for a while. You'll pick a reason and wait first, so it's a choice, not a reflex.")),
    ...(rows.length ? rows : [h("div", { class: "gr muted" }, "No rules yet.")]),
    h("div", { class: "gr" }, h("span", { class: "grow", style: "font-size:16px" }, "Wait before a pause starts"),
      seg(PAUSE_WAIT_CHOICES, s.pauseWaitSeconds, (c) => (c < 60 ? `${c} s` : "1 min"), "pauseWaitSeconds", "Wait before a pause")),
    h("div", { class: "gr" }, h("span", { class: "grow", style: "font-size:16px" }, "Pauses allowed per day",
      h("span", { class: "sub" }, s.pausesPerDay == null ? `${state.pausesUsedToday} used today` : `${state.pausesUsedToday} of ${s.pausesPerDay} used today`)),
      seg(PAUSES_PER_DAY_CHOICES, s.pausesPerDay, (c) => (c == null ? "No limit" : String(c)), "pausesPerDay", "Pauses per day")),
    alertRow.childElementCount ? h("div", { class: "gr" }, alertRow) : alertRow));
}

const RESEARCH_NOTES = {
  instagram: "Locked even when you've earned time: home feed, Reels, Explore, stories, messages and notifications. Single posts and videos stop after 5 in a row. To spend earned time, turn this off.",
  youtube: "Locked even when you've earned time: home feed, Shorts, subscriptions and notifications. Videos stop after 5 in a row, suggestions are hidden, and nothing plays next by itself. To spend earned time, turn this off.",
  linkedin: "Locked even when you've earned time: home feed, notifications, messages, My Network and jobs. Single posts stop after 5 in a row. To spend earned time, turn this off.",
};

function renderResearchSettings(root) {
  const strictOn = state.strictProtecting;
  root.replaceChildren(h("div", { class: "group" }, Object.entries(RESEARCH_SITES).map(([site, { name, domain, setting }]) => {
    const on = state.settings[setting];
    const note = !strictOn ? RESEARCH_NOTES[site]
      : on ? `${RESEARCH_NOTES[site]} Strict Mode is on, so once it's off it can't be turned back on until Strict Mode ends.`
      : "Strict Mode is on, so this can't be turned on until it ends.";
    return h("div", { class: "gr" }, favicon(domain), h("span", { class: "grow", style: "font-size:16px" }, name, h("span", { class: "sub" }, note)),
      h("label", { class: "switch" },
        h("input", { type: "checkbox", "aria-label": `${NO_FEED_NAME} on ${name}`, checked: on, disabled: strictOn && !on,
          onchange: async (e) => { await send("saveSettings", { settings: { [setting]: e.target.checked } }); refresh(); } }),
        h("span")));
  })));
}

function renderCommitSettings(root) {
  const asking = state.rules.filter((v) => v.rule.requiresDailyCommitment);
  root.replaceChildren(h("div", { class: "group" },
    h("div", { class: "gr" }, h("span", { class: "grow", style: "font-size:16px" }, "\"What will you get done today?\"",
      h("span", { class: "sub" }, asking.length
        ? `Asked each morning by ${asking.map((v) => ruleTitle(v.rule)).join(", ")}.`
        : "No rule asks for it yet. Turn it on in a Complete to Unlock rule."))),
    state.commitmentToday ? h("div", { class: "gr" }, h("span", { class: "grow" }, h("span", { class: "label" }, "Today"), h("span", { style: "display:block;margin-top:4px;font-size:16px" }, state.commitmentToday.text))) : ""));
}

// ---------- Pause dialog ----------

let pauseTimer = null;
function openPause(v) {
  const dialog = $("pause-dialog");
  const wait = state.settings.pauseWaitSeconds;
  const left = state.pausesLeftToday;
  const pick = { reason: null, length: "5m", remaining: wait };
  const ring = (n) => {
    const frac = wait ? n / wait : 0;
    return h("span", { "aria-hidden": "true", html: `<svg width="52" height="52" viewBox="0 0 52 52"><circle cx="26" cy="26" r="22" fill="none" stroke="#3a2e28" stroke-width="5"/><circle cx="26" cy="26" r="22" fill="none" stroke="#e8a79c" stroke-width="5" stroke-linecap="round" stroke-dasharray="138.2" stroke-dashoffset="${(138.2 * (1 - frac)).toFixed(1)}" transform="rotate(-90 26 26)"/><text x="26" y="31" text-anchor="middle" font-family="DM Sans" font-size="15" font-weight="700" fill="#f5ede4">${n}</text></svg>` });
  };
  const draw = () => {
    const lengthLabel = PAUSE_LENGTHS.find((l) => l.id === pick.length).label.toLowerCase();
    const ready = pick.remaining <= 0 && pick.reason;
    dialog.replaceChildren(h("div", { style: "display:flex;flex-direction:column;gap:22px" },
      h("div", { class: "row", style: "align-items:flex-start;gap:16px" },
        h("span", { class: "type-icon c-paused", style: "width:48px;height:48px;background:var(--surface)", html: ICON.pause(22) }),
        h("div", {},
          h("h2", { id: "pause-title", style: "font-size:26px;line-height:32px" }, `Pause ${ruleTitle(v.rule)}?`),
          h("p", { class: "muted", style: "margin-top:6px" }, `${effectiveBlockedDomains(v.rule).join(", ")} open without limits, then lock again. Your other rules keep running.`))),
      left === 0
        ? h("p", { class: "error" }, "You've used all your pauses for today. They reset at midnight.")
        : [
            h("div", { class: "stack" }, h("span", { class: "label" }, "Why do you need it?"),
              h("div", { class: "row", style: "flex-wrap:wrap;gap:8px" }, PAUSE_REASONS.map((r) => h("button", { type: "button", class: "pill-choice", "aria-pressed": String(pick.reason === r), onclick: () => { pick.reason = r; draw(); } }, r)))),
            h("div", { class: "stack" }, h("span", { class: "label" }, "For how long?"),
              h("div", { class: "row", style: "flex-wrap:wrap;gap:8px" }, PAUSE_LENGTHS.map((l) => h("button", { type: "button", class: "pill-choice", "aria-pressed": String(pick.length === l.id), onclick: () => { pick.length = l.id; draw(); } }, l.label)))),
            h("div", { class: "row", style: "gap:16px;background:var(--surface);border-radius:16px;padding:14px 18px" },
              ring(Math.max(0, pick.remaining)),
              h("p", { "aria-live": "polite" }, pick.remaining > 0 ? `Take a breath. Pause is available in ${pick.remaining} s.` : pick.reason ? "Okay. It's your call." : "Pick a reason to continue.",
                h("span", { class: "sub" }, left == null ? "No daily pause limit." : `${left} pause${left === 1 ? "" : "s"} left today.`))),
          ],
      h("p", { class: "error hidden", id: "pause-err", role: "alert" }),
      h("div", { class: "row" },
        h("button", { class: "btn grow", autofocus: true, onclick: () => dialog.close() }, "Keep it locked"),
        left === 0 ? "" : h("button", { class: "btn secondary grow", disabled: !ready, onclick: async () => {
          const res = await send("pause", { ruleId: v.rule.id, length: pick.length, reason: pick.reason });
          if (!res?.ok) { const e = $("pause-err"); e.textContent = res?.error || "Couldn't pause."; e.classList.remove("hidden"); return; }
          dialog.close();
        } }, pick.remaining > 0 ? `Pause for ${lengthLabel} (${pick.remaining} s)` : `Pause for ${lengthLabel}`))));
  };
  clearInterval(pauseTimer);
  draw();
  dialog.showModal();
  pauseTimer = setInterval(() => {
    pick.remaining -= 1;
    draw();
    if (pick.remaining <= 0) clearInterval(pauseTimer);
  }, 1000);
}

$("pause-dialog").addEventListener("close", () => {
  clearInterval(pauseTimer);
  if (route.name === "pause") history.replaceState(null, "", "#settings");
  refresh();
});

// ---------- Live refresh ----------

async function refresh() {
  state = await send("getState");
  updateSyncStatus(state?.sync);
  render();
}

window.addEventListener("hashchange", go);
go();
// Keep balances and countdowns live, except while editing or a dialog or delete confirm is open.
setInterval(() => {
  if (["new", "edit"].includes(route.name) || $("pause-dialog").open || $("strict-dialog").open || armedDelete) return;
  refresh();
}, 1000);
