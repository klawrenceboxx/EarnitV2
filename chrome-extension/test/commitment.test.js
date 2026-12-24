import { test } from "node:test";
import assert from "node:assert/strict";
import * as C from "../src/core/commitment.js";

const row = (day, payload, extra = {}) => ({ record_id: day, payload, updated_at_ms: 1, deleted: false, ...extra });

test("a commitment set on the phone fills an empty Chrome day", () => {
  const phone = { v: 1, text: "Ship the sync fix", status: "pending", createdAtMs: 1000, minutes: 45, importance: "Launch" };
  const plan = C.planCommitments({}, [row("20261224", phone)], ["20261223", "20261224"]);
  assert.deepEqual(plan.pushes, []);
  assert.equal(plan.applies.length, 1);
  assert.equal(plan.applies[0].day, "20261224");
  assert.equal(plan.applies[0].commitment.text, "Ship the sync fix");
  assert.equal(plan.applies[0].commitment.minutes, 45);
});

test("a Chrome commitment is pushed when the server has none, and round-trips", () => {
  const mine = { text: "Write the deck", createdAtMillis: 2000 };
  const plan = C.planCommitments({ "20261224": mine }, [], ["20261224"]);
  assert.equal(plan.pushes.length, 1);
  const payload = C.toPayload(mine);
  assert.deepEqual(payload, { v: 1, text: "Write the deck", createdAtMs: 2000, status: "pending" });
  assert.deepEqual(C.fromRow(row("20261224", payload)), { text: "Write the deck", createdAtMillis: 2000, status: "pending" });
});

test("same copy on both sides: nothing moves", () => {
  const mine = { text: "A", createdAtMillis: 5, status: "pending" };
  const plan = C.planCommitments({ d: mine }, [row("d", C.toPayload(mine))], ["d"]);
  assert.deepEqual(plan, { pushes: [], applies: [] });
});

test("an answered commitment beats a newer unanswered one", () => {
  const answered = { text: "A", createdAtMillis: 5, status: "done", answeredAtMillis: 10 };
  const newer = { text: "B", createdAtMillis: 50 };
  assert.ok(C.wins(answered, newer));
  assert.ok(!C.wins(newer, answered));
  assert.ok(C.wins(newer, { text: "C", createdAtMillis: 20 }));
});

test("unreadable rows and other days are ignored", () => {
  const rows = [row("d", { v: 2, text: "future" }), row("d", { v: 1, text: "   " }), row("old", { v: 1, text: "x", createdAtMs: 1 }), row("d", { v: 1, text: "x" }, { deleted: true })];
  assert.deepEqual(C.planCommitments({}, rows, ["d"]), { pushes: [], applies: [] });
});
