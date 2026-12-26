import test from "node:test";
import assert from "node:assert/strict";
import { makeRule, RuleType, currentEntry, creditProductive, creditRequirement, consumeReward, snapshot } from "../src/core/rules.js";

const day = "20261226";
const rule = (changes = {}) => makeRule({
  id: "r", type: RuleType.EarnRewardTime, earnDomains: ["lichess.org"], blockedDomains: ["youtube.com"],
  rewardSecondsPerProductiveSecond: 2, ...changes,
});
const left = (ledger, r, remote) => snapshot(currentEntry(ledger, r, day), r, remote).remainingRewardSeconds;

test("editing a rule doesn't give back time earned on the phone and spent here", () => {
  const ledger = {}, phone = { issued: 600, consumed: 0, progress: {} };
  consumeReward(currentEntry(ledger, rule(), day), rule(), 600, phone);
  assert.equal(left(ledger, rule(), phone), 0);
  assert.equal(left(ledger, rule({ blockedDomains: ["youtube.com", "reddit.com"] }), phone), 0);
});

test("editing a rule keeps the time and progress earned today", () => {
  const ledger = {};
  creditProductive(currentEntry(ledger, rule(), day), 1000);
  creditRequirement(currentEntry(ledger, rule(), day), "web:lichess.org", 300);
  assert.equal(left(ledger, rule(), null), 200);
  for (const ratio of [5, 1]) {
    const edited = rule({ rewardSecondsPerProductiveSecond: ratio });
    assert.equal(left(ledger, edited, null), 200, `earned time isn't re-priced at 10:${ratio}`);
    assert.equal(currentEntry(ledger, edited, day).requirementProgressSeconds["web:lichess.org"], 300);
  }
  const edited = rule({ rewardSecondsPerProductiveSecond: 1 });
  creditProductive(currentEntry(ledger, edited, day), 100);
  assert.equal(left(ledger, edited, null), 210, "from now on the new rate applies");
});
