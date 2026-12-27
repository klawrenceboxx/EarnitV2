import { send, h, logo, ICON, favicon, typeIcon, formatBalance, formatLong, ruleTitle, ruleStatus, popupLine, syncNotice, totalReward, blockedLabel, requirementTotals, RuleType } from "./common.js";
import { NO_FEED_NAME, NO_FEED_LINE } from "../core/research.js";
import { domainMatches, effectiveEarnDomains } from "../core/rules.js";

const $ = (id) => document.getElementById(id);
$("logo").append(logo(34));
$("settings").innerHTML = ICON.gear(18);
$("settings").addEventListener("click", () => openPage("settings"));

function openPage(hash) {
  chrome.tabs.create({ url: chrome.runtime.getURL(`src/ui/options.html#${hash}`) });
  window.close();
}

/** What the active tab is doing for each rule: earning, counting toward a requirement, or spending. */
function siteActivity(state, host, verdict) {
  const live = state.rules.filter((v) => v.rule.enabled && v.activeNow && !v.pausedUntil);
  const earning = live.find((v) => v.rule.type === RuleType.EarnRewardTime && effectiveEarnDomains(v.rule).some((d) => domainMatches(d, host)));
  if (earning) return { kind: "earning", view: earning };
  const counting = live.find((v) => v.rule.type === RuleType.CompleteToUnlock && v.rule.requirements.some((r) => r.domain && domainMatches(r.domain, host)));
  if (counting) return { kind: "counting", view: counting };
  if (verdict?.research) return { kind: "research" };
  if (verdict?.remainingSeconds != null) return { kind: "spending", seconds: verdict.remainingSeconds };
  if (verdict?.gated) return { kind: "open" };
  return { kind: "none" };
}

async function render() {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  const state = await send("getState");
  if (!state) return;

  // Sync problem banner: never let a sign-out go unnoticed.
  const notice = syncNotice(state.sync);
  $("sync-notice").replaceChildren(...(notice ? [
    h("a", { class: "card sync-notice", href: "#", onclick: (e) => { e.preventDefault(); openPage("settings"); } },
      h("span", { class: "sn-dot" }),
      h("span", { class: "grow" }, h("strong", {}, notice.title), h("span", { class: "small muted", style: "display:block;margin-top:2px" }, notice.text)),
      h("span", { class: "btn small" }, notice.title.includes("signed out") ? "Sign in" : "Fix"))] : []));

  // Reward Time card
  const balance = totalReward(state.rules);
  $("balance").replaceChildren(
    h("div", { class: "card" },
      h("p", { class: "label" }, "Reward time"),
      h("div", { class: "row", style: "align-items:baseline;gap:10px;margin-top:4px" },
        h("span", { class: "num", style: "font-size:46px;line-height:52px;font-weight:700" }, formatBalance(balance)),
        h("span", { class: "small muted" }, "ready to spend")),
      h("p", { class: "small muted", style: "margin-top:4px" }, state.strictProtecting ? (state.strictFromPhone ? "Strict Mode is on from your phone." : "Strict Mode is on.") : "Earned today. Unused time resets at midnight.")));

  // This site
  const site = $("site");
  site.replaceChildren();
  if (tab?.url?.startsWith("http")) {
    const host = new URL(tab.url).hostname.replace(/^www\./, "");
    const verdict = await send("check", { url: tab.url, tabId: tab.id });
    const act = siteActivity(state, host, verdict);
    const top = (chip) => h("div", { class: "row", style: "gap:10px" }, favicon(host), h("strong", { class: "grow", style: "font-size:14px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap" }, host), chip);
    if (act.kind === "earning") {
      const r = act.view.rule;
      site.append(h("div", { class: "card earning" },
        top(h("span", { class: "chip c-earn" }, h("span", { class: "dot" }), "Earning")),
        h("p", { class: "small muted", style: "margin-top:10px" }, "Every 10 min here adds ", h("strong", { style: "color:var(--earn)" }, `${r.rewardSecondsPerProductiveSecond} min`), ` to ${blockedLabel(r)}. ${formatLong(act.view.snapshot.productiveCreditedSeconds)} here today.`)));
    } else if (act.kind === "counting") {
      const t = requirementTotals(act.view);
      const pct = t.need ? Math.round((t.got / t.need) * 100) : 0;
      site.append(h("div", { class: "card", style: "border-color:#34485a" },
        top(h("span", { class: "chip c-complete" }, h("span", { class: "dot" }), "Counting")),
        h("div", { class: "bar c-complete", style: "margin-top:12px" }, h("span", { style: `width:${pct}%` })),
        h("p", { class: "small muted", style: "margin-top:8px" }, `${Math.floor(t.got / 60)} of ${Math.round(t.need / 60)} min done for ${ruleTitle(act.view.rule)}`)));
    } else if (act.kind === "spending") {
      site.append(h("div", { class: "card spending" },
        top(h("span", { class: "chip c-paused" }, h("span", { class: "dot" }), "Spending")),
        h("p", { class: "small muted", style: "margin-top:10px" }, h("strong", { class: "num", style: "color:var(--text)" }, `${formatLong(act.seconds)}`), " of Reward Time left here.")));
    } else if (act.kind === "research") {
      site.append(h("div", { class: "card" },
        top(h("span", { class: "chip" }, NO_FEED_NAME)),
        h("p", { class: "small muted", style: "margin-top:10px" }, NO_FEED_LINE)));
    } else {
      site.append(h("div", { class: "card" }, top(h("span", { class: "small muted" }, act.kind === "open" ? "Open right now" : "Not in any rule"))));
    }
  }

  // Rules
  const rules = $("rules");
  if (state.rules.length === 0) {
    rules.replaceChildren(h("div", { class: "card stack" },
      h("h3", {}, "No rules yet"),
      h("p", { class: "small muted" }, "Pick the sites that eat your day, and what you have to do to earn them."),
      h("button", { class: "btn block", onclick: () => openPage("new") }, "Create your first rule")));
  } else {
    rules.replaceChildren(
      h("div", { class: "row between", style: "padding:2px 4px 6px" }, h("strong", { style: "font-size:15px" }, "Your rules"), h("a", { href: "#", class: "small", style: "font-weight:600", onclick: (e) => { e.preventDefault(); openPage("today"); } }, "See all")),
      ...state.rules.slice(0, 4).map((v) => {
        const st = ruleStatus(v);
        return h("a", { class: "rrow", href: "#", onclick: (e) => { e.preventDefault(); openPage(`rule/${v.rule.id}`); } },
          typeIcon(v.rule.type, true),
          h("span", { class: "grow" }, h("span", { class: "t" }, ruleTitle(v.rule)), h("span", { class: "s" }, popupLine(v))),
          h("span", { style: "color:var(--muted);display:inline-flex", html: ICON.chevron(16) }));
      }));
  }

  // Today's commitment
  $("commitment").replaceChildren(
    state.commitmentToday
      ? h("div", { style: "border-top:1px solid var(--border);padding-top:12px" }, h("p", { class: "label" }, "Today you said you'd"), h("p", { style: "margin-top:4px;font-size:14px" }, state.commitmentToday.text))
      : "");
}

render();
setInterval(render, 2000);
