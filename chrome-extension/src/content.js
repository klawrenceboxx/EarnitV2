// EarnIt heartbeat. Runs on every page and reports focused time to the service worker.
// Time counts while this tab is visible and its window has focus. A tab playing sound goes on spending Reward Time
// (never earning) wherever it is; only the service worker can tell that it is playing.
(() => {
  if (window.top !== window) return; // top frame only
  // The service worker puts this script back into open tabs. Two copies would count time twice. (After an
  // update the new copy runs in a world of its own, so the old, cut-off one doesn't stop it.)
  if (globalThis.earnitRunning) return;
  globalThis.earnitRunning = true;
  document.querySelectorAll("[data-earnit]").forEach((el) => el.remove()); // left behind by that old copy
  const BEAT_MS = 5000;
  let lastAt = null; // when the current stretch was last reported
  let unfocused = false; // that stretch is sound playing while the person is somewhere else
  let timer = null;
  let pill = null;
  let card = null;
  let lastRes = null;

  const focused = () => document.visibilityState === "visible" && document.hasFocus();

  function schedule(ms) {
    clearTimeout(timer);
    timer = setTimeout(beat, Math.max(250, ms));
  }

  /** Tell the worker about the stretch up to `now`. */
  async function report(now) {
    const elapsedMs = lastAt == null ? 0 : now - lastAt;
    return chrome.runtime.sendMessage({ type: "tick", url: location.href, elapsedMs, at: now, unfocused });
  }

  // Re-check right when reward time would run out, so the gate closes on time.
  const nextBeat = (res) => (res.remainingSeconds != null ? Math.min(BEAT_MS, res.remainingSeconds * 1000 + 300) : BEAT_MS);

  async function beat() {
    const now = Date.now();
    if (!focused() && !unfocused) {
      lastAt = null;
      return;
    }
    const sent = report(now);
    lastAt = now;
    let res;
    try {
      res = await sent;
    } catch {
      return; // extension reloaded; this page's script is orphaned
    }
    if (!res) return schedule(BEAT_MS);
    showPill(res);
    calmYouTube(res);
    if (unfocused && !res.playing) {
      unfocused = false; // the sound stopped
      lastAt = null;
      return;
    }
    schedule(nextBeat(res));
  }

  /** Keep counting from `since` if the worker says this tab is playing sound out of focus. */
  function countSound(res, since) {
    if (!res?.playing || focused() || unfocused) return;
    unfocused = true;
    lastAt = since;
    schedule(nextBeat(res));
  }

  /** The worker heard sound start here. */
  function heard() {
    if (focused() || unfocused) return;
    const now = Date.now();
    report(now).then((res) => countSound(res, now), () => {});
  }

  function showPill(res) {
    const show = res.allowed && res.remainingSeconds != null;
    lastRes = res;
    if (!show) {
      pill?.remove();
      card?.remove();
      pill = null;
      card = null;
      return;
    }
    if (!pill) {
      pill = document.createElement("div");
      pill.setAttribute("data-earnit", "pill");
      pill.setAttribute("role", "status");
      pill.style.cssText =
        "position:fixed;z-index:2147483647;right:16px;bottom:16px;display:flex;align-items:center;gap:10px;" +
        "padding:9px 16px 9px 12px;border-radius:999px;background:#1a1210;color:#f5ede4;" +
        "font:600 14px/1.2 'DM Sans',system-ui,-apple-system,sans-serif;font-variant-numeric:tabular-nums;" +
        "box-shadow:0 8px 24px rgba(0,0,0,.3);cursor:default;letter-spacing:0";
      const logo = document.createElementNS("http://www.w3.org/2000/svg", "svg");
      logo.setAttribute("viewBox", "0 0 200 110");
      logo.setAttribute("width", "26");
      logo.setAttribute("aria-hidden", "true");
      for (const [cx] of [[48], [152]]) {
        const c = document.createElementNS("http://www.w3.org/2000/svg", "circle");
        c.setAttribute("cx", cx); c.setAttribute("cy", "64"); c.setAttribute("r", "42"); c.setAttribute("fill", "#f5b8a8");
        logo.appendChild(c);
      }
      const bridge = document.createElementNS("http://www.w3.org/2000/svg", "path");
      bridge.setAttribute("d", "M80 52q20-18 40 0"); bridge.setAttribute("fill", "none"); bridge.setAttribute("stroke", "#f5b8a8"); bridge.setAttribute("stroke-width", "12");
      logo.appendChild(bridge);
      pill.append(logo, document.createElement("span"));
      (document.body || document.documentElement).appendChild(pill);
      pill.addEventListener("mouseenter", showCard);
      pill.addEventListener("mouseleave", () => { card?.remove(); card = null; });
    }
    if (card) fillCard();
    const sec = Math.max(0, res.remainingSeconds);
    const m = Math.floor(sec / 60);
    const ss = String(sec % 60).padStart(2, "0");
    const last = sec <= 60;
    pill.lastChild.textContent = last ? `${m}:${ss} left, then it locks` : `${m}:${ss} left`;
    pill.style.background = last ? "#3a1f1b" : "#1a1210";
    pill.style.outline = last ? "2px solid #e8a79c" : "none";
  }

  // YouTube in research mode: one video at a time. Suggestions are hidden, and a video stops at
  // its end instead of starting the next one. See core/research.js for which pages are open.
  const SUGGESTIONS = "#related,ytd-watch-next-secondary-results-renderer,.html5-endscreen,.ytp-ce-element,.ytp-fullscreen-grid";
  let calmStyle = null;

  function calmYouTube(res) {
    const on = Boolean(res.research) && /(^|\.)youtube\.com$/.test(location.hostname);
    if (on === Boolean(calmStyle)) return;
    if (on) {
      calmStyle = document.createElement("style");
      calmStyle.setAttribute("data-earnit", "calm");
      calmStyle.textContent = `${SUGGESTIONS}{display:none!important}`;
      document.documentElement.appendChild(calmStyle);
      document.addEventListener("timeupdate", stopAtEnd, true);
    } else {
      calmStyle.remove();
      calmStyle = null;
      document.removeEventListener("timeupdate", stopAtEnd, true);
    }
  }

  // Stops just short of the end, because YouTube queues the next video once one has ended.
  // Back at the start, so pressing play watches it again. Ads share the player and must run out.
  function stopAtEnd({ target: video }) {
    if (!(video instanceof HTMLVideoElement) || video.loop || video.paused || !Number.isFinite(video.duration)) return;
    if (video.duration - video.currentTime > 0.6 || video.duration < 2 || !video.closest("#movie_player") || video.closest(".ad-showing")) return;
    video.pause();
    video.currentTime = 0;
  }

  // Hovering the pill explains it: which rule, and where to earn more.
  function showCard() {
    if (!pill) return;
    card?.remove();
    card = document.createElement("div");
    card.setAttribute("data-earnit", "pill-card");
    card.style.cssText =
      "position:fixed;z-index:2147483647;right:16px;width:300px;padding:14px 16px;border-radius:16px;" +
      "background:#1a1210;color:#f5ede4;font:400 14px/1.45 'DM Sans',system-ui,-apple-system,sans-serif;" +
      "box-shadow:0 12px 32px rgba(0,0,0,.35);pointer-events:none;letter-spacing:0";
    card.style.bottom = `${16 + pill.offsetHeight + 10}px`;
    const label = document.createElement("div");
    label.style.cssText = "font-size:11px;font-weight:600;letter-spacing:.09em;text-transform:uppercase;color:#a89a8e;margin-bottom:6px";
    card.append(label, document.createElement("div"));
    (document.body || document.documentElement).appendChild(card);
    fillCard();
  }

  function fillCard() {
    const res = lastRes;
    if (!card || !res) return;
    const sec = Math.max(0, res.remainingSeconds || 0);
    const time = `${Math.floor(sec / 60)}:${String(sec % 60).padStart(2, "0")}`;
    card.firstChild.textContent = res.ruleName || "EarnIt";
    card.lastChild.textContent = `${time} of Reward Time left on ${res.host || "this site"}.` + (res.earnHint ? ` Earn more on ${res.earnHint}.` : "");
  }

  function wake() {
    const now = Date.now();
    if (focused()) {
      if (unfocused) {
        report(now).catch(() => {}); // on its own, because it can't earn
        unfocused = false;
        lastAt = now;
      }
      if (lastAt == null) lastAt = now;
      schedule(0);
    } else if (!unfocused) {
      // Report the stretch that just ended, then stop counting unless sound is still playing.
      if (lastAt != null) {
        report(now).then((res) => countSound(res, now), () => {});
        lastAt = null;
      }
      clearTimeout(timer);
    }
  }

  document.addEventListener("visibilitychange", wake);
  window.addEventListener("focus", wake);
  window.addEventListener("blur", wake);
  window.addEventListener("pageshow", wake);
  chrome.runtime.onMessage.addListener((msg) => {
    if (msg?.type === "sound") heard();
  });
  // First check as early as possible so a gated page closes before it is used.
  const openedAt = Date.now();
  report(openedAt).then(
    (res) => {
      if (!res) return;
      showPill(res);
      calmYouTube(res);
      countSound(res, openedAt);
    },
    () => {}
  );
  wake();
})();
