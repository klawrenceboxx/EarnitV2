// "Sync with your phone" card on the rules page: email one-time code sign-in and status.
import { send, h, ICON } from "./common.js";

const ui = { email: "", code: "", codeSent: false, busy: false, message: null, error: false };
let lastKey = null;

export function renderSyncCard(root, state, refresh) {
  const s = state.sync || {};
  // The page re-renders every second; only rebuild when something visible changed, so typing
  // into the email or code box is never interrupted.
  const key = JSON.stringify([s.configured, s.email, s.lastSyncAt, s.lastOutcome, s.lastMessage, ui.codeSent, ui.busy, ui.message, ui.error]);
  if (key === lastKey && root.childElementCount) return;
  lastKey = key;

  const rerender = () => {
    lastKey = null;
    refresh();
  };
  const run = async (fn) => {
    ui.busy = true;
    ui.message = null;
    rerender();
    try {
      await fn();
    } finally {
      ui.busy = false;
      rerender();
    }
  };
  const note = ui.message ? h("p", { class: ui.error ? "error small" : "small muted" }, ui.message) : "";
  const icon = (cls) => h("span", { class: `type-icon sm ${cls}`, html: ICON.sync(18) });

  if (!s.configured) {
    root.replaceChildren(
      h("div", { class: "group" }, h("div", { class: "gr" }, icon("c-muted"),
        h("span", { class: "grow" }, "Sync isn't set up", h("span", { class: "sub" }, "Add the Supabase URL and key to src/sync/config.js."))))
    );
    return;
  }

  if (s.email) {
    const last = s.lastSyncAt ? new Date(s.lastSyncAt).toLocaleString([], { hour: "numeric", minute: "2-digit", month: "short", day: "numeric" }) : "not yet";
    const problem = s.lastOutcome && s.lastOutcome !== "Synced" ? h("p", { class: "error small" }, s.lastMessage || "The last sync didn't finish.") : "";
    const ok = !s.lastOutcome || s.lastOutcome === "Synced";
    root.replaceChildren(
      h("div", { class: "group" },
        h("div", { class: "gr" }, icon(ok ? "c-earn" : "c-paused"),
          h("span", { class: "grow", style: "font-size:16px" }, ok ? "Synced" : "Last sync didn't finish",
            h("span", { class: "sub" }, ok ? `Rules and Reward Time match your phone. Last sync ${last}.` : s.lastMessage || "Try again in a moment.")),
          h("button", { class: "btn secondary small", disabled: ui.busy, onclick: () => run(async () => {
            const res = await send("syncNow");
            ui.error = !res?.ok;
            ui.message = res?.ok ? "Up to date." : res?.report?.message || "Sync didn't finish. Try again.";
          }) }, ui.busy ? "Syncing…" : "Sync now")),
        h("div", { class: "gr" },
          h("span", { class: "grow muted" }, `Signed in as ${s.email}`, note ? h("span", { class: "sub" }, note) : ""),
          h("button", { class: "link-btn", disabled: ui.busy, onclick: () => run(async () => {
            await send("syncSignOut");
            Object.assign(ui, { codeSent: false, code: "", error: false, message: "Signed out. Your rules stay in this browser." });
          }) }, "Sign out")))
    );
    return;
  }

  const emailInput = h("input", { type: "email", placeholder: "you@example.com", value: ui.email, oninput: (e) => (ui.email = e.target.value), disabled: ui.codeSent || ui.busy });
  const children = [
    h("div", { class: "row", style: "align-items:flex-start" }, icon("c-muted"), h("p", { class: "grow muted", style: "font-size:15px" }, "Sign in with the same email you use in the EarnIt app on your phone. Your rules, today's earned time and your daily commitment will be shared between them.")),
    h("label", { class: "stack", style: "display:block" }, h("span", { class: "label" }, "Email"), emailInput),
  ];
  if (!ui.codeSent) {
    children.push(
      note,
      h("button", { class: "btn", disabled: ui.busy, onclick: () => run(async () => {
        const res = await send("syncRequestCode", { email: ui.email });
        ui.error = !res?.ok;
        ui.codeSent = Boolean(res?.ok);
        ui.message = res?.ok ? `We emailed a code to ${ui.email.trim()}.` : res?.error;
      }) }, ui.busy ? "Sending…" : "Email me a code")
    );
  } else {
    children.push(
      h("label", { class: "stack", style: "display:block" }, h("span", { class: "label" }, "Code from the email"),
        h("input", { type: "text", inputmode: "numeric", autocomplete: "one-time-code", maxlength: "10", value: ui.code, oninput: (e) => (ui.code = e.target.value), disabled: ui.busy })),
      note,
      h("div", { class: "row" },
        h("button", { class: "btn grow", disabled: ui.busy, onclick: () => run(async () => {
          const res = await send("syncVerifyCode", { email: ui.email, code: ui.code });
          ui.error = !res?.ok;
          if (res?.ok) Object.assign(ui, { codeSent: false, code: "", message: res.report?.outcome === "Synced" ? "Signed in and synced." : res.report?.message || "Signed in." });
          else ui.message = res?.error;
        }) }, ui.busy ? "Checking…" : "Sign in"),
        h("button", { class: "btn secondary", disabled: ui.busy, onclick: () => { Object.assign(ui, { codeSent: false, code: "", message: null }); rerender(); } }, "Use a different email"))
    );
  }
  root.replaceChildren(h("div", { class: "card stack" }, ...children));
}
