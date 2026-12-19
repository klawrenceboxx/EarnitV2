// EarnIt heartbeat. Runs on every page and reports focused time to the service worker.
// Time only counts while this tab is visible and its window has focus.
(() => {
  if (window.top !== window) return; // top frame only
  const BEAT_MS = 5000;
  let lastAt = null; // when the current focused stretch was last reported
  let timer = null;
  let pill = null;

  const focused = () => document.visibilityState === "visible" && document.hasFocus();

  function schedule(ms) {
    clearTimeout(timer);
    timer = setTimeout(beat, Math.max(250, ms));
  }

  async function beat() {
    const now = Date.now();
    if (!focused()) {
      lastAt = null;
      return;
    }
    const elapsedMs = lastAt == null ? 0 : now - lastAt;
    lastAt = now;
    let res;
    try {
      res = await chrome.runtime.sendMessage({ type: "tick", url: location.href, elapsedMs });
    } catch {
      return; // extension reloaded; this page's script is orphaned
    }
    if (!res) return schedule(BEAT_MS);
    showPill(res);
    // Re-check right when reward time would run out, so the gate closes on time.
    const next = res.remainingSeconds != null ? Math.min(BEAT_MS, res.remainingSeconds * 1000 + 300) : BEAT_MS;
    schedule(next);
  }

  function showPill(res) {
    const show = res.allowed && res.remainingSeconds != null;
    if (!show) {
      pill?.remove();
      pill = null;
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
        "box-shadow:0 8px 24px rgba(0,0,0,.3);pointer-events:none;letter-spacing:0";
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
    }
    const sec = Math.max(0, res.remainingSeconds);
    const m = Math.floor(sec / 60);
    const ss = String(sec % 60).padStart(2, "0");
    const last = sec <= 60;
    pill.lastChild.textContent = last ? `${m}:${ss} left, then it locks` : `${m}:${ss} left`;
    pill.style.background = last ? "#3a1f1b" : "#1a1210";
    pill.style.outline = last ? "2px solid #e8a79c" : "none";
  }

  function wake() {
    if (focused()) {
      if (lastAt == null) lastAt = Date.now();
      schedule(0);
    } else {
      // Report the stretch that just ended, then stop counting.
      if (lastAt != null) {
        const elapsedMs = Date.now() - lastAt;
        lastAt = null;
        chrome.runtime.sendMessage({ type: "tick", url: location.href, elapsedMs }).catch(() => {});
      }
      clearTimeout(timer);
    }
  }

  document.addEventListener("visibilitychange", wake);
  window.addEventListener("focus", wake);
  window.addEventListener("blur", wake);
  window.addEventListener("pageshow", wake);
  // First check as early as possible so a gated page closes before it is used.
  chrome.runtime.sendMessage({ type: "tick", url: location.href, elapsedMs: 0 }).then(
    (res) => res && showPill(res),
    () => {}
  );
  wake();
})();
