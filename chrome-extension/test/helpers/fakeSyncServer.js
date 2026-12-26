// Real extension modules + an in-memory stand-in for the two Supabase tables (same newest-wins trigger).
import { createSync, emptySyncState } from "../../src/sync/engine.js";
import * as Rules from "../../src/core/rules.js";
import * as Core from "../../src/core/sync.js";
import * as Strict from "../../src/core/strict.js";

export function server() {
  const rows = new Map(); // "collection|id" -> row
  const put = (row) => {
    const key = `${row.collection}|${row.record_id}`;
    const old = rows.get(key);
    if (old && row.updated_at_ms < old.updated_at_ms) return; // sync_records_keep_newest
    rows.set(key, { ...old, ...row });
  };
  const list = (c) => [...rows.values()].filter((r) => r.collection === c);
  return { rows, put, list, rule: (id) => rows.get(`rules|${id}`) };
}

export function backendFor(srv, userId = "u") {
  return {
    configured: true,
    async refresh(s) { return s; },
    async signOut() {},
    async verifyCode(email) { return { userId, email, accessToken: "a", refreshToken: "r", expiresAt: Date.now() + 3_600_000 }; },
    async fetchRules() { return structuredClone(srv.list("rules")); },
    async pushRules(_s, records, deviceId, platform) {
      for (const r of records) {
        const row = { collection: "rules", record_id: r.recordId, updated_at_ms: r.updatedAt, deleted: r.deleted, device_id: deviceId, platform };
        if (!r.deleted) row.payload = JSON.parse(r.payloadText);
        srv.put(row);
      }
    },
    async fetchStrict() { return structuredClone(srv.list("strict")); },
    async fetchCommitments() { return []; },
    async pushCommitments() {},
    async fetchLedger() { return []; },
    async pushLedger() {},
    async pruneLedger() {},
  };
}

export function chrome(srv, { rules = [], userId = "u", signedIn = true } = {}) {
  const state = {
    rules, ledger: {}, pauses: {}, commitments: {}, remoteLedger: null, remoteStrict: null, onboarded: true, strict: Strict.inactive(),
    sync: { ...emptySyncState(), deviceId: "chrome-1", session: signedIn ? { userId, email: "a@b.c", accessToken: "a", refreshToken: "r", expiresAt: Date.now() + 3_600_000 } : null },
  };
  let queue = Promise.resolve();
  const withState = (fn) => {
    const run = queue.then(() => fn(state)).then((out) => out?.result);
    queue = run.catch(() => {});
    return run;
  };
  return { state, sync: createSync({ withState, backend: backendFor(srv, userId) }) };
}

export const rule = (id, blocked, extra = {}) => Rules.makeRule({ id, blockedDomains: blocked, earnDomains: ["leetcode.com"], ...extra });
/** What the phone does when it pushes a rule. */
export const phonePush = (srv, r, at, deleted = false) =>
  srv.put({ collection: "rules", record_id: r.id, ...(deleted ? {} : { payload: Core.ruleToPayload(r) }), updated_at_ms: at, deleted, device_id: "phone", platform: "android" });
export const phoneStrict = (srv, protecting, at, id = "phone") =>
  srv.put({ collection: "strict", record_id: `android:${id}`, payload: { v: 1, protecting }, updated_at_ms: at, deleted: false, device_id: id, platform: "android" });
