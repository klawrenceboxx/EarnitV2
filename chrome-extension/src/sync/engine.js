// One sync pass for the extension: rules (last writer wins) then today's shared ledger.
// State lives in chrome.storage.local under `sync` and `remoteLedger`; every read-modify-write
// goes through the service worker's withState queue, and no network call runs inside it.

import { todayKey } from "../core/rules.js";
import * as Strict from "../core/strict.js";
import * as Commitment from "../core/commitment.js";
import { planRules, payloadText, payloadToRule, ruleToPayload, localLedgerRows, othersByRule, PLATFORM } from "../core/sync.js";
import { SyncError } from "./supabase.js";

const REFRESH_MARGIN_MS = 60_000;
const DAY_MS = 24 * 60 * 60_000;

export function emptySyncState() {
  return { session: null, deviceId: null, journal: {}, journalUserId: null, ledgerSignature: null, pruneDay: null, lastSyncAt: 0, lastOutcome: null, lastMessage: null };
}

export function createSync({ withState, backend }) {
  let running = null;

  /** Runs one pass; concurrent callers share it. Resolves to { outcome, message, pulled, pushed, heldBack }. */
  function syncNow() {
    if (!running) running = run().finally(() => (running = null));
    return running;
  }

  async function run() {
    let report;
    try {
      try {
        report = await pass();
      } catch (e) {
        // A 401 from a data call usually means the access token went stale (the computer slept,
        // or its clock drifted). The refresh token is still good, so refresh and try once more
        // before asking the person to sign in again. Only a failed refresh signs them out.
        if (!(e instanceof SyncError && e.kind === "unauthorized" && !e.duringRefresh)) throw e;
        report = await pass({ forceRefresh: true });
      }
    } catch (e) {
      const kind = e instanceof SyncError ? e.kind : "retryable";
      if (kind === "unauthorized") {
        await withState((state) => {
          state.sync = { ...state.sync, session: null };
          return { save: ["sync"] };
        });
        report = { outcome: "SessionExpired", message: "Your sign-in expired. Sign in again to keep syncing." };
      } else {
        report = { outcome: kind === "retryable" ? "Offline" : "Failed", message: e.message };
      }
    }
    await withState((state) => {
      state.sync = { ...state.sync, lastOutcome: report.outcome, lastMessage: report.message || null };
      if (report.outcome === "Synced") state.sync.lastSyncAt = Date.now();
      return { save: ["sync"] };
    });
    return report;
  }

  async function pass({ forceRefresh = false } = {}) {
    if (!backend.configured) return { outcome: "NotConfigured" };
    let { session, deviceId } = await withState((state) => {
      if (!state.sync.deviceId) {
        state.sync.deviceId = crypto.randomUUID();
        return { result: state.sync, save: ["sync"] };
      }
      return { result: state.sync };
    });
    if (!session) return { outcome: "SignedOut" };

    if (forceRefresh || !session.accessToken || session.expiresAt - Date.now() < REFRESH_MARGIN_MS) {
      try {
        session = await backend.refresh(session);
      } catch (e) {
        if (e instanceof SyncError) e.duringRefresh = true;
        throw e;
      }
      await withState((state) => {
        state.sync = { ...state.sync, session };
        return { save: ["sync"] };
      });
    }

    // ---- Rules ----
    const remoteRows = (await backend.fetchRules(session)) || [];
    const { pushes, pulled, heldBack } = await withState((state) => {
      const localById = Object.fromEntries(state.rules.map((r) => [r.id, r]));
      // Only records this client can read take part; anything else stays untouched on the server.
      const remote = [];
      const unreadable = new Set();
      for (const row of remoteRows) {
        if (row.deleted) {
          remote.push({ recordId: row.record_id, payloadText: "{}", updatedAt: Number(row.updated_at_ms), deleted: true, deviceId: row.device_id });
          continue;
        }
        const rule = payloadToRule(row.record_id, row.payload, localById[row.record_id]);
        if (!rule) {
          unreadable.add(row.record_id);
          continue;
        }
        remote.push({ recordId: row.record_id, payloadText: payloadText(rule), updatedAt: Number(row.updated_at_ms), deleted: false, deviceId: row.device_id, rule });
      }
      const localPayloads = Object.fromEntries(state.rules.filter((r) => !unreadable.has(r.id)).map((r) => [r.id, payloadText(r)]));
      const journal = Object.fromEntries(Object.entries(state.sync.journal || {}).filter(([id]) => !unreadable.has(id)));
      // Only this browser's own Strict Mode holds back remote edits. The phone guards its rules itself, and
      // what we know of its Strict Mode is one pass old: using it here undid edits made right after it ended.
      const protectedIds = new Set(state.rules.filter((r) => Strict.isRuleProtected(state.strict, r, state.pauses)).map((r) => r.id));
      const plan = planRules({ localPayloads, journal, remote, now: Date.now(), deviceId: state.sync.deviceId, protectedIds });

      for (const rec of plan.applyUpserts) {
        const incoming = payloadToRule(rec.recordId, JSON.parse(rec.payloadText), localById[rec.recordId]);
        if (!incoming) continue;
        const i = state.rules.findIndex((r) => r.id === rec.recordId);
        if (i >= 0) state.rules[i] = incoming;
        else state.rules.push({ ...incoming, enabled: true, lastActivatedAtMillis: Date.now() });
        // Journal what is stored, so local normalisation is never mistaken for an edit.
        plan.journal[rec.recordId] = { ...plan.journal[rec.recordId], c: payloadText(incoming) };
      }
      for (const id of plan.applyDeletes) {
        state.rules = state.rules.filter((r) => r.id !== id);
        delete state.ledger[id];
        delete state.pauses[id];
      }
      state.sync = { ...state.sync, journal: plan.journal };
      if (plan.applyUpserts.length) state.onboarded = true;
      return {
        result: { pushes: plan.pushes, pulled: plan.applyUpserts.length + plan.applyDeletes.length, heldBack: plan.heldBack.length },
        save: ["rules", "ledger", "pauses", "sync", "onboarded"],
      };
    });
    if (pushes.length) await backend.pushRules(session, pushes, deviceId, PLATFORM);

    // ---- Earned time ----
    const day = todayKey();
    const { rows, signature, prunedToday } = await withState((state) => {
      const rows = localLedgerRows(state.rules, state.ledger, day, deviceId, Date.now());
      const signature = day + JSON.stringify(rows.map((r) => [r.rule_id, r.issued_seconds, r.consumed_seconds, r.progress]));
      return { result: { rows, signature: signature === state.sync.ledgerSignature ? null : signature, prunedToday: state.sync.pruneDay === day }, save: ["ledger"] };
    });
    if (signature && rows.length) {
      await backend.pushLedger(session, rows);
    }
    const ledgerRows = (await backend.fetchLedger(session, day)) || [];
    await withState((state) => {
      state.remoteLedger = othersByRule(ledgerRows, day, deviceId);
      if (signature) state.sync = { ...state.sync, ledgerSignature: signature };
      return { save: ["remoteLedger", "sync"] };
    });
    // ---- Strict Mode from the phone ----
    try {
      const strictRows = (await backend.fetchStrict(session)) || [];
      await withState((state) => {
        state.remoteStrict = Strict.remoteFromRows(strictRows);
        return { save: ["remoteStrict"] };
      });
    } catch (e) {
      if (e instanceof SyncError && e.kind === "unauthorized") throw e;
      /* keep the last known state; try again next pass */
    }
    // ---- Today's commitment (and yesterday's, for a late answer) ----
    try {
      const days = [todayKey(new Date(Date.now() - DAY_MS)), day];
      const commitmentRows = (await backend.fetchCommitments(session, days)) || [];
      const pushes = await withState((state) => {
        const plan = Commitment.planCommitments(state.commitments || {}, commitmentRows, days);
        if (!plan.applies.length) return { result: plan.pushes };
        state.commitments = { ...(state.commitments || {}) };
        for (const { day: d, commitment } of plan.applies) state.commitments[d] = commitment;
        return { result: plan.pushes, save: ["commitments"] };
      });
      if (pushes.length) {
        await backend.pushCommitments(
          session,
          pushes.map(({ day: d, commitment }) => ({ day: d, payload: Commitment.toPayload(commitment), updatedAt: Commitment.updatedAt(commitment) })),
          deviceId,
          PLATFORM
        );
      }
    } catch (e) {
      if (e instanceof SyncError && e.kind === "unauthorized") throw e;
      /* an older server without the `commitment` collection rejects it; try again next pass */
    }
    if (!prunedToday) {
      try {
        await backend.pruneLedger(session, deviceId, todayKey(new Date(Date.now() - 7 * DAY_MS)));
        await withState((state) => {
          state.sync = { ...state.sync, pruneDay: day };
          return { save: ["sync"] };
        });
      } catch {
        /* pruning is housekeeping; try again next pass */
      }
    }
    return { outcome: "Synced", pulled, pushed: pushes.length, heldBack };
  }

  async function requestCode(email) {
    await backend.requestCode(email);
  }

  async function verifyCode(email, code) {
    const session = await backend.verifyCode(email, code);
    await withState((state) => {
      const owner = state.sync.session?.userId || state.sync.journalUserId;
      const switched = owner !== session.userId;
      // The journal describes one account's server state. Never carry it to another account.
      state.sync = { ...state.sync, session, journalUserId: session.userId, journal: switched ? {} : state.sync.journal, ledgerSignature: null };
      return { save: ["sync"] };
    });
    return syncNow();
  }

  async function signOut() {
    const session = await withState((state) => {
      const s = state.sync.session;
      // Keep the journal: signing back in must still know which edits happened here and which elsewhere.
      state.sync = {
        ...emptySyncState(),
        deviceId: state.sync.deviceId,
        journal: state.sync.journal,
        journalUserId: s?.userId || state.sync.journalUserId,
      };
      state.remoteLedger = null;
      return { result: s, save: ["sync", "remoteLedger"] };
    });
    if (session) await backend.signOut(session);
  }

  return { syncNow, requestCode, verifyCode, signOut };
}

export { ruleToPayload };
