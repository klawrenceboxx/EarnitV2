// Strict Mode lifecycle, ported from the Android app (StrictModeStore.kt, StrictModePolicy.kt).
// Pure functions: every transition takes `now` and returns a new state.
//
// Inactive → Activating (30 s grace, can cancel) → Active (timed or until turned off)
//   Active → DeactivationCounting (wait the chosen countdown) → DeactivationReady → Inactive
// While Active / Counting / Ready, enabled rules can't be edited, paused, turned off or deleted.

export const StrictLifecycle = Object.freeze({
  Inactive: "Inactive",
  Activating: "Activating",
  Active: "Active",
  DeactivationCounting: "DeactivationCounting",
  DeactivationReady: "DeactivationReady",
});

export const ACTIVATION_GRACE_MS = 30_000;
export const MAX_TIMED_DURATION_MS = 30 * 24 * 60 * 60_000;
export const MAX_COUNTDOWN_MS = 30 * 24 * 60 * 60_000;

export const DURATION_PRESETS = [
  { id: "1h", label: "1 hour", ms: 60 * 60_000 },
  { id: "24h", label: "24 hours", ms: 24 * 60 * 60_000 },
  { id: "7d", label: "7 days", ms: 7 * 24 * 60 * 60_000 },
];

export const COUNTDOWN_PRESETS = [
  { id: "10m", label: "10 min", ms: 10 * 60_000 },
  { id: "30m", label: "30 min", ms: 30 * 60_000 },
  { id: "1h", label: "1 hour", ms: 60 * 60_000 },
  { id: "24h", label: "24 hours", ms: 24 * 60 * 60_000 },
];

export function defaultConfig() {
  return { durationType: "Timed", timedDurationMs: 60 * 60_000, deactivationCountdownMs: 10 * 60_000 };
}

export function inactive(config = defaultConfig()) {
  return {
    lifecycle: StrictLifecycle.Inactive,
    config,
    graceStartedAt: null,
    graceEndsAt: null,
    activatedAt: null,
    expiresAt: null,
    deactivationStartedAt: null,
    deactivationAvailableAt: null,
  };
}

export function isValidConfig(config) {
  if (!config) return false;
  const durationOk =
    config.durationType === "Indefinite" ||
    (config.durationType === "Timed" && config.timedDurationMs >= 1 && config.timedDurationMs <= MAX_TIMED_DURATION_MS);
  const countdownOk = config.deactivationCountdownMs >= 1 && config.deactivationCountdownMs <= MAX_COUNTDOWN_MS;
  return durationOk && countdownOk;
}

export function isProtecting(state) {
  return [StrictLifecycle.Active, StrictLifecycle.DeactivationCounting, StrictLifecycle.DeactivationReady].includes(
    state?.lifecycle
  );
}

/** A rule is locked while Strict Mode protects and the rule is on and not already paused. */
export function isRuleProtected(state, rule, pauses = {}, remote = null) {
  return (isProtecting(state) || isRemoteProtecting(remote)) && Boolean(rule?.enabled) && !(rule.id in pauses);
}

// ---------- Strict Mode from the phone (synced, read-only here) ----------
// Each phone publishes { v: 1, protecting } as a `strict` record (docs/CLOUD_SYNC.md). While any
// of them protects, Chrome protects too. Chrome can't switch it off: that happens on the phone.

// A phone re-sends its row at least once a day. One that was wiped, replaced or reinstalled never says
// "off", so a row nobody has refreshed for three days stops counting.
export const REMOTE_STALE_MS = 3 * 24 * 60 * 60_000;

/** When the server last heard from that phone. The phone's own clock is only the fallback. */
const lastHeard = (row) => Date.parse(row.server_updated_at) || Number(row.updated_at_ms) || 0;

/** Sums the synced `strict` rows: { protecting, since, platforms }. */
export function remoteFromRows(rows, now = Date.now()) {
  const on = (rows || []).filter(
    (r) => r && !r.deleted && r.payload && r.payload.v === 1 && r.payload.protecting === true &&
      now - lastHeard(r) < REMOTE_STALE_MS
  );
  return {
    protecting: on.length > 0,
    since: on.length ? Math.min(...on.map((r) => Number(r.updated_at_ms) || 0)) : null,
    platforms: [...new Set(on.map((r) => r.platform))].sort(),
  };
}

export function isRemoteProtecting(remote) {
  return Boolean(remote?.protecting);
}

/** Strict Mode is protecting here, started in Chrome or on the phone. */
export function isProtectingAnywhere(state, remote) {
  return isProtecting(state) || isRemoteProtecting(remote);
}

/** Apply time-based transitions (grace ends, timer expires, countdown finishes). */
export function normalize(state, now) {
  if (!state || !isValidConfig(state.config)) return inactive();
  const s = { ...state };
  if (s.lifecycle === StrictLifecycle.Activating) {
    if (s.graceEndsAt == null || s.graceStartedAt == null || s.graceEndsAt < s.graceStartedAt) return inactive(s.config);
    if (now >= s.graceEndsAt) {
      return normalize(
        {
          ...inactive(s.config),
          lifecycle: StrictLifecycle.Active,
          activatedAt: s.graceEndsAt,
          expiresAt: s.config.durationType === "Timed" ? s.graceEndsAt + s.config.timedDurationMs : null,
        },
        now
      );
    }
  }
  if (isProtecting(s) && s.config.durationType === "Timed") {
    if (s.expiresAt == null || s.expiresAt <= now) return inactive(s.config);
  }
  if (s.lifecycle === StrictLifecycle.DeactivationCounting) {
    if (s.deactivationAvailableAt == null || s.deactivationStartedAt == null) {
      return { ...s, lifecycle: StrictLifecycle.Active, deactivationStartedAt: null, deactivationAvailableAt: null };
    }
    if (now >= s.deactivationAvailableAt) return { ...s, lifecycle: StrictLifecycle.DeactivationReady };
  }
  return s;
}

export function beginActivation(config, now) {
  if (!isValidConfig(config)) throw new Error("Pick how long Strict Mode lasts and how long turning it off takes.");
  return {
    ...inactive(config),
    lifecycle: StrictLifecycle.Activating,
    graceStartedAt: now,
    graceEndsAt: now + ACTIVATION_GRACE_MS,
  };
}

export function cancelActivation(state) {
  return state.lifecycle === StrictLifecycle.Activating ? inactive(state.config) : state;
}

export function beginDeactivation(state, now) {
  if (state.lifecycle !== StrictLifecycle.Active) return state;
  return {
    ...state,
    lifecycle: StrictLifecycle.DeactivationCounting,
    deactivationStartedAt: now,
    deactivationAvailableAt: now + state.config.deactivationCountdownMs,
  };
}

export function cancelDeactivation(state) {
  if (state.lifecycle !== StrictLifecycle.DeactivationCounting && state.lifecycle !== StrictLifecycle.DeactivationReady) {
    return state;
  }
  return { ...state, lifecycle: StrictLifecycle.Active, deactivationStartedAt: null, deactivationAvailableAt: null };
}

export function confirmDeactivation(state) {
  return state.lifecycle === StrictLifecycle.DeactivationReady ? inactive(state.config) : state;
}

/** Browser pages that could switch EarnIt off; redirected while Strict Mode protects. */
export function isGuardedBrowserPage(url) {
  if (typeof url !== "string") return false;
  return /^(chrome|edge|brave|opera|vivaldi):\/\/extensions/i.test(url);
}
