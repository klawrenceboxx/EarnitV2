import { test } from "node:test";
import assert from "node:assert/strict";
import { createSync, emptySyncState } from "../src/sync/engine.js";
import { SyncError } from "../src/sync/supabase.js";
import * as Strict from "../src/core/strict.js";

if (!globalThis.crypto?.randomUUID) globalThis.crypto = { randomUUID: () => "dev-1" };

function harness(backendOverrides) {
  const state = {
    rules: [], ledger: {}, pauses: {}, commitments: {}, remoteLedger: null, onboarded: true,
    strict: Strict.inactive(),
    sync: { ...emptySyncState(), deviceId: "dev-1", session: { userId: "u", email: "a@b.c", accessToken: "old", refreshToken: "r1", expiresAt: Date.now() + 30 * 60_000 } },
  };
  let queue = Promise.resolve();
  const withState = (fn) => {
    const run = queue.then(() => fn(state)).then((out) => out?.result);
    queue = run.catch(() => {});
    return run;
  };
  const calls = [];
  const backend = {
    configured: true,
    async refresh(s) { calls.push("refresh"); return { ...s, accessToken: "new", refreshToken: "r2", expiresAt: Date.now() + 3600_000 }; },
    async fetchRules(s) { calls.push("fetchRules:" + s.accessToken); return []; },
    async pushRules() {},
    async pushLedger() {},
    async fetchLedger() { return []; },
    async fetchCommitments() { return []; },
    async pushCommitments() {},
    async pruneLedger() {},
    ...backendOverrides(calls),
  };
  return { state, calls, sync: createSync({ withState, backend }) };
}

test("a stale access token is refreshed and the pass retried, without signing out", async () => {
  const { state, calls, sync } = harness((calls) => ({
    async fetchRules(s) {
      calls.push("fetchRules:" + s.accessToken);
      if (s.accessToken === "old") throw new SyncError("unauthorized", "Your sign-in expired.");
      return [];
    },
  }));
  const report = await sync.syncNow();
  assert.equal(report.outcome, "Synced");
  assert.deepEqual(calls, ["fetchRules:old", "refresh", "fetchRules:new"]);
  assert.equal(state.sync.session.refreshToken, "r2");
});

test("a refresh token the server rejects still signs out", async () => {
  const { state, sync } = harness(() => ({
    async refresh() { throw new SyncError("unauthorized", "Invalid Refresh Token"); },
    async fetchRules() { throw new SyncError("unauthorized", "Your sign-in expired."); },
  }));
  const report = await sync.syncNow();
  assert.equal(report.outcome, "SessionExpired");
  assert.equal(state.sync.session, null);
});

test("a commitment from the phone is taken, and Chrome's own is sent", async () => {
  const { todayKey } = await import("../src/core/rules.js");
  const today = todayKey();
  const yesterday = todayKey(new Date(Date.now() - 86_400_000));
  let pushed = null;
  const { state, sync } = harness(() => ({
    async fetchCommitments(_s, days) {
      assert.deepEqual(days, [yesterday, today]);
      return [{ record_id: today, payload: { v: 1, text: "From the phone", status: "pending", createdAtMs: 1000 }, updated_at_ms: 1000, deleted: false }];
    },
    async pushCommitments(_s, items) { pushed = items; },
  }));
  state.commitments[yesterday] = { text: "Chrome's yesterday", createdAtMillis: 500 };
  const report = await sync.syncNow();
  assert.equal(report.outcome, "Synced");
  assert.equal(state.commitments[today].text, "From the phone");
  assert.equal(pushed.length, 1);
  assert.equal(pushed[0].day, yesterday);
  assert.equal(pushed[0].payload.text, "Chrome's yesterday");
});
