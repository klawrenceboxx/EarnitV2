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
      pill.setAttribute("data-orloj", "pill");
      const s = pill.style;
      s.cssText =
        "position:fixed;z-index:2147483647;right:16px;bottom:16px;padding:8px 14px;border-radius:999px;" +
        "background:#211B17;color:#F7ECE6;border:1px solid #584A43;font:600 13px/1.2 system-ui,-apple-system,sans-serif;" +
        "box-shadow:0 4px 16px rgba(0,0,0,.35);pointer-events:none;letter-spacing:.01em";
      (document.body || document.documentElement).appendChild(pill);
    }
    const sec = Math.max(0, res.remainingSeconds);
    const m = Math.floor(sec / 60);
    const ss = String(sec % 60).padStart(2, "0");
    pill.textContent = `EarnIt · ${m}:${ss} left`;
    pill.style.borderColor = sec <= 60 ? "#FFA69E" : "#584A43";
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
