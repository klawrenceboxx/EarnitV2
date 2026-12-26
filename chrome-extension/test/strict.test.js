import { test } from "node:test";
import assert from "node:assert/strict";
import * as S from "../src/core/strict.js";

const T0 = 1_000_000;
const cfg = { durationType: "Timed", timedDurationMs: 60 * 60_000, deactivationCountdownMs: 10 * 60_000 };
const rule = { id: "r1", enabled: true };

test("30 s grace, then active until the timer ends", () => {
  let s = S.beginActivation(cfg, T0);
  assert.equal(S.normalize(s, T0 + 29_000).lifecycle, S.StrictLifecycle.Activating);
  assert.ok(!S.isRuleProtected(S.normalize(s, T0 + 29_000), rule));
  s = S.normalize(s, T0 + 30_000);
  assert.equal(s.lifecycle, S.StrictLifecycle.Active);
  assert.equal(s.expiresAt, T0 + 30_000 + 3_600_000);
  assert.ok(S.isRuleProtected(s, rule));
  assert.equal(S.normalize(s, s.expiresAt).lifecycle, S.StrictLifecycle.Inactive);
});

test("cancel during grace turns it off", () => {
  const s = S.cancelActivation(S.beginActivation(cfg, T0));
  assert.equal(s.lifecycle, S.StrictLifecycle.Inactive);
});

test("turning off early needs the full countdown", () => {
  let s = S.normalize(S.beginActivation(cfg, T0), T0 + 30_000);
  assert.equal(S.confirmDeactivation(s).lifecycle, S.StrictLifecycle.Active); // can't skip the wait
  s = S.beginDeactivation(s, T0 + 60_000);
  assert.equal(s.lifecycle, S.StrictLifecycle.DeactivationCounting);
  assert.ok(S.isRuleProtected(s, rule)); // still locked while counting
  assert.equal(S.confirmDeactivation(S.normalize(s, T0 + 60_000 + 599_000)).lifecycle, S.StrictLifecycle.DeactivationCounting);
  s = S.normalize(s, T0 + 60_000 + 600_000);
  assert.equal(s.lifecycle, S.StrictLifecycle.DeactivationReady);
  assert.equal(S.cancelDeactivation(s).lifecycle, S.StrictLifecycle.Active);
  assert.equal(S.confirmDeactivation(s).lifecycle, S.StrictLifecycle.Inactive);
});

test("until-turned-off mode never expires on its own", () => {
  const s = S.normalize(S.beginActivation({ ...cfg, durationType: "Indefinite" }, T0), T0 + 365 * 86_400_000);
  assert.equal(s.lifecycle, S.StrictLifecycle.Active);
});

test("paused and switched-off rules are not locked", () => {
  const s = S.normalize(S.beginActivation(cfg, T0), T0 + 30_000);
  assert.ok(!S.isRuleProtected(s, { id: "r1", enabled: false }));
  assert.ok(!S.isRuleProtected(s, rule, { r1: T0 + 999_999 }));
});

test("rejects bad configs and guards the extensions page", () => {
  assert.throws(() => S.beginActivation({ ...cfg, timedDurationMs: 0 }, T0));
  assert.throws(() => S.beginActivation({ ...cfg, deactivationCountdownMs: S.MAX_COUNTDOWN_MS + 1 }, T0));
  assert.ok(S.isGuardedBrowserPage("chrome://extensions/?id=abc"));
  assert.ok(S.isGuardedBrowserPage("edge://extensions"));
  assert.ok(!S.isGuardedBrowserPage("https://example.com/chrome://extensions"));
});

test("Strict Mode from the phone protects Chrome until the phone turns it off", async () => {
  const S = await import("../src/core/strict.js");
  const on = S.remoteFromRows([
    { record_id: "android:p1", platform: "android", deleted: false, updated_at_ms: 5, payload: { v: 1, protecting: true } },
    { record_id: "android:p2", platform: "android", deleted: false, updated_at_ms: 9, payload: { v: 1, protecting: false } },
  ], 10);
  assert.equal(on.protecting, true);
  assert.equal(on.since, 5);
  const rule = { id: "r", enabled: true };
  assert.equal(S.isRuleProtected(S.inactive(), rule, {}, on), true);
  assert.equal(S.isProtectingAnywhere(S.inactive(), on), true);
  const off = S.remoteFromRows([{ record_id: "android:p1", platform: "android", deleted: false, updated_at_ms: 7, payload: { v: 1, protecting: false } }]);
  assert.equal(S.isRuleProtected(S.inactive(), rule, {}, off), false);
  // Unknown versions and tombstones don't count.
  assert.equal(S.remoteFromRows([{ deleted: false, payload: { v: 2, protecting: true } }, { deleted: true, payload: { v: 1, protecting: true } }]).protecting, false);
  assert.equal(S.isRemoteProtecting(null), false);
});
