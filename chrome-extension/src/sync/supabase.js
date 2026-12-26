// Supabase over plain fetch: email one-time-code sign-in (GoTrue) and the two sync tables
// (PostgREST). Same calls as SupabaseCloudSyncBackend.kt on Android.

export class SyncError extends Error {
  /** kind: "unauthorized" (sign in again), "retryable" (network/server), "rejected" (bad input/setup) */
  constructor(kind, message) {
    super(message);
    this.kind = kind;
  }
}

export class SupabaseBackend {
  constructor(url, anonKey, fetchImpl = (...a) => fetch(...a)) {
    this.url = (url || "").replace(/\/+$/, "");
    this.key = anonKey || "";
    this.fetch = fetchImpl;
  }

  get configured() {
    return this.url.startsWith("https://") && Boolean(this.key);
  }

  requestCode(email) {
    return this.call("POST", "/auth/v1/otp", { body: { email: email.trim(), create_user: true } });
  }

  async verifyCode(email, code, now = Date.now()) {
    const res = await this.call("POST", "/auth/v1/verify", {
      body: { type: "email", email: email.trim(), token: code.trim() },
      unauthorizedIsRejection: true,
    });
    return sessionFrom(res, email.trim(), now);
  }

  async refresh(session, now = Date.now()) {
    try {
      const res = await this.call("POST", "/auth/v1/token?grant_type=refresh_token", { body: { refresh_token: session.refreshToken } });
      return sessionFrom(res, session.email, now);
    } catch (e) {
      // GoTrue answers 400 for a revoked or already-used refresh token.
      if (e.kind === "rejected") throw new SyncError("unauthorized", e.message);
      throw e;
    }
  }

  async signOut(session) {
    try {
      await this.call("POST", "/auth/v1/logout", { body: {}, token: session.accessToken });
    } catch {
      /* best effort */
    }
  }

  fetchRules(session) {
    return this.call(
      "GET",
      "/rest/v1/sync_records?select=record_id,payload,updated_at_ms,deleted,device_id,platform&collection=eq.rules",
      { token: session.accessToken }
    );
  }

  /** Strict Mode signals the phones publish (collection `strict`). Chrome only reads them. */
  fetchStrict(session) {
    return this.call(
      "GET",
      "/rest/v1/sync_records?select=record_id,payload,updated_at_ms,server_updated_at,deleted,platform&collection=eq.strict",
      { token: session.accessToken }
    );
  }

  /** Daily commitments, one row per day (collection `commitment`). */
  fetchCommitments(session, days) {
    const ids = days.map((d) => encodeURIComponent(d)).join(",");
    return this.call(
      "GET",
      `/rest/v1/sync_records?select=record_id,payload,updated_at_ms,deleted&collection=eq.commitment&record_id=in.(${ids})`,
      { token: session.accessToken }
    );
  }

  pushCommitments(session, items, deviceId, platform) {
    if (!items.length) return Promise.resolve();
    const rows = items.map(({ day, payload, updatedAt }) => ({ collection: "commitment", record_id: day, payload, updated_at_ms: updatedAt, deleted: false, device_id: deviceId, platform }));
    return this.call("POST", "/rest/v1/sync_records?on_conflict=user_id,collection,record_id", {
      token: session.accessToken,
      body: rows,
      prefer: "resolution=merge-duplicates,return=minimal",
    });
  }

  async pushRules(session, records, deviceId, platform) {
    // Tombstones go without a payload so the server keeps the last one; every object in one
    // bulk upsert must carry the same keys, hence two calls.
    const upserts = records.filter((r) => !r.deleted);
    const tombstones = records.filter((r) => r.deleted);
    for (const [batch, withPayload] of [[upserts, true], [tombstones, false]]) {
      if (!batch.length) continue;
      const rows = batch.map((r) => {
        const row = { collection: "rules", record_id: r.recordId, updated_at_ms: r.updatedAt, deleted: r.deleted, device_id: deviceId, platform };
        if (withPayload) row.payload = JSON.parse(r.payloadText);
        return row;
      });
      await this.call("POST", "/rest/v1/sync_records?on_conflict=user_id,collection,record_id", {
        token: session.accessToken,
        body: rows,
        prefer: "resolution=merge-duplicates,return=minimal",
      });
    }
  }

  fetchLedger(session, day) {
    return this.call(
      "GET",
      `/rest/v1/reward_ledger?select=rule_id,day,device_id,platform,issued_seconds,consumed_seconds,progress,updated_at_ms&day=eq.${encodeURIComponent(day)}`,
      { token: session.accessToken }
    );
  }

  pushLedger(session, rows) {
    if (!rows.length) return Promise.resolve();
    return this.call("POST", "/rest/v1/reward_ledger?on_conflict=user_id,rule_id,day,device_id", {
      token: session.accessToken,
      body: rows,
      prefer: "resolution=merge-duplicates,return=minimal",
    });
  }

  pruneLedger(session, deviceId, beforeDay) {
    return this.call(
      "DELETE",
      `/rest/v1/reward_ledger?device_id=eq.${encodeURIComponent(deviceId)}&day=lt.${encodeURIComponent(beforeDay)}`,
      { token: session.accessToken, prefer: "return=minimal" }
    );
  }

  async call(method, path, { body, token, prefer, unauthorizedIsRejection = false } = {}) {
    if (!this.configured) throw new SyncError("rejected", "Sync isn't set up in this build yet.");
    const headers = { apikey: this.key, Authorization: `Bearer ${token || this.key}` };
    if (body !== undefined) headers["Content-Type"] = "application/json";
    if (prefer) headers.Prefer = prefer;
    let res;
    try {
      res = await this.fetch(this.url + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
    } catch {
      throw new SyncError("retryable", "Couldn't reach the sync server.");
    }
    const text = await res.text();
    if (res.ok) {
      if (!text) return null;
      try {
        return JSON.parse(text);
      } catch {
        throw new SyncError("retryable", "The sync server sent an unexpected response.");
      }
    }
    if ((res.status === 401 || res.status === 403) && !unauthorizedIsRejection) throw new SyncError("unauthorized", "Your sign-in expired.");
    if (res.status === 408 || res.status === 429 || res.status >= 500) throw new SyncError("retryable", "The sync server is busy. Try again shortly.");
    throw new SyncError("rejected", errorMessage(text));
  }
}

function sessionFrom(res, fallbackEmail, now) {
  if (!res?.access_token || !res?.refresh_token || !res?.user?.id) throw new SyncError("retryable", "The sync server sent an unexpected response.");
  return {
    userId: res.user.id,
    email: res.user.email || fallbackEmail,
    accessToken: res.access_token,
    refreshToken: res.refresh_token,
    expiresAt: now + (Number(res.expires_in) || 3600) * 1000,
  };
}

function errorMessage(text) {
  try {
    const f = JSON.parse(text);
    return f.msg || f.error_description || f.message || f.error || "The request was not accepted.";
  } catch {
    return "The request was not accepted.";
  }
}
