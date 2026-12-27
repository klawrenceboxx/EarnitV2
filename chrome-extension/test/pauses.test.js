import { test } from "node:test";
import assert from "node:assert/strict";
import { normalizeSettings, pausesLeft, pauseEndsAt, prunePauseLog, defaultSettings } from "../src/core/pauses.js";

test("settings fall back to defaults for unknown values", () => {
  assert.deepEqual(normalizeSettings({ pauseWaitSeconds: 7, pausesPerDay: 99 }), defaultSettings());
  assert.deepEqual(normalizeSettings({ pauseWaitSeconds: 60, pausesPerDay: null }), { pauseWaitSeconds: 60, pausesPerDay: null, instagramResearch: false, youtubeResearch: false, linkedinResearch: false });
});

test("pauses left counts down and never goes negative", () => {
  assert.equal(pausesLeft({ pausesPerDay: 3 }, 1), 2);
  assert.equal(pausesLeft({ pausesPerDay: 1 }, 4), 0);
  assert.equal(pausesLeft({ pausesPerDay: null }, 10), null);
});

test("pause lengths end at the right time", () => {
  const now = new Date(2026, 11, 19, 14, 30, 0);
  assert.equal(pauseEndsAt("5m", now), now.getTime() + 5 * 60_000);
  assert.equal(pauseEndsAt("30m", now), now.getTime() + 30 * 60_000);
  assert.equal(pauseEndsAt("tomorrow", now), new Date(2026, 11, 20, 0, 0, 0).getTime());
  assert.equal(pauseEndsAt("bogus", now), null);
});

test("pause log keeps 30 days", () => {
  const log = {};
  for (let i = 1; i <= 40; i++) log[`2026-11-${String(i).padStart(2, "0")}`] = 1;
  assert.equal(Object.keys(prunePauseLog(log)).length, 30);
});
