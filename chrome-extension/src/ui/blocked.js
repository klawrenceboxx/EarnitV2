import { send, h, formatDuration, ratioLabel, requirementBars, siteLink, typeIcon, typeBadge, ruleTitle, scheduleLabel } from "./common.js";

const params = new URLSearchParams(location.search);
const target = params.get("url") || "";
let host = "";
try { host = new URL(target).hostname.replace(/^www\./, ""); } catch { /* bad url */ }

const $ = (id) => document.getElementById(id);
const PAUSE_COUNTDOWN = 10; // seconds of friction before a pause, same as Android
const PAUSE_MINUTES = 5;
let countdownTimer = null;

async function render() {
  const info = await send("blockInfo", { url: target });
  const content = $("content");
  const actions = $("actions");
  content.replaceChildren();
  actions.replaceChildren();

  if (!info || info.allowed) {
    $("title").textContent = "You're good to go";
    $("subtitle").textContent = host ? `${host} is open again.` : "";
    actions.append(h("a", { class: "btn block", href: target }, `Continue to ${host || "site"}`));
    return;
  }

  const primary = info.rules.find((v) => v.rule.id === info.primaryRuleId) || info.rules[0];
  const { rule, snapshot } = primary;

  switch (info.reason) {
    case "OutOfRewardTime":
      $("title").textContent = "Earn it first";
      $("subtitle").textContent = `${host} needs reward time. Spend time on a productive site to earn it.`;
      content.append(
        h("div", { class: "card stack" },
          h("div", { class: "row" }, typeIcon(rule.type), h("div", { class: "grow" }, h("h3", {}, ruleTitle(rule)), h("p", { class: "muted small" }, `Every 10 min of focus earns ${rule.rewardSecondsPerProductiveSecond} min here (${ratioLabel(rule)})`)), typeBadge(rule.type)),
          h("div", { class: "row between" },
            h("div", {}, h("div", { class: "muted small" }, "Earned today"), h("div", { class: "big-number" }, formatDuration(snapshot.rewardIssuedSeconds))),
            h("div", { style: "text-align:right" }, h("div", { class: "muted small" }, "Focus time today"), h("div", { class: "big-number" }, formatDuration(snapshot.productiveCreditedSeconds)))
          ),
          h("p", { class: "small muted" }, "Earn on:"),
          h("div", { class: "chips" }, (primary.effectiveEarnDomains || rule.earnDomains).map(siteLink)),
          (rule.phoneApps?.earn || []).length
            ? h("p", { class: "small muted" }, `Time earned on your phone (${rule.phoneApps.earn.map((a) => a.name).join(", ")}) counts here too.`)
            : ""
        )
      );
      break;
    case "CompleteToUnlockIncomplete":
      $("title").textContent = "Finish first, then scroll";
      $("subtitle").textContent = `${host} unlocks for the rest of today once these are done.`;
      content.append(
        h("div", { class: "card stack" },
          h("div", { class: "row" }, typeIcon(rule.type), h("div", { class: "grow" }, h("h3", {}, ruleTitle(rule))), typeBadge(rule.type)),
          ...requirementBars(primary),
          h("div", { class: "chips" }, rule.requirements.filter((r) => r.domain).map((r) => siteLink(r.domain)))
        )
      );
      break;
    case "ScheduledBlockActive":
      $("title").textContent = "Blocked right now";
      $("subtitle").textContent = `${host} is blocked on this schedule. It opens again when the window ends.`;
      content.append(
        h("div", { class: "card row" }, typeIcon(rule.type), h("div", { class: "grow" }, h("h3", {}, ruleTitle(rule)), h("p", { class: "muted small" }, scheduleLabel(rule))), typeBadge(rule.type))
      );
      break;
    case "DailyCommitmentMissing": {
      $("title").textContent = "What will you get done today?";
      $("subtitle").textContent = "Write today's commitment before anything unlocks. You'll review it tonight.";
      const input = h("textarea", { placeholder: "e.g. Finish the pitch deck and send it to Sam", maxlength: "280" });
      const err = h("p", { class: "error hidden" });
      const save = h("button", { class: "btn block", onclick: async () => {
        const res = await send("setCommitment", { text: input.value });
        if (!res?.ok) { err.textContent = res?.error || "Couldn't save that."; err.classList.remove("hidden"); return; }
        render();
      } }, "Commit for today");
      content.append(h("div", { class: "card stack" }, input, err, save));
      break;
    }
  }

  if (info.strictProtecting) {
    actions.append(h("p", { class: "small muted", style: "text-align:center" }, "Strict Mode is on, so pausing is off until it ends."));
  } else {
    actions.append(pauseControl(rule));
  }
  actions.append(h("button", { class: "btn quiet block", onclick: closeTab }, "Close this tab"));
}

async function closeTab() {
  const tab = await chrome.tabs.getCurrent();
  if (tab?.id != null) chrome.tabs.remove(tab.id);
}

function pauseControl(rule) {
  const wrap = h("div", { class: "stack" });
  const btn = h("button", { class: "btn secondary block" }, `Pause for ${PAUSE_MINUTES} minutes`);
  btn.addEventListener("click", () => {
    let left = PAUSE_COUNTDOWN;
    btn.disabled = true;
    const cancel = h("button", { class: "btn quiet block" }, "Cancel");
    const label = h("p", { class: "muted small countdown", style: "text-align:center" });
    const tick = () => { label.textContent = `Pausing in ${left} second${left === 1 ? "" : "s"}… Still want it?`; btn.textContent = `Pausing in ${left}…`; };
    tick();
    wrap.append(label, cancel);
    countdownTimer = setInterval(async () => {
      left -= 1;
      if (left > 0) return tick();
      clearInterval(countdownTimer);
      await send("pause", { ruleId: rule.id, minutes: PAUSE_MINUTES });
      location.replace(target);
    }, 1000);
    cancel.addEventListener("click", () => {
      clearInterval(countdownTimer);
      btn.disabled = false;
      btn.textContent = `Pause for ${PAUSE_MINUTES} minutes`;
      label.remove();
      cancel.remove();
    });
  });
  wrap.append(btn);
  return wrap;
}

// Time earned in another tab can unlock this one; re-render when the ledger changes.
// Only re-render when this site actually opens up, so typing isn't interrupted.
// remoteLedger is time earned and Complete-to-Unlock progress made on the phone.
chrome.storage.onChanged.addListener(async (changes, area) => {
  if (area !== "local" || countdownTimer) return;
  if (!(changes.ledger || changes.rules || changes.pauses || changes.commitments || changes.remoteLedger)) return;
  const info = await send("blockInfo", { url: target });
  if (info?.allowed || changes.rules) render();
});

// Progress made on the phone should open this page without waiting for the next background
// sync, so pull it now and every 30 seconds while the page is on screen.
const REMOTE_REFRESH_MS = 30_000;
function refreshFromPhone() {
  if (document.visibilityState === "visible") send("syncNow").catch(() => {});
}
document.addEventListener("visibilitychange", refreshFromPhone);
setInterval(refreshFromPhone, REMOTE_REFRESH_MS);

render();
refreshFromPhone();
