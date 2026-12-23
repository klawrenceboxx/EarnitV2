import { test } from "node:test";
import assert from "node:assert/strict";
import { applyActivity, currentEntry, makeRule, RuleType } from "../src/core/rules.js";
import { normalizeSettings } from "../src/core/pauses.js";
import {
  emptyTrail, followTrail, instagramPlace, isPastLimit, isResearchPage, profileUrl, researchCanOpen, searchUrl, VIDEOS_IN_A_ROW,
} from "../src/core/research.js";

const ig = (path) => `https://www.instagram.com${path}`;

test("search, profiles and single videos are open", () => {
  for (const path of [
    "/explore/search/", "/explore/search/keyword/?q=study%20tips", "/explore/tags/studytok/",
    "/duolingo/", "/duolingo", "/duolingo/reels/", "/duolingo/tagged/", "/kaleel/saved/ideas/123/", "/stories/highlights/123/",
    "/p/ABC/", "/reel/ABC/", "/tv/ABC/", "/duolingo/reel/ABC/", "/duolingo/p/ABC/?img_index=2", "/accounts/login/",
  ]) assert.equal(isResearchPage(ig(path)), true, path);
});

test("the feed, Reels, Explore and other endless parts are not", () => {
  for (const path of [
    "/", "/?variant=following", "/reels/", "/reels/ABC/", "/Reels/", "/reels/audio/123/", "/explore/", "/explore/people/", "/explore/locations/1/x/",
    "/stories/duolingo/123/", "/direct/inbox/", "/popular/cats/", "/reel/", "/p/", "/some%20thing/",
  ]) assert.equal(isResearchPage(ig(path)), false, path);
});

test("only instagram.com itself counts", () => {
  assert.equal(instagramPlace("https://help.instagram.com/duolingo/"), null);
  assert.equal(instagramPlace("https://notinstagram.com/duolingo/"), null);
  assert.equal(instagramPlace("https://www.tiktok.com/@duolingo"), null);
  assert.equal(instagramPlace("https://instagram.com/duolingo/").place, "profile");
});

test("the next video past the limit has to be picked from a profile or search", () => {
  let trail = followTrail(emptyTrail(), ig("/duolingo/"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) {
    assert.equal(isResearchPage(ig(`/reel/v${i}/`), trail), true);
    trail = followTrail(trail, ig(`/reel/v${i}/`));
  }
  assert.equal(isPastLimit(trail, ig("/reel/next/")), true);
  trail = followTrail(trail, ig("/reel/next/"));
  assert.equal(isResearchPage(ig("/reel/next/"), trail), false, "stays locked when checked again");
  assert.equal(isResearchPage(ig("/duolingo/p/v0/"), trail), true, "a video already opened stays open");
  assert.equal(followTrail(trail, ig("/")), trail, "the locked feed doesn't reset the count");
  assert.equal(trail.from, ig("/duolingo/"));
  assert.equal(isResearchPage(ig("/reel/next/"), followTrail(trail, ig("/explore/search/keyword/?q=x"))), true);
});

test("stands in for unearned time only", () => {
  const d = (...reasons) => reasons.map((reason) => ({ reason }));
  assert.equal(researchCanOpen(d("OutOfRewardTime", "CompleteToUnlockIncomplete")), true);
  assert.equal(researchCanOpen(d("OutOfRewardTime", "ScheduledBlockActive")), false);
  assert.equal(researchCanOpen(d("DailyCommitmentMissing")), false);
});

test("free pages don't spend Reward Time", () => {
  const rule = makeRule({ type: RuleType.EarnRewardTime, blockedDomains: ["instagram.com"], earnDomains: ["duolingo.com"] });
  const ledger = {};
  currentEntry(ledger, rule).productiveCreditedSeconds = 600;
  const use = (spend) => applyActivity({ rules: [rule], ledger, host: "www.instagram.com", seconds: 5, spend });
  use(false);
  assert.equal(currentEntry(ledger, rule).rewardConsumedSeconds, 0);
  use(true);
  assert.equal(currentEntry(ledger, rule).rewardConsumedSeconds, 5);
});

test("off by default", () => {
  assert.equal(normalizeSettings({ pauseWaitSeconds: 30 }).instagramResearch, false);
  assert.equal(normalizeSettings({ instagramResearch: true }).instagramResearch, true);
});

test("looking something up", () => {
  assert.equal(searchUrl(" study tips "), ig("/explore/search/keyword/?q=study%20tips"));
  assert.equal(searchUrl("  "), null);
  assert.equal(profileUrl("@duolingo"), ig("/duolingo/"));
  for (const bad of ["study tips", "", "explore", "reels", "direct", "../reels"]) assert.equal(profileUrl(bad), null, bad);
});
