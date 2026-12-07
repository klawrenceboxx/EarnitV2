import { send, h, typeIcon, typeBadge, ruleStatus, ruleTitle, scheduleLabel, ratioLabel, requirementLabel, RULE_TYPE_META, RuleType } from "./common.js";
import { ALLOWED_RATIOS } from "../core/rules.js";
import { renderStrictCard } from "./strict-ui.js";
import { renderSyncCard } from "./sync-ui.js";

const $ = (id) => document.getElementById(id);
const DAY_NAMES = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const BLOCK_PRESETS = ["instagram.com", "tiktok.com", "youtube.com", "x.com", "reddit.com", "facebook.com", "netflix.com"];
const EARN_PRESETS = ["duolingo.com", "notion.so", "docs.google.com", "github.com", "leetcode.com", "khanacademy.org"];
const TYPE_BLURB = {
  EarnRewardTime: "Focus time on good sites earns minutes on blocked ones.",
  CompleteToUnlock: "Spend set time on good sites, then blocked ones open for the day.",
  ScheduledBlock: "Hard block during set hours. Nothing to earn.",
};

let draft = null;

if (new URLSearchParams(location.search).has("welcome")) $("welcome").classList.remove("hidden");
$("new").addEventListener("click", () => openEditor());
$("cancel").addEventListener("click", () => $("editor").close());
$("add-req").addEventListener("click", () => { draft.requirements.push({ domain: "", requiredSeconds: 15 * 60 }); renderReqs(); });
$("allday").addEventListener("change", () => $("window").classList.toggle("hidden", $("allday").checked));
$("form").addEventListener("submit", save);

async function renderList() {
  const state = await send("getState");
  renderStrictCard($("strict"), state, renderList);
  renderSyncCard($("sync"), state, renderList);
  const list = $("list");
  list.replaceChildren();
  if (state.rules.length === 0) {
    list.append(h("div", { class: "card stack" }, h("h3", {}, "No rules yet"), h("p", { class: "muted" }, "Start with one: block your biggest time sink and pick what earns it back."),
      h("button", { class: "btn", onclick: () => openEditor() }, "Create a rule")));
  }
  for (const view of state.rules) {
    const { rule } = view;
    const st = ruleStatus(view);
    const toggle = h("input", { type: "checkbox", checked: rule.enabled, disabled: view.locked, onchange: (e) => send("setEnabled", { id: rule.id, enabled: e.target.checked }).then(renderList) });
    let detail;
    const phoneEarn = rule.phoneApps?.earn || [];
    if (rule.type === RuleType.EarnRewardTime) detail = `Earn on ${[...view.effectiveEarnDomains, ...phoneEarn.map((a) => `${a.name} app (phone)`)].join(", ")} · ${ratioLabel(rule)}`;
    else if (rule.type === RuleType.CompleteToUnlock) detail = rule.requirements.map((r) => `${Math.round(r.requiredSeconds / 60)} min on ${requirementLabel(r)}`).join(", ") + (rule.requiresDailyCommitment ? " · daily commitment" : "");
    else detail = "Hard block";
    list.append(
      h("div", { class: `card stack status-${st.tone}` },
        h("div", { class: "row" }, typeIcon(rule.type), h("div", { class: "grow" }, h("h3", {}, ruleTitle(rule)), h("p", { class: "small muted" }, st.text)), h("label", { class: "switch", title: "On/off" }, toggle, h("span"))),
        h("p", { class: "small" }, h("span", { class: "muted" }, "Blocks: "), view.effectiveBlockedDomains.join(", ") || "nothing in Chrome"),
        (rule.phoneApps?.blocked || []).length
          ? h("p", { class: "small muted" }, `On your phone: ${rule.phoneApps.blocked.map((a) => a.name).join(", ")}`)
          : "",
        h("p", { class: "small" }, h("span", { class: "muted" }, detail)),
        h("p", { class: "small muted" }, scheduleLabel(rule)),
        h("div", { class: "row" }, typeBadge(rule.type), h("span", { class: "grow" }),
          view.pausedUntil ? h("button", { class: "btn quiet small", onclick: () => send("resume", { ruleId: rule.id }).then(renderList) }, "End pause") : "",
          view.locked
            ? h("span", { class: "badge", title: "Strict Mode is on" }, "Locked by Strict Mode")
            : [
                h("button", { class: "btn secondary small", onclick: () => openEditor(rule) }, "Edit"),
                h("button", { class: "btn danger small", onclick: (e) => confirmDelete(rule, e.currentTarget) }, "Delete"),
              ])
      )
    );
  }
  $("footer").textContent = state.blockedAttemptsToday ? `EarnIt stopped ${state.blockedAttemptsToday} visit${state.blockedAttemptsToday === 1 ? "" : "s"} today.` : "";
}

const armedDeletes = new Set();
async function confirmDelete(rule, button) {
  // In-page confirm instead of a browser dialog: a second click within 4 s deletes.
  if (armedDeletes.has(rule.id)) {
    armedDeletes.delete(rule.id);
    await send("deleteRule", { id: rule.id });
    return renderList();
  }
  armedDeletes.add(rule.id);
  button.textContent = "Click again to delete";
  setTimeout(() => { armedDeletes.delete(rule.id); button.textContent = "Delete"; }, 4000);
}

function openEditor(rule) {
  draft = rule
    ? structuredClone(rule)
    : { type: RuleType.EarnRewardTime, name: "", blockedDomains: [], earnDomains: [], phoneApps: { earn: [], blocked: [] }, rewardSecondsPerProductiveSecond: 2, requirements: [{ domain: "", requiredSeconds: 15 * 60 }], activeDays: [1, 2, 3, 4, 5, 6, 7], timeWindows: [{ startMinute: 0, endMinute: 1440 }], requiresDailyCommitment: false, enabled: true };
  if (draft.requirements.length === 0) draft.requirements.push({ domain: "", requiredSeconds: 15 * 60 });
  $("editor-title").textContent = rule ? "Edit rule" : "New rule";
  $("name").value = draft.name || "";
  $("blocked").value = draft.blockedDomains.join(", ");
  $("earn").value = draft.earnDomains.join(", ");
  $("commit").checked = draft.requiresDailyCommitment;
  const phone = draft.phoneApps || { earn: [], blocked: [] };
  $("phone-blocked").textContent = phone.blocked.length ? `Also blocked on your phone: ${phone.blocked.map((a) => a.name).join(", ")}. Edit those in the phone app.` : "";
  $("phone-blocked").classList.toggle("hidden", !phone.blocked.length);
  $("phone-earn").textContent = phone.earn.length ? `Also earns on your phone: ${phone.earn.map((a) => a.name).join(", ")}.` : "";
  $("phone-earn").classList.toggle("hidden", !phone.earn.length);
  const w = draft.timeWindows[0];
  const allDay = w.startMinute === 0 && w.endMinute === 1440;
  $("allday").checked = allDay;
  $("window").classList.toggle("hidden", allDay);
  if (!allDay) { $("start").value = toTime(w.startMinute); $("end").value = toTime(w.endMinute); }
  $("error").classList.add("hidden");
  renderTypes(); renderRatios(); renderDays(); renderReqs(); renderPresets();
  $("editor").showModal();
}

function renderTypes() {
  $("types").replaceChildren(...Object.keys(RULE_TYPE_META).map((t) =>
    h("button", { type: "button", class: `option type-${RULE_TYPE_META[t].accent}`, "aria-pressed": String(draft.type === t), onclick: () => { draft.type = t; renderTypes(); } },
      h("div", { class: "row" }, typeIcon(t)), h("strong", { style: "display:block;margin-top:8px" }, RULE_TYPE_META[t].label), h("small", {}, TYPE_BLURB[t]))));
  $("earn-section").classList.toggle("hidden", draft.type !== RuleType.EarnRewardTime);
  $("complete-section").classList.toggle("hidden", draft.type !== RuleType.CompleteToUnlock);
}

function renderRatios() {
  $("ratios").replaceChildren(...ALLOWED_RATIOS.map((r) =>
    h("button", { type: "button", class: "chip", "aria-pressed": String(draft.rewardSecondsPerProductiveSecond === r), onclick: () => { draft.rewardSecondsPerProductiveSecond = r; renderRatios(); } }, `${r} min`)));
}

function renderDays() {
  $("days").replaceChildren(...DAY_NAMES.map((name, i) => {
    const d = i + 1;
    return h("button", { type: "button", class: "chip", "aria-pressed": String(draft.activeDays.includes(d)), onclick: () => {
      draft.activeDays = draft.activeDays.includes(d) ? draft.activeDays.filter((x) => x !== d) : [...draft.activeDays, d].sort();
      renderDays();
    } }, name);
  }));
}

function renderReqs() {
  $("reqs").replaceChildren(...draft.requirements.map((r, i) => {
    // A requirement from the phone (an app) keeps its id; only its minutes can change here.
    const fromPhone = r.id && !r.id.startsWith("web:");
    const domain = fromPhone
      ? h("span", { class: "small" }, requirementLabel(r))
      : h("input", { type: "text", placeholder: "duolingo.com", value: r.domain || "", oninput: (e) => { r.domain = e.target.value; r.id = null; } });
    const mins = h("input", { type: "number", min: "1", max: "600", value: String(Math.round(r.requiredSeconds / 60)), oninput: (e) => (r.requiredSeconds = Math.max(1, Number(e.target.value) || 0) * 60), title: "minutes" });
    const remove = h("button", { type: "button", class: "btn quiet small", onclick: () => { draft.requirements.splice(i, 1); renderReqs(); } }, "Remove");
    return h("div", { class: "req-row" }, domain, h("div", { class: "row" }, mins, h("span", { class: "muted small" }, "min")), remove);
  }));
}

function renderPresets() {
  const add = (field, domain) => {
    const list = splitDomains($(field).value);
    if (!list.includes(domain)) list.push(domain);
    $(field).value = list.join(", ");
  };
  $("blocked-presets").replaceChildren(...BLOCK_PRESETS.map((d) => h("button", { type: "button", class: "chip", onclick: () => add("blocked", d) }, `+ ${d}`)));
  $("earn-presets").replaceChildren(...EARN_PRESETS.map((d) => h("button", { type: "button", class: "chip", onclick: () => add("earn", d) }, `+ ${d}`)));
}

async function save(e) {
  e.preventDefault();
  draft.name = $("name").value.trim();
  draft.blockedDomains = splitDomains($("blocked").value);
  draft.earnDomains = splitDomains($("earn").value);
  draft.requiresDailyCommitment = $("commit").checked;
  draft.timeWindows = $("allday").checked ? [{ startMinute: 0, endMinute: 1440 }] : [{ startMinute: fromTime($("start").value), endMinute: fromTime($("end").value) || 1440 }];
  if (draft.activeDays.length === 0) return showError("Pick at least one day.");
  const res = await send("saveRule", { rule: draft });
  if (!res?.ok) return showError(res?.error || "Couldn't save the rule.");
  $("editor").close();
  $("welcome").classList.add("hidden");
  renderList();
}

function showError(msg) { $("error").textContent = msg; $("error").classList.remove("hidden"); }
function splitDomains(text) { return text.split(/[\s,]+/).map((s) => s.trim()).filter(Boolean); }
function toTime(m) { return `${String(Math.floor(m / 60) % 24).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`; }
function fromTime(v) { const [hh, mm] = (v || "0:0").split(":").map(Number); return hh * 60 + mm; }

renderList();
// Refresh each second so Strict Mode countdowns tick; skip while a dialog or delete confirm is open.
setInterval(() => {
  if (!$("editor").open && !$("strict-dialog").open && armedDeletes.size === 0) renderList();
}, 1000);
