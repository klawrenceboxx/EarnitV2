// Cross-device sync, pure parts (no chrome.* or network), so Node tests cover them.
// The contract is docs/CLOUD_SYNC.md; the Android twin is CloudSyncCore.kt. Keep them in step.

import { makeRule, RuleType, WEB_ID_PREFIX, isWebId, normalizeDomain, localCounters, currentEntry } from "./rules.js";

/** Highest version this client reads. Version 2 added `appSites`. */
export const PAYLOAD_VERSION = 2;
export const PLATFORM = "web";
export const RULES = "rules";

// ---------- Canonical JSON (object keys sorted; Postgres jsonb reorders keys) ----------

export function canonicalize(value) {
  if (Array.isArray(value)) return value.map(canonicalize);
  if (value && typeof value === "object") {
    return Object.fromEntries(Object.keys(value).sort().map((k) => [k, canonicalize(value[k])]));
  }
  return value;
}

export function canonicalText(value) {
  return JSON.stringify(canonicalize(value));
}

// ---------- Rule <-> payload ----------

/**
 * The shared rule payload. Websites travel as app entries with a "web:" id, so the phone
 * keeps them untouched and Chrome keeps the phone's apps untouched.
 * Not synced: on/off, pauses, the rule's name (device-local, like Android).
 */
export function ruleToPayload(rule) {
  const hasAppSites = Object.keys(rule.appSites || {}).length > 0;
  return canonicalize({
    // Rules without appSites stay at version 1, so clients that haven't updated keep syncing them.
    v: hasAppSites ? 2 : 1,
    ...(hasAppSites ? { appSites: rule.appSites } : {}),
    type: rule.type,
    earnApps: [
      ...(rule.phoneApps?.earn || []),
      ...rule.earnDomains.map((d) => ({ id: WEB_ID_PREFIX + d, name: d })),
    ],
    blockedApps: [...(rule.phoneApps?.blocked || [])],
    blockedDomains: [...rule.blockedDomains].sort(),
    ratio: rule.rewardSecondsPerProductiveSecond,
    activeDays: [...rule.activeDays].sort(),
    windows: rule.timeWindows.map((w) => ({ start: w.startMinute, end: w.endMinute })),
    requirements: rule.requirements.map((r) => ({ id: r.id, name: r.name, seconds: r.requiredSeconds })),
    requiresDailyCommitment: Boolean(rule.requiresDailyCommitment),
    // Only named rules carry a name, so unnamed rules keep the payload they always had.
    ...(rule.name && rule.name.trim() ? { name: rule.name.trim().slice(0, 40) } : {}),
  });
}

/** Payload -> rule, keeping this browser's local state (on/off, name). Null if unreadable. */
export function payloadToRule(id, payload, local = null) {
  if (!payload || typeof payload !== "object") return null;
  if (!Number.isInteger(payload.v) || payload.v > PAYLOAD_VERSION) return null;
  if (!Object.values(RuleType).includes(payload.type)) return null;
  const apps = (list) => (Array.isArray(list) ? list : []).filter((a) => a && typeof a.id === "string");
  const earnApps = apps(payload.earnApps);
  const blockedApps = apps(payload.blockedApps);
  const blockedDomains = (Array.isArray(payload.blockedDomains) ? payload.blockedDomains : []).filter((d) => typeof d === "string");
  if (blockedApps.length === 0 && blockedDomains.length === 0) return null;
  const windows = (Array.isArray(payload.windows) ? payload.windows : [])
    .filter((w) => w && Number.isFinite(w.start) && Number.isFinite(w.end))
    .map((w) => ({ startMinute: w.start, endMinute: w.end }));
  const requirements = (Array.isArray(payload.requirements) ? payload.requirements : [])
    .filter((r) => r && typeof r.id === "string" && Number.isFinite(r.seconds))
    .map((r) => ({
      id: r.id,
      name: r.name,
      domain: isWebId(r.id) ? r.id.slice(WEB_ID_PREFIX.length) : null,
      requiredSeconds: r.seconds,
    }));
  const ratio = Number.isFinite(payload.ratio) ? payload.ratio : 1;
  const rule = makeRule({
    id,
    name: typeof payload.name === "string" && payload.name.trim() ? payload.name.trim().slice(0, 40) : local?.name || "",
    type: payload.type,
    enabled: local ? local.enabled : true,
    blockedDomains,
    earnDomains: earnApps.filter((a) => isWebId(a.id)).map((a) => a.id.slice(WEB_ID_PREFIX.length)),
    phoneApps: { earn: earnApps.filter((a) => !isWebId(a.id)), blocked: blockedApps },
    appSites: Object.fromEntries(Object.entries(payload.appSites || {}).filter(([, site]) => typeof site === "string")),
    rewardSecondsPerProductiveSecond: ratio,
    requirements,
    activeDays: Array.isArray(payload.activeDays) ? payload.activeDays : undefined,
    timeWindows: windows.length ? windows : undefined,
    requiresDailyCommitment: payload.requiresDailyCommitment === true,
    createdAtMillis: local?.createdAtMillis,
    lastActivatedAtMillis: local?.lastActivatedAtMillis,
  });
  // Android allows ratios Chrome's editor doesn't offer; keep the synced value as is.
  if (Number.isInteger(ratio) && ratio >= 1) rule.rewardSecondsPerProductiveSecond = ratio;
  return rule;
}

export function payloadText(rule) {
  return JSON.stringify(ruleToPayload(rule));
}

// ---------- Rule merge (port of SyncPlanner.plan) ----------

/**
 * Last-writer-wins merge. Local edits are found by diffing local payloads against `journal`
 * ({ id: { c: canonicalText, t: updatedAtMs, d: deleted } }) so no save path records anything.
 * `protectedIds`: rules Strict Mode locks here; a remote edit/delete is not applied and the
 * local version is re-pushed as the newest write.
 * Remote records: { recordId, payloadText, updatedAt, deleted, deviceId } (payloadText already
 * normalised through this client's codec).
 */
export function planRules({ localPayloads, journal, remote, now, deviceId, protectedIds = new Set() }) {
  const working = { ...journal };
  const onServer = new Set(remote.map((r) => r.recordId));
  for (const [id, text] of Object.entries(localPayloads)) {
    const known = working[id];
    // Nothing is known about how old this copy is (just signed in, or restored from a backup), so a rule
    // the server already has wins over it. Stamping it "now" undid newer edits and brought deleted rules back.
    if (!known) working[id] = { c: text, t: onServer.has(id) ? 0 : now, d: false };
    else if (known.d || known.c !== text) working[id] = { c: text, t: now, d: false };
  }
  for (const [id, known] of Object.entries(journal)) {
    if (!known.d && !(id in localPayloads)) working[id] = { c: "", t: now, d: true };
  }

  const applyUpserts = [];
  const applyDeletes = [];
  const pushes = [];
  const heldBack = [];
  const remoteById = Object.fromEntries(remote.map((r) => [r.recordId, r]));
  const localRecord = (id, entry) => ({
    recordId: id,
    payloadText: entry.d ? "{}" : localPayloads[id] || "{}",
    updatedAt: entry.t,
    deleted: entry.d,
  });

  for (const id of new Set([...Object.keys(working), ...Object.keys(remoteById)])) {
    const local = working[id];
    const server = remoteById[id];
    if (!server && local) {
      pushes.push(localRecord(id, local));
    } else if (server && !local) {
      working[id] = server.deleted ? { c: "", t: server.updatedAt, d: true } : { c: server.payloadText, t: server.updatedAt, d: false };
      if (!server.deleted) applyUpserts.push(server);
    } else if (server && local) {
      const same = server.deleted === local.d && (local.d || server.payloadText === local.c);
      const serverWins = server.updatedAt > local.t || (server.updatedAt === local.t && server.deviceId > deviceId);
      if (same) {
        working[id] = { ...local, t: Math.max(local.t, server.updatedAt) };
      } else if (serverWins && protectedIds.has(id) && !local.d) {
        const kept = { ...local, t: Math.max(now, server.updatedAt + 1) };
        working[id] = kept;
        pushes.push(localRecord(id, kept));
        heldBack.push(id);
      } else if (serverWins && server.deleted) {
        if (!local.d) applyDeletes.push(id);
        working[id] = { c: "", t: server.updatedAt, d: true };
      } else if (serverWins) {
        applyUpserts.push(server);
        working[id] = { c: server.payloadText, t: server.updatedAt, d: false };
      } else {
        pushes.push(localRecord(id, local));
      }
    }
  }
  return { applyUpserts, applyDeletes, pushes, journal: working, heldBack };
}

// ---------- Shared ledger ----------

/** This browser's counters for every rule today, as ledger rows. Mutates `ledger` (day reset). */
export function localLedgerRows(rules, ledger, dayKey, deviceId, now) {
  return rules.map((rule) => {
    const c = localCounters(currentEntry(ledger, rule, dayKey), rule);
    return { rule_id: rule.id, day: dayKey, device_id: deviceId, platform: PLATFORM, issued_seconds: c.issued, consumed_seconds: c.consumed, progress: positive(c.progress), updated_at_ms: now };
  });
}

/** Sum other devices' rows for `dayKey`, per rule: { day, rules: { id: { issued, consumed, progress } } }. */
export function othersByRule(rows, dayKey, deviceId) {
  const rules = {};
  for (const row of rows) {
    if (row.day !== dayKey || row.device_id === deviceId) continue;
    const t = (rules[row.rule_id] ||= { issued: 0, consumed: 0, progress: {} });
    t.issued += Math.max(0, Number(row.issued_seconds) || 0);
    t.consumed += Math.max(0, Number(row.consumed_seconds) || 0);
    for (const [k, v] of Object.entries(row.progress || {})) t.progress[k] = (t.progress[k] || 0) + Math.max(0, Number(v) || 0);
  }
  return { day: dayKey, rules };
}

function positive(progress) {
  return Object.fromEntries(Object.entries(progress).filter(([, v]) => v > 0));
}

export function isValidEmail(value) {
  const v = String(value || "").trim();
  const at = v.indexOf("@");
  return at > 0 && v.indexOf(".", at) > at + 1 && !v.endsWith(".") && !/\s/.test(v);
}

export { normalizeDomain };
