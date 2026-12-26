import { test } from "node:test";
import assert from "node:assert/strict";
import {
  RuleType, DenialReason, makeRule, normalizeDomain, domainMatches, isActiveAt,
  evaluateHost, applyActivity, currentEntry, snapshot, todayKey, runtimeStateFor, orlojDay, minuteOfDay,
} from "../src/core/rules.js";

// Monday 2026-12-07 10:00 local time
const MON_10AM = new Date(2026, 11, 7, 10, 0, 0);

const earnRule = (o = {}) => makeRule({ type: RuleType.EarnRewardTime, blockedDomains: ["instagram.com"], earnDomains: ["duolingo.com"], rewardSecondsPerProductiveSecond: 2, ...o });
const completeRule = (o = {}) => makeRule({ type: RuleType.CompleteToUnlock, blockedDomains: ["youtube.com"], requirements: [{ domain: "leetcode.com", requiredSeconds: 600 }], ...o });

function run(rules, ledger, host, seconds, extra = {}) {
  return applyActivity({ rules, ledger, host, seconds, now: MON_10AM, ...extra });
}

test("normalizes domains like Android DomainNormalizer", () => {
  assert.equal(normalizeDomain("https://www.Instagram.com/reels"), "instagram.com");
  assert.equal(normalizeDomain("m.youtube.com"), "youtube.com");
  assert.equal(normalizeDomain("javascript:alert(1)"), null);
  assert.equal(normalizeDomain("localhost"), null);
  assert.equal(normalizeDomain("1.2.3.4"), null);
});

test("subdomains match, look-alikes do not", () => {
  assert.ok(domainMatches("youtube.com", "music.youtube.com"));
  assert.ok(!domainMatches("youtube.com", "notyoutube.com"));
});

test("day numbering is 1=Mon..7=Sun", () => {
  assert.equal(orlojDay(MON_10AM), 1);
  assert.equal(orlojDay(new Date(2026, 11, 13)), 7);
});

test("overnight windows cover the next morning", () => {
  const r = makeRule({ type: RuleType.ScheduledBlock, blockedDomains: ["x.com"], activeDays: [1], timeWindows: [{ startMinute: 22 * 60, endMinute: 6 * 60 }] });
  assert.ok(isActiveAt(r, 1, 23 * 60));
  assert.ok(isActiveAt(r, 2, 5 * 60)); // Tuesday early morning, window started Monday
  assert.ok(!isActiveAt(r, 2, 23 * 60));
});

test("earn rule: blocked with no time, opens after earning at 10:2", () => {
  const rules = [earnRule()];
  const ledger = {};
  let r = run(rules, ledger, "instagram.com", 0);
  assert.equal(r.allowed, false);
  assert.equal(r.primaryDenial.reason, DenialReason.OutOfRewardTime);

  for (let i = 0; i < 60; i++) run(rules, ledger, "duolingo.com", 10); // 10 minutes of focus
  const snap = snapshot(currentEntry(ledger, rules[0], todayKey(MON_10AM)), rules[0]);
  assert.equal(snap.productiveCreditedSeconds, 600);
  assert.equal(snap.remainingRewardSeconds, 120); // 2 minutes earned

  r = run(rules, ledger, "instagram.com", 0);
  assert.equal(r.allowed, true);
  assert.equal(r.spendRule.id, rules[0].id);
});

test("spending reward time closes the gate when it runs out", () => {
  const rules = [earnRule()];
  const ledger = {};
  run(rules, ledger, "duolingo.com", 600 / 1); // (capped by caller in practice)
  let r;
  for (let i = 0; i < 11; i++) r = run(rules, ledger, "www.instagram.com", 10);
  assert.equal(r.allowed, true);
  r = run(rules, ledger, "instagram.com", 10);
  assert.equal(r.allowed, false);
});

test("one-second ticks earn without rounding loss", () => {
  const rules = [earnRule({ rewardSecondsPerProductiveSecond: 1 })];
  const ledger = {};
  for (let i = 0; i < 100; i++) run(rules, ledger, "duolingo.com", 1);
  assert.equal(snapshot(currentEntry(ledger, rules[0], todayKey(MON_10AM)), rules[0]).remainingRewardSeconds, 10);
});

test("idle time does not earn", () => {
  const rules = [earnRule()];
  const ledger = {};
  run(rules, ledger, "duolingo.com", 10, { earnSeconds: 0 });
  assert.equal(snapshot(currentEntry(ledger, rules[0], todayKey(MON_10AM)), rules[0]).productiveCreditedSeconds, 0);
});

test("no earning outside the rule's schedule", () => {
  const rules = [earnRule({ activeDays: [2] })]; // Tuesday only
  const ledger = {};
  run(rules, ledger, "duolingo.com", 10);
  assert.equal(snapshot(currentEntry(ledger, rules[0], todayKey(MON_10AM)), rules[0]).productiveCreditedSeconds, 0);
  assert.equal(run(rules, ledger, "instagram.com", 0).allowed, true); // not gated today
});

test("complete-to-unlock opens once requirements are met", () => {
  const rules = [completeRule()];
  const ledger = {};
  assert.equal(run(rules, ledger, "youtube.com", 0).primaryDenial.reason, DenialReason.CompleteToUnlockIncomplete);
  for (let i = 0; i < 60; i++) run(rules, ledger, "leetcode.com", 10);
  const r = run(rules, ledger, "youtube.com", 10);
  assert.equal(r.allowed, true);
  assert.equal(r.spendRule, null); // nothing is spent on a completed rule
});

test("daily commitment is asked for first", () => {
  const rules = [completeRule({ requiresDailyCommitment: true })];
  const ledger = {};
  assert.equal(run(rules, ledger, "youtube.com", 0).primaryDenial.reason, DenialReason.DailyCommitmentMissing);
  const commitments = { [todayKey(MON_10AM)]: { text: "ship it" } };
  assert.equal(run(rules, ledger, "youtube.com", 0, { commitments }).primaryDenial.reason, DenialReason.CompleteToUnlockIncomplete);
});

test("scheduled block outranks other denials and paused rules are skipped", () => {
  const block = makeRule({ type: RuleType.ScheduledBlock, blockedDomains: ["instagram.com"], timeWindows: [{ startMinute: 9 * 60, endMinute: 17 * 60 }] });
  const rules = [earnRule(), block];
  const ledger = {};
  assert.equal(run(rules, ledger, "instagram.com", 0).primaryDenial.reason, DenialReason.ScheduledBlockActive);
  const r = run(rules, ledger, "instagram.com", 0, { pausedRuleIds: new Set([block.id]) });
  assert.equal(r.primaryDenial.reason, DenialReason.OutOfRewardTime);
});

test("ledger resets on a new day and not when the rule changes", () => {
  const rule = earnRule();
  const ledger = {};
  run([rule], ledger, "duolingo.com", 600);
  const tomorrow = new Date(2026, 11, 8, 10, 0);
  assert.equal(snapshot(currentEntry(ledger, rule, todayKey(tomorrow)), rule).productiveCreditedSeconds, 0);
  run([rule], ledger, "duolingo.com", 600);
  const edited = makeRule({ ...rule, rewardSecondsPerProductiveSecond: 5 });
  assert.equal(snapshot(currentEntry(ledger, edited, todayKey(MON_10AM)), edited).productiveCreditedSeconds, 600);
});

test("sites not in any rule are always allowed", () => {
  const r = evaluateHost([earnRule()], "wikipedia.org", 1, 600, runtimeStateFor({}, todayKey(MON_10AM)));
  assert.equal(r.allowed, true);
  assert.equal(r.spendRule, null);
});
