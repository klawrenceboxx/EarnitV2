import { send, h, logo, ICON, favicon, formatLong, formatMinute, ruleTitle, scheduleLabel, requirementTotals, requirementLeft, isTodos } from "./common.js";
import { searchUrl, profileUrl, ownProfileUrl, composeUrl, singleVideoUrl, NO_FEED_NAME, NO_FEED_LINE, RESEARCH_SITES, VIDEOS_IN_A_ROW } from "../core/research.js";

const params = new URLSearchParams(location.search);
const target = params.get("url") || "";
const posted = Object.hasOwn(RESEARCH_SITES, params.get("posted") ?? "") ? params.get("posted") : null; // the site a post just went to
let host = "";
try { host = new URL(target).hostname.replace(/^www\./, ""); } catch { /* bad url */ }

const $ = (id) => document.getElementById(id);
$("logo").append(logo(120));
let typing = false; // don't redraw while the commitment box is in use

const goRow = (domain) =>
  h("a", { class: "go", href: `https://${domain}` }, favicon(domain), h("span", { class: "grow" }, domain), h("span", { style: "color:var(--accent);display:inline-flex", html: ICON.external(18) }));

function commitmentCard(info) {
  if (!info.commitmentToday) return "";
  return h("section", { class: "card" },
    h("p", { class: "label" }, "What will you get done today?"),
    h("p", { style: "margin-top:6px;font-size:19px;line-height:26px;font-weight:600" }, info.commitmentToday.text));
}

const lockedPlace = ({ site, place }) => {
  const { name } = RESEARCH_SITES[site];
  return { home: `Your ${name} feed is locked`, reels: `${name} Reels is locked`, shorts: `${name} Shorts is locked`, explore: `${name} Explore is locked`, notifications: `${name} notifications are locked` }[place]
    || `This part of ${name} is locked`;
};

/** No-feed mode: look someone up or write a post from here, without passing through the feed. */
function lookupCard({ site, pastLimit, from }) {
  const alone = singleVideoUrl(target);
  const { name, who } = RESEARCH_SITES[site];
  const own = ownProfileUrl(site); // LinkedIn, where people are found by name, not by @handle
  const input = h("input", { type: "text", "aria-label": `Search ${name}`, placeholder: own ? "A person or a topic" : "A topic, or @someone", autocomplete: "off", style: "width:100%" });
  const err = h("p", { class: "error hidden", role: "alert" });
  const open = (url, problem) => {
    if (url) { location.href = url; return; }
    err.textContent = problem;
    err.classList.remove("hidden");
  };
  const search = () => open(searchUrl(site, input.value), "Type what you're looking for.");
  const profile = () => open(profileUrl(site, input.value), `Type a ${who} name, like @duolingo.`);
  input.addEventListener("focus", () => (typing = true));
  input.addEventListener("blur", () => (typing = false));
  return h("form", { class: "card", style: "display:flex;flex-direction:column;gap:12px", onsubmit: (e) => {
    e.preventDefault();
    if (!own && input.value.trim().startsWith("@")) profile(); else search();
  } },
    h("p", { class: "label" }, "Looking something up?"),
    input,
    h("div", { class: "row" },
      h("button", { type: "submit", class: "btn secondary small" }, "Search"),
      own ? h("a", { class: "btn secondary small", href: own }, "My profile") : h("button", { type: "button", class: "btn secondary small", onclick: profile }, `Open ${who}`),
      alone && !pastLimit ? h("a", { class: "btn secondary small", href: alone }, `Watch only this ${site === "youtube" ? "Short" : "reel"}`) : "",
      pastLimit && from ? h("a", { class: "btn secondary small", href: from }, "Back to where you were") : ""),
    err);
}

function composeCard({ site }) {
  return h("section", { class: "card row between" },
    h("div", { class: "grow" },
      h("p", { class: "label" }, "Here to post?"),
      site === "instagram" ? h("p", { class: "small muted", style: "margin-top:6px" }, "On the next page, choose Create in the menu.") : ""),
    h("a", { class: "btn secondary small", href: composeUrl(site) }, site === "youtube" ? "Upload a video" : "Write a post"));
}

/** After publishing in No-feed mode, in place of the feed. */
function renderPosted(site) {
  const { name } = RESEARCH_SITES[site];
  document.title = "Posted · EarnIt";
  $("eyebrow").textContent = name;
  $("title").textContent = "Posted";
  $("subtitle").textContent = "The feed stays locked.";
  const own = ownProfileUrl(site);
  $("actions").append(
    h("button", { class: "btn block", onclick: closeTab }, "Close this tab"),
    own ? h("a", { class: "btn secondary block", href: `${own}recent-activity/all/` }, "See my posts") : "",
    h("a", { class: "btn secondary block", href: composeUrl(site) }, "Write another"));
}

/** No-feed mode, not the rules, is what locks this page. Earned time can be used by switching it off. */
function renderResearchLock({ lookup, strictProtecting }) {
  const { site, pastLimit, earned, earnedSeconds } = lookup;
  const { name, who, items } = RESEARCH_SITES[site];
  $("eyebrow").textContent = pastLimit ? `That's ${VIDEOS_IN_A_ROW} ${items} in a row` : lockedPlace(lookup);
  $("title").textContent = pastLimit ? "Pick the next one" : NO_FEED_NAME;
  $("subtitle").textContent = pastLimit
    ? `${NO_FEED_NAME} stops here so one doesn't roll into the next. Go back to a ${who} or search and choose what to open.`
    : params.has("missing") ? `${name} didn't open its post window. Open your ${who} and start the post there.`
    : NO_FEED_LINE;
  const settings = h("a", { href: chrome.runtime.getURL("src/ui/options.html#settings"), style: "color:var(--muted);text-decoration:underline" }, "Settings");
  const why = earnedSeconds != null ? `You have ${formatLong(earnedSeconds)} of Reward Time. To spend it here, turn off ${NO_FEED_NAME} in `
    : earned ? `You've unlocked ${name} for today. To scroll it, turn off ${NO_FEED_NAME} in `
    : `Want to earn time to scroll instead? Turn off ${NO_FEED_NAME} in `;
  return h("p", { class: "small muted", style: "text-align:center" }, why, settings, ".",
    strictProtecting ? " Strict Mode is on, so you can't turn it back on until Strict Mode ends." : "");
}

function windowEnd(rule) {
  const now = new Date();
  const m = now.getHours() * 60 + now.getMinutes();
  const w = rule.timeWindows.find((x) => (x.startMinute < x.endMinute ? m >= x.startMinute && m < x.endMinute : m >= x.startMinute || m < x.endMinute));
  return w && !(w.startMinute === 0 && w.endMinute === 1440) ? formatMinute(w.endMinute) : null;
}

async function render() {
  const info = await send("blockInfo", { url: target });
  const content = $("content");
  const actions = $("actions");
  content.replaceChildren();
  actions.replaceChildren();

  if (!info || info.allowed) {
    $("eyebrow").textContent = host ? `${host} is open` : "";
    $("title").textContent = "You're good to go";
    $("subtitle").textContent = info?.research ? `${NO_FEED_NAME} keeps this page open. The feed stays locked.` : "You earned it. Enjoy, then get back to it.";
    actions.append(h("a", { class: "btn block", href: target }, `Continue to ${host || "the site"}`));
    return;
  }

  if (info.lookup) {
    const note = renderResearchLock(info);
    content.append(lookupCard(info.lookup), info.lookup.pastLimit ? "" : composeCard(info.lookup), commitmentCard(info));
    actions.append(h("button", { class: "btn secondary block", onclick: closeTab }, "Close this tab"), note);
    return;
  }

  const primary = info.rules.find((v) => v.rule.id === info.primaryRuleId) || info.rules[0];
  const { rule, snapshot } = primary;
  $("eyebrow").textContent = `${host} is locked`;

  switch (info.reason) {
    case "OutOfRewardTime": {
      const earn = primary.effectiveEarnDomains || rule.earnDomains;
      $("title").textContent = "Earn it first";
      $("subtitle").textContent = snapshot.rewardIssuedSeconds > 0
        ? `You've used your Reward Time. 10 min on an earn site adds ${rule.rewardSecondsPerProductiveSecond} min here.`
        : `No Reward Time yet today. 10 min on an earn site adds ${rule.rewardSecondsPerProductiveSecond} min here.`;
      content.append(h("section", { class: "card", style: "display:flex;flex-direction:column;gap:12px" },
        h("div", { class: "row between" }, h("span", { class: "label" }, "Earn on"),
          h("span", { class: "small muted" }, `Focus today ${formatLong(snapshot.productiveCreditedSeconds)} · earned ${formatLong(snapshot.rewardIssuedSeconds)}`)),
        ...earn.map(goRow),
        (rule.phoneApps?.earn || []).length ? h("p", { class: "small muted" }, `Time in ${rule.phoneApps.earn.map((a) => a.name).join(", ")} on your phone counts too.`) : ""));
      break;
    }
    case "CompleteToUnlockIncomplete": {
      const t = requirementTotals(primary);
      $("title").textContent = "Finish first, then scroll";
      $("subtitle").textContent = `${host} opens for the rest of today once these are done.`;
      content.append(h("section", { class: "card", style: "display:flex;flex-direction:column;gap:18px" },
        h("div", { class: "row" },
          h("span", { class: "type-icon sm c-complete", html: ICON.CompleteToUnlock(20) }),
          h("strong", { class: "grow", style: "font-size:17px" }, ruleTitle(rule)),
          h("span", { class: "small num", style: "color:var(--complete);font-weight:600" }, `${t.done} of ${t.count} done`)),
        ...rule.requirements.map((r) => {
          const got = Math.min(r.requiredSeconds, snapshot.requirementProgressSeconds[r.id] || 0);
          const done = got >= r.requiredSeconds;
          return h("div", { style: "display:flex;flex-direction:column;gap:8px" },
            h("div", { class: "row", style: "gap:10px" }, favicon(r.domain), h("span", { class: "grow" }, r.domain || (isTodos(r) ? r.name : `${r.name} (phone app)`)),
              done ? h("span", { class: "small", style: "color:var(--earn);font-weight:600;display:inline-flex;align-items:center;gap:4px" }, h("span", { html: ICON.check(16), style: "display:inline-flex" }), "Done")
                   : h("span", { class: "small muted num" }, requirementLeft(r, got)),
              r.domain && !done ? h("a", { class: "btn secondary small", href: `https://${r.domain}` }, "Open") : ""),
            h("div", { class: `bar ${done ? "c-earn" : "c-complete"}`, style: "height:8px" }, h("span", { style: `width:${Math.round((got / r.requiredSeconds) * 100)}%` })));
        })));
      break;
    }
    case "ScheduledBlockActive": {
      const end = windowEnd(rule);
      $("title").textContent = "Locked right now";
      $("subtitle").textContent = end ? `${host} opens again at ${end}.` : `${host} is locked all day today.`;
      content.append(h("section", { class: "card row" },
        h("span", { class: "type-icon sm c-schedule", html: ICON.ScheduledBlock(20) }),
        h("span", { class: "grow" }, h("strong", { style: "display:block;font-size:17px" }, ruleTitle(rule)), h("span", { class: "small muted" }, scheduleLabel(rule)))));
      break;
    }
    case "DailyCommitmentMissing": {
      const hr = new Date().getHours();
      $("eyebrow").textContent = hr < 12 ? "Good morning" : hr < 18 ? "Good afternoon" : "Good evening";
      $("title").textContent = "What will you get done today?";
      $("title").classList.add("one-line");
      $("subtitle").textContent = "Write it down and your sites open as usual. Tonight you'll mark it done or not.";
      document.body.classList.add("wide");
      const count = h("span", { class: "num" }, "0 / 280");
      const input = h("textarea", { rows: "3", maxlength: "280", "aria-label": "Today's commitment", placeholder: "e.g. Finish the pitch deck and send it to Sam" });
      const sync = () => { count.textContent = `${input.value.length} / 280`; };
      input.addEventListener("input", sync);
      input.addEventListener("focus", () => (typing = true));
      input.addEventListener("blur", () => (typing = false));
      const err = h("p", { class: "error hidden", role: "alert" });
      content.append(h("div", { class: "commit-box" }, input, h("div", { class: "row between small muted" }, h("span", {}, "One thing is enough."), count)));
      const prev = info.commitmentYesterday?.text;
      if (prev) {
        content.append(h("div", { class: "yesterday" },
          h("p", { class: "label" }, "Yesterday"),
          h("button", { class: "pill-choice sm", onclick: () => { input.value = prev; sync(); input.focus(); } }, `Same as yesterday: ${prev.length > 48 ? prev.slice(0, 47) + "…" : prev}`)));
      }
      content.append(
        err,
        h("button", { class: "btn block", style: "padding:17px;font-size:17px", onclick: async () => {
          const res = await send("setCommitment", { text: input.value });
          if (!res?.ok) { err.textContent = res?.error || "Couldn't save that."; err.classList.remove("hidden"); return; }
          typing = false;
          document.body.classList.remove("wide");
          $("title").classList.remove("one-line");
          render();
        } }, "Commit for today"));
      actions.append(h("p", { class: "small muted" }, `Asked once a day by your ${ruleTitle(rule)} rule. Change it in `,
        h("a", { href: chrome.runtime.getURL(`src/ui/options.html#rule/${encodeURIComponent(rule.id)}`), style: "color:var(--muted);text-decoration:underline" }, "the rule"), "."));
      setTimeout(() => input.focus(), 0);
      return; // no close-tab row: writing it is the way through
    }
  }

  content.append(commitmentCard(info));
  actions.append(
    h("button", { class: "btn secondary block", onclick: closeTab }, "Close this tab"),
    info.strictProtecting
      ? h("p", { class: "small muted" }, info.strictFromPhone ? "Strict Mode is on from your phone, so this stays locked." : "Strict Mode is on, so this stays locked.")
      : h("p", { class: "small muted" }, "Need a break? Pausing is in ", h("a", { href: chrome.runtime.getURL("src/ui/options.html#settings"), style: "color:var(--muted);text-decoration:underline" }, "Settings"), "."));
}

async function closeTab() {
  const tab = await chrome.tabs.getCurrent();
  if (tab?.id != null) chrome.tabs.remove(tab.id);
}

// Time earned in another tab can unlock this one; re-render when the ledger changes.
// Only re-render when this site actually opens up, so typing isn't interrupted.
// remoteLedger is time earned and Complete-to-Unlock progress made on the phone.
chrome.storage.onChanged.addListener(async (changes, area) => {
  if (area !== "local" || typing || posted) return;
  if (!(changes.ledger || changes.rules || changes.pauses || changes.commitments || changes.settings || changes.remoteLedger)) return;
  const info = await send("blockInfo", { url: target });
  if (info?.allowed || changes.rules || changes.settings || changes.remoteLedger) render();
});

// Progress made on the phone should open this page without waiting for the next background
// sync, so pull it now and every 30 seconds while the page is on screen.
const REMOTE_REFRESH_MS = 30_000;
function refreshFromPhone() {
  if (document.visibilityState === "visible") send("syncNow").catch(() => {});
}
document.addEventListener("visibilitychange", refreshFromPhone);
setInterval(refreshFromPhone, REMOTE_REFRESH_MS);

if (posted) {
  renderPosted(posted);
} else {
  render();
  refreshFromPhone();
}
