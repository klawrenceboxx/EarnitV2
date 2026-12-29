// Strict Mode card + setup dialog for the rules page.
import { send, h } from "./common.js";
import { StrictLifecycle, DURATION_PRESETS, COUNTDOWN_PRESETS, defaultConfig } from "../core/strict.js";

const SHIELD =
  '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/></svg>';

export function when(ms) {
  const d = new Date(ms);
  const sameDay = d.toDateString() === new Date().toDateString();
  const time = d.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
  return sameDay ? time : `${d.toLocaleDateString([], { weekday: "short", month: "short", day: "numeric" })}, ${time}`;
}

export function countdown(ms) {
  const s = Math.max(0, Math.ceil(ms / 1000));
  const d = Math.floor(s / 86400);
  const hh = Math.floor((s % 86400) / 3600);
  const mm = Math.floor((s % 3600) / 60);
  const ss = s % 60;
  if (d > 0) return `${d}d ${hh}h`;
  if (hh > 0) return `${hh}h ${String(mm).padStart(2, "0")}m`;
  return `${mm}:${String(ss).padStart(2, "0")}`;
}

function label(presets, ms) {
  return presets.find((p) => p.ms === ms)?.label || countdown(ms);
}

export function strictSummary(strict) {
  if (!strict) return "";
  const until = strict.config.durationType === "Indefinite" ? "until you turn it off" : `until ${when(strict.expiresAt)}`;
  return `It stays on ${until}.`;
}

/** Renders the Strict Mode card into `root`. `onChange` re-renders the page. */
export function renderStrictCard(root, state, onChange) {
  const strict = state.strict;
  const now = Date.now();
  const row = (title, sub, ...actions) =>
    h("div", { class: "gr" }, h("span", { class: "type-icon sm c-strict", html: SHIELD }), h("span", { class: "grow", style: "font-size:16px" }, title, h("span", { class: "sub" }, sub)), ...actions);
  root.replaceChildren();

  // Strict Mode switched on from the phone: it locks Chrome too, and only the phone can turn it off.
  const phoneRow = state.strictFromPhone
    ? row("Strict Mode is on from your phone", "Your rules and pausing are locked here too. Turn it off on your phone.")
    : null;
  if (phoneRow && strict.lifecycle === StrictLifecycle.Inactive) {
    root.append(h("div", { class: "group" }, phoneRow));
    return;
  }

  if (strict.lifecycle === StrictLifecycle.Inactive) {
    root.append(h("div", { class: "group" },
      row("Strict Mode is off", "Locks your rules and pausing, and Chrome's extensions page, so EarnIt can't be switched off.",
        h("button", { class: "btn secondary small", onclick: () => openSetup(state, onChange) }, "Turn on"))));
    return;
  }

  if (strict.lifecycle === StrictLifecycle.Activating) {
    root.append(h("div", { class: "group" },
      row(`Strict Mode starts in ${countdown(strict.graceEndsAt - now)}`, "Last chance to change your mind.",
        h("button", { class: "btn secondary small", onclick: () => send("strictCancelActivation").then(onChange) }, "Cancel")),
      ...(phoneRow ? [phoneRow] : [])));
    return;
  }

  const summary = `${strictSummary(strict)} Turning it off takes ${label(COUNTDOWN_PRESETS, strict.config.deactivationCountdownMs)}.`;
  const group = h("div", { class: "group" });
  if (strict.lifecycle === StrictLifecycle.Active) {
    group.append(row("Strict Mode is on", summary, h("button", { class: "btn secondary small", onclick: () => send("strictBeginDeactivation").then(onChange) }, "Start turning it off")));
  } else if (strict.lifecycle === StrictLifecycle.DeactivationCounting) {
    group.append(
      row("Strict Mode is on", `You can turn it off in ${countdown(strict.deactivationAvailableAt - now)}.`,
        h("button", { class: "btn small", onclick: () => send("strictKeepOn").then(onChange) }, "Keep it on")));
  } else if (strict.lifecycle === StrictLifecycle.DeactivationReady) {
    group.append(
      row("Strict Mode is on", "The wait is over. Still want it off?",
        h("button", { class: "btn small", onclick: () => send("strictKeepOn").then(onChange) }, "Keep it on"),
        h("button", { class: "link-btn danger", style: "margin-left:8px", onclick: () => send("strictConfirmOff").then(onChange) }, "Turn off")));
  }
  if (phoneRow) group.append(phoneRow);
  root.append(group);
}

function openSetup(state, onChange) {
  const dialog = document.getElementById("strict-dialog");
  const config = { ...defaultConfig(), ...(state.strict.config || {}) };
  const err = h("p", { class: "error hidden" });

  const durationChips = h("div", { class: "chips" });
  const customHours = h("input", { type: "number", min: "1", max: "720", placeholder: "Hours", class: "hidden", style: "max-width:140px" });
  const renderDuration = () => {
    const isCustom = config.durationType === "Timed" && !DURATION_PRESETS.some((p) => p.ms === config.timedDurationMs);
    durationChips.replaceChildren(
      ...DURATION_PRESETS.map((p) => h("button", { type: "button", class: "pill-choice sm", "aria-pressed": String(config.durationType === "Timed" && config.timedDurationMs === p.ms), onclick: () => { config.durationType = "Timed"; config.timedDurationMs = p.ms; customHours.classList.add("hidden"); renderDuration(); } }, p.label)),
      h("button", { type: "button", class: "pill-choice sm", "aria-pressed": String(isCustom || !customHours.classList.contains("hidden")), onclick: () => { config.durationType = "Timed"; customHours.classList.remove("hidden"); customHours.focus(); renderDuration(); } }, "Custom"),
      h("button", { type: "button", class: "pill-choice sm", "aria-pressed": String(config.durationType === "Indefinite"), onclick: () => { config.durationType = "Indefinite"; customHours.classList.add("hidden"); renderDuration(); } }, "Until I turn it off")
    );
  };
  customHours.addEventListener("input", () => { config.timedDurationMs = Math.max(0, Number(customHours.value) || 0) * 3600_000; });

  const countdownChips = h("div", { class: "chips" });
  const renderCountdown = () => countdownChips.replaceChildren(
    ...COUNTDOWN_PRESETS.map((p) => h("button", { type: "button", class: "pill-choice sm", "aria-pressed": String(config.deactivationCountdownMs === p.ms), onclick: () => { config.deactivationCountdownMs = p.ms; renderCountdown(); } }, p.label))
  );
  renderDuration();
  renderCountdown();

  const incognito = state.incognitoAllowed
    ? h("p", { class: "small" }, h("span", { class: "chip c-earn" }, "Ready"), " EarnIt also runs in Incognito windows.")
    : h("div", { class: "card stack", style: "padding:14px 16px;background:var(--surface)" },
        h("p", { class: "small" }, h("strong", {}, "Do this first: "), "Incognito windows can skip EarnIt. Open ", h("code", {}, "chrome://extensions"), ", click Details on EarnIt, and turn on Allow in Incognito. You can't open that page once Strict Mode starts."),
        h("button", { type: "button", class: "btn secondary small", onclick: () => chrome.tabs.create({ url: `chrome://extensions/?id=${chrome.runtime.id}` }) }, "Open EarnIt's settings"));

  const start = h("button", { type: "button", class: "btn grow", onclick: async () => {
    const res = await send("strictBegin", { config });
    if (!res?.ok) { err.textContent = res?.error || "Couldn't start Strict Mode."; err.classList.remove("hidden"); return; }
    dialog.close();
    onChange();
  } }, "Start Strict Mode");

  dialog.replaceChildren(
    h("div", { class: "stack" },
      h("h2", { style: "font-size:26px" }, "Turn on Strict Mode"),
      h("p", { class: "muted small" }, "While it's on, rules that are switched on can't be edited, paused, turned off or deleted, pausing can only get stricter, and Chrome's extensions page is blocked. You get 30 seconds to cancel after you start."),
      h("div", { class: "field" }, h("span", { class: "muted small", style: "font-weight:600" }, "Keep it on for"), h("div", { style: "margin-top:6px" }, durationChips), customHours),
      h("div", { class: "field" }, h("span", { class: "muted small", style: "font-weight:600" }, "Turning it off early takes"), h("div", { style: "margin-top:6px" }, countdownChips)),
      incognito,
      err,
      h("div", { class: "row" }, h("button", { type: "button", class: "btn secondary grow", onclick: () => dialog.close() }, "Cancel"), start))
  );
  dialog.showModal();
}
