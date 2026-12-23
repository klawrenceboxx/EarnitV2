import { test } from "node:test";
import assert from "node:assert/strict";
import { RuleType, makeRule, applyActivity, currentEntry, snapshot, todayKey, remoteFor, evaluateHost, runtimeStateFor, effectiveBlockedDomains, effectiveEarnDomains, domainMatches, TODOS_ID } from "../src/core/rules.js";
import { requirementTotals, ruleSentence, ruleStatus } from "../src/ui/common.js";
import { ruleToPayload, payloadToRule, payloadText, planRules, othersByRule, localLedgerRows, canonicalText, canonicalize } from "../src/core/sync.js";
import { SupabaseBackend, SyncError } from "../src/sync/supabase.js";

const MON_10AM = new Date(2026, 11, 7, 10, 0, 0);
const DAY = todayKey(MON_10AM);

// Exactly what Android's RuleSyncCodec.encode writes for a phone rule (keys sorted).
const ANDROID_PAYLOAD = {
  activeDays: [1, 2, 3, 4, 5, 6, 7],
  blockedApps: [{ id: "com.instagram.android", name: "Instagram" }],
  blockedDomains: [],
  earnApps: [{ id: "com.duolingo", name: "Duolingo" }],
  ratio: 2,
  requirements: [],
  requiresDailyCommitment: false,
  type: "EarnRewardTime",
  v: 1,
  windows: [{ end: 1440, start: 0 }],
};

test("a phone rule becomes a Chrome rule through the web versions of its apps", () => {
  const rule = payloadToRule("r1", ANDROID_PAYLOAD);
  assert.deepEqual(effectiveBlockedDomains(rule), ["instagram.com"]);
  const ledger = {};
  const r = applyActivity({ rules: [rule], ledger, host: "www.duolingo.com", seconds: 600, now: MON_10AM });
  assert.ok(r.allowed);
  assert.equal(snapshot(currentEntry(ledger, rule, DAY), rule).remainingRewardSeconds, 120);
  const blocked = evaluateHost([rule], "instagram.com", 1, 600, () => ({ remainingRewardSeconds: 0 }));
  assert.equal(blocked.primaryDenial.reason, "OutOfRewardTime");
});

test("payload round-trips: phone apps survive a Chrome edit and come back unchanged", () => {
  const rule = payloadToRule("r1", ANDROID_PAYLOAD);
  assert.equal(canonicalText(ruleToPayload(rule)), canonicalText(ANDROID_PAYLOAD));
  const edited = makeRule({ ...rule, earnDomains: ["leetcode.com"] });
  const out = ruleToPayload(edited);
  assert.deepEqual(out.earnApps, [{ id: "com.duolingo", name: "Duolingo" }, { id: "web:leetcode.com", name: "leetcode.com" }]);
  assert.deepEqual(out.blockedApps, ANDROID_PAYLOAD.blockedApps);
});

test("site requirements travel as web: ids; phone requirements keep their package id", () => {
  const rule = makeRule({
    type: RuleType.CompleteToUnlock,
    blockedDomains: ["youtube.com"],
    requirements: [{ domain: "leetcode.com", requiredSeconds: 600 }, { id: "org.lichess.mobileV2", name: "Lichess", requiredSeconds: 300 }],
  });
  assert.deepEqual(ruleToPayload(rule).requirements, [
    { id: "web:leetcode.com", name: "leetcode.com", seconds: 600 },
    { id: "org.lichess.mobileV2", name: "Lichess", seconds: 300 },
  ]);
  const back = payloadToRule(rule.id, ruleToPayload(rule));
  assert.equal(back.requirements[1].domain, "lichess.org");
  // Time on lichess.org counts toward the phone's Lichess requirement (same id on every device).
  const ledger = {};
  applyActivity({ rules: [back], ledger, host: "lichess.org", seconds: 300, now: MON_10AM });
  assert.equal(currentEntry(ledger, back, DAY).requirementProgressSeconds["org.lichess.mobileV2"], 300);
});

test("time earned on the phone can be spent in Chrome", () => {
  const rule = payloadToRule("r1", ANDROID_PAYLOAD);
  const ledger = {};
  const remoteLedger = othersByRule(
    [{ rule_id: "r1", day: DAY, device_id: "phone", issued_seconds: 300, consumed_seconds: 60, progress: {} }],
    DAY,
    "chrome"
  );
  const rs = runtimeStateFor(ledger, DAY, {}, remoteLedger);
  assert.equal(rs(rule).remainingRewardSeconds, 240);
  const r = applyActivity({ rules: [rule], ledger, host: "instagram.com", seconds: 10, now: MON_10AM, remoteLedger });
  assert.ok(r.allowed);
  assert.equal(currentEntry(ledger, rule, DAY).rewardConsumedSeconds, 10);
  assert.equal(snapshot(currentEntry(ledger, rule, DAY), rule, remoteFor(remoteLedger, rule, DAY)).remainingRewardSeconds, 230);
  // Our own row is never counted twice, and other days don't count.
  const mine = othersByRule([{ rule_id: "r1", day: DAY, device_id: "chrome", issued_seconds: 999 }, { rule_id: "r1", day: "20000101", device_id: "phone", issued_seconds: 999 }], DAY, "chrome");
  assert.deepEqual(mine.rules, {});
});

test("Complete to Unlock: phone progress and Chrome progress add up to unlock", () => {
  // A phone rule: 10 min of Lichess unlocks Instagram. 6 min done on the phone, 4 on lichess.org.
  const rule = payloadToRule("c1", {
    ...ANDROID_PAYLOAD,
    type: "CompleteToUnlock",
    earnApps: [],
    requirements: [{ id: "org.lichess.mobileV2", name: "Lichess", seconds: 600 }],
  });
  const ledger = {};
  const phone = (seconds) => othersByRule([{ rule_id: "c1", day: DAY, device_id: "phone", issued_seconds: 0, consumed_seconds: 0, progress: { "org.lichess.mobileV2": seconds } }], DAY, "chrome");
  let r = applyActivity({ rules: [rule], ledger, host: "instagram.com", seconds: 1, now: MON_10AM, remoteLedger: phone(360) });
  assert.equal(r.allowed, false);
  applyActivity({ rules: [rule], ledger, host: "lichess.org", seconds: 240, now: MON_10AM, remoteLedger: phone(360) });
  r = applyActivity({ rules: [rule], ledger, host: "instagram.com", seconds: 1, now: MON_10AM, remoteLedger: phone(360) });
  assert.ok(r.allowed);
  // Chrome sends its share keyed by the phone's id, so the phone adds it to its own 6 min.
  const [row] = localLedgerRows([rule], ledger, DAY, "chrome", 5);
  assert.deepEqual(row.progress, { "org.lichess.mobileV2": 240 });
  // All 10 min done on the phone unlocks Chrome with no time on lichess.org.
  const fresh = {};
  r = applyActivity({ rules: [rule], ledger: fresh, host: "instagram.com", seconds: 1, now: MON_10AM, remoteLedger: phone(600) });
  assert.ok(r.allowed);
});

test("Complete to Unlock: a site requirement made in Chrome counts on the phone through the ledger", () => {
  const rule = makeRule({ id: "c2", type: RuleType.CompleteToUnlock, blockedDomains: ["youtube.com"], requirements: [{ domain: "leetcode.com", requiredSeconds: 600 }] });
  const ledger = {};
  applyActivity({ rules: [rule], ledger, host: "leetcode.com", seconds: 600, now: MON_10AM });
  const [row] = localLedgerRows([rule], ledger, DAY, "chrome", 5);
  assert.deepEqual(row.progress, { "web:leetcode.com": 600 });
});

test("local ledger rows carry only this browser's counters", () => {
  const rule = payloadToRule("r1", ANDROID_PAYLOAD);
  const ledger = {};
  applyActivity({ rules: [rule], ledger, host: "duolingo.com", seconds: 100, now: MON_10AM });
  const [row] = localLedgerRows([rule], ledger, DAY, "chrome", 5);
  assert.deepEqual(row, { rule_id: "r1", day: DAY, device_id: "chrome", platform: "web", issued_seconds: 20, consumed_seconds: 0, progress: {}, updated_at_ms: 5 });
});

test("merge: newer remote wins, local edit is pushed, delete tombstones, Strict Mode holds back", () => {
  const a = payloadText(makeRule({ id: "a", blockedDomains: ["x.com"], earnDomains: ["y.com"] }));
  const b = payloadText(makeRule({ id: "a", blockedDomains: ["z.com"], earnDomains: ["y.com"] }));
  const journal = { a: { c: a, t: 100, d: false } };
  const remote = (text, t, deleted = false) => [{ recordId: "a", payloadText: text, updatedAt: t, deleted, deviceId: "phone" }];

  let p = planRules({ localPayloads: { a }, journal, remote: remote(b, 200), now: 300, deviceId: "chrome" });
  assert.equal(p.applyUpserts.length, 1);

  p = planRules({ localPayloads: { a: b }, journal, remote: remote(a, 100), now: 300, deviceId: "chrome" });
  assert.equal(p.pushes[0].updatedAt, 300);

  p = planRules({ localPayloads: {}, journal, remote: remote(a, 100), now: 300, deviceId: "chrome" });
  assert.ok(p.pushes[0].deleted);

  p = planRules({ localPayloads: { a }, journal, remote: remote("{}", 200, true), now: 300, deviceId: "chrome", protectedIds: new Set(["a"]) });
  assert.deepEqual(p.applyDeletes, []);
  assert.equal(p.heldBack.length, 1);
  assert.equal(p.pushes[0].deleted, false);

  p = planRules({ localPayloads: { a }, journal, remote: remote(a, 100), now: 300, deviceId: "chrome" });
  assert.equal(p.pushes.length + p.applyUpserts.length + p.applyDeletes.length, 0);
});

test("a newer payload version is ignored, not overwritten", () => {
  assert.equal(payloadToRule("r", { ...ANDROID_PAYLOAD, v: 3 }), null);
});

test("supabase backend maps HTTP failures to sync errors", async () => {
  const backend = (status, body = "{}") => new SupabaseBackend("https://p.supabase.co", "key", async () => ({ ok: status < 300, status, text: async () => body }));
  await assert.rejects(backend(401).fetchRules({ accessToken: "t" }), (e) => e instanceof SyncError && e.kind === "unauthorized");
  await assert.rejects(backend(503).fetchRules({ accessToken: "t" }), (e) => e.kind === "retryable");
  await assert.rejects(backend(400, '{"msg":"Token has expired or is invalid"}').verifyCode("a@b.co", "123456"), (e) => e.kind === "rejected" && /expired/.test(e.message));
  const s = await backend(200, '{"access_token":"x","refresh_token":"y","expires_in":3600,"user":{"id":"u","email":"a@b.co"}}').verifyCode("a@b.co", "123456", 0);
  assert.deepEqual(s, { userId: "u", email: "a@b.co", accessToken: "x", refreshToken: "y", expiresAt: 3_600_000 });
  await assert.rejects(new SupabaseBackend("", "").fetchRules({}), (e) => e.kind === "rejected");
});

test("app website answers from the phone override Chrome's defaults and round-trip", () => {
  const payload = {
    v: 2, type: "EarnRewardTime",
    earnApps: [{ id: "com.whoop.android", name: "WHOOP" }, { id: "com.duolingo", name: "Duolingo" }],
    blockedApps: [{ id: "com.instagram.android", name: "Instagram" }, { id: "com.reddit.frontpage", name: "Reddit" }],
    blockedDomains: [], ratio: 2, activeDays: [1], windows: [{ start: 0, end: 1440 }], requirements: [], requiresDailyCommitment: false,
    appSites: { "com.whoop.android": "whoop.com", "com.duolingo": "", "com.instagram.android": "" },
  };
  const rule = payloadToRule("r1", payload);
  assert.deepEqual(effectiveEarnDomains(rule), ["whoop.com"]);
  assert.deepEqual(effectiveBlockedDomains(rule), ["reddit.com"]); // never asked, so the default holds
  assert.deepEqual(ruleToPayload(makeRule(structuredClone(rule))), canonicalize(payload));
});

test("a requirement's website follows the answer, and rules without answers stay version 1", () => {
  const req = (appSites) => makeRule({ type: RuleType.CompleteToUnlock, blockedDomains: ["x.com"], appSites, requirements: [{ id: "notion.id", name: "Notion", requiredSeconds: 60 }] });
  assert.equal(req({ "notion.id": "" }).requirements[0].domain, null);
  assert.equal(req({ "notion.id": "notion.com" }).requirements[0].domain, "notion.com");
  assert.equal(req(undefined).requirements[0].domain, "notion.com");
  assert.equal(ruleToPayload(req(undefined)).v, 1);
  assert.equal("appSites" in ruleToPayload(req(undefined)), false);
});

test("renamed sites match under either address", () => {
  assert.ok(domainMatches("notion.so", "app.notion.com"));
  assert.ok(domainMatches("threads.com", "www.threads.net"));
  assert.ok(!domainMatches("notion.so", "notnotion.com"));
});

test("a phone rule with to-dos stays locked until the phone reports them done", () => {
  const rule = payloadToRule("r", {
    v: 1, type: RuleType.CompleteToUnlock, blockedApps: [{ id: "com.instagram.android", name: "Instagram" }],
    requirements: [{ id: "com.duolingo", name: "Duolingo", seconds: 600 }, { id: TODOS_ID, name: "To-dos", seconds: 60 }],
  });
  const now = new Date(2026, 11, 23, 12);
  const day = todayKey(now);
  const ledger = {};
  const allowed = (progress, rowDay = day) => {
    const remote = othersByRule([{ rule_id: "r", day: rowDay, device_id: "phone", progress }], day, "chrome");
    return evaluateHost([rule], "instagram.com", 3, 720, runtimeStateFor(ledger, day, {}, remote)).allowed;
  };
  assert.equal(allowed({ "com.duolingo": 600 }), false);
  assert.equal(allowed({ [TODOS_ID]: 60 }), false);
  assert.equal(allowed({ "com.duolingo": 600, [TODOS_ID]: 60 }, "20261222"), false);
  // Time in Chrome can finish the app's website, never the to-dos.
  applyActivity({ rules: [rule], ledger, host: "duolingo.com", seconds: 3600, now });
  assert.equal(allowed({}), false);
  assert.equal(allowed({ [TODOS_ID]: 60 }), true);
  assert.deepEqual(ruleToPayload(rule).requirements.map((r) => [r.id, r.seconds]), [["com.duolingo", 600], [TODOS_ID, 60]]);
});

test("to-dos are never shown as minutes", () => {
  const rule = makeRule({
    type: RuleType.CompleteToUnlock, blockedDomains: ["instagram.com"],
    requirements: [{ domain: "duolingo.com", requiredSeconds: 600 }, { id: TODOS_ID, name: "To-dos", requiredSeconds: 60 }],
  });
  const view = { rule, activeNow: true, snapshot: { requirementProgressSeconds: { "web:duolingo.com": 600 } } };
  assert.deepEqual(requirementTotals(view), { got: 600, need: 600, done: 1, count: 2, todosLeft: true });
  assert.equal(ruleStatus(view).text, "Locked · 10 of 10 min + to-dos");
  assert.match(ruleSentence(rule), /^10 min on duolingo\.com and your to-dos unlock/);
});
