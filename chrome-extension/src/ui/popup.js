import { send, h, typeIcon, ruleStatus, ruleTitle, formatDuration, requirementBars, RuleType } from "./common.js";

document.getElementById("manage").addEventListener("click", () => chrome.runtime.openOptionsPage());

async function render() {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  const state = await send("getState");
  const siteBox = document.getElementById("site");
  const list = document.getElementById("rules");
  siteBox.replaceChildren();
  list.replaceChildren();

  if (tab?.url?.startsWith("http")) {
    const verdict = await send("check", { url: tab.url });
    const host = new URL(tab.url).hostname.replace(/^www\./, "");
    const earning = state.rules.some((v) => v.rule.enabled && v.activeNow && !v.pausedUntil &&
      ((v.rule.type === RuleType.EarnRewardTime && v.effectiveEarnDomains.some((d) => host === d || host.endsWith("." + d))) ||
       (v.rule.type === RuleType.CompleteToUnlock && v.rule.requirements.some((r) => r.domain && (host === r.domain || host.endsWith("." + r.domain))))));
    let line;
    if (earning) line = h("span", { class: "badge type-earn" }, "Earning while you're here");
    else if (verdict?.remainingSeconds != null) line = h("span", { class: "badge type-warn" }, `Spending · ${formatDuration(verdict.remainingSeconds)} left`);
    else if (verdict?.gated) line = h("span", { class: "badge type-warn" }, "Open (not gated right now)");
    else line = h("span", { class: "muted small" }, "Not part of any rule");
    siteBox.append(h("div", { class: "card row between" }, h("strong", { class: "grow" }, host), line));
  }

  if (state.strictProtecting) {
    siteBox.append(h("p", { class: "small", style: "margin-top:10px" }, h("span", { class: "badge" }, "Strict Mode on")));
  }

  if (state.rules.length === 0) {
    list.append(
      h("div", { class: "card stack" },
        h("h3", {}, "No rules yet"),
        h("p", { class: "muted small" }, "Pick the sites that eat your day, and what you have to do to earn them."),
        h("button", { class: "btn block", onclick: () => chrome.runtime.openOptionsPage() }, "Create your first rule"))
    );
    return;
  }

  for (const view of state.rules) {
    const st = ruleStatus(view);
    const card = h("div", { class: `card rule stack status-${st.tone}` },
      h("div", { class: "row" }, typeIcon(view.rule.type),
        h("div", { class: "grow" }, h("h3", {}, ruleTitle(view.rule)), h("p", { class: "small muted" }, st.text)))
    );
    if (view.rule.type === RuleType.CompleteToUnlock && view.rule.enabled && view.activeNow) card.append(...requirementBars(view));
    list.append(card);
  }
  if (state.sync?.email) {
    const at = state.sync.lastSyncAt ? new Date(state.sync.lastSyncAt).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" }) : "not yet";
    list.append(h("p", { class: "small muted" }, `Synced with your phone · last ${at}`));
  }
  if (state.commitmentToday) {
    list.append(h("div", { class: "card stack" }, h("p", { class: "small muted" }, "Today's commitment"), h("p", {}, state.commitmentToday.text)));
  }
}

render();
setInterval(render, 2000);
