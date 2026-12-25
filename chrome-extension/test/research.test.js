import { test } from "node:test";
import assert from "node:assert/strict";
import { applyActivity, currentEntry, makeRule, RuleType } from "../src/core/rules.js";
import { normalizeSettings } from "../src/core/pauses.js";
import {
  applyResearch, emptyTrail, followTrail, isPastLimit, isResearchPage, profileUrl, researchCanOpen, researchPlace, searchUrl, singleVideoUrl, VIDEOS_IN_A_ROW,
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
  assert.equal(researchPlace("https://help.instagram.com/duolingo/"), null);
  assert.equal(researchPlace("https://notinstagram.com/duolingo/"), null);
  assert.equal(researchPlace("https://www.tiktok.com/@duolingo"), null);
  assert.equal(researchPlace("https://instagram.com/duolingo/").place, "profile");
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

test("feeds and the video past the limit lock even with earned time, and nothing is spent", () => {
  const rule = { id: "r" };
  const earned = { allowed: true, denials: [], primaryDenial: null, spendRule: rule };
  const home = applyResearch(earned, ig("/"), emptyTrail());
  assert.equal(home.allowed, false);
  assert.equal(home.spendRule, null);
  assert.deepEqual(home.researchLock, { site: "instagram", place: "home", pastLimit: false, from: null, earned: true, spendRule: rule });
  let trail = followTrail(emptyTrail(), ig("/duolingo/"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) trail = followTrail(trail, ig(`/p/v${i}/`));
  const sixth = applyResearch(earned, ig("/p/next/"), trail);
  assert.equal(sixth.allowed, false);
  assert.equal(sixth.researchLock.pastLimit, true);
  const fifth = applyResearch(earned, ig("/p/v4/"), trail);
  assert.deepEqual([fifth.allowed, fifth.spendRule, fifth.research], [true, null, true]);
});

test("a Scheduled Block's verdict is left alone", () => {
  const denial = { rule: { id: "s" }, reason: "ScheduledBlockActive" };
  const verdict = { allowed: false, denials: [denial], primaryDenial: denial, spendRule: null };
  assert.equal(applyResearch(verdict, ig("/duolingo/"), emptyTrail()), verdict);
  assert.equal(applyResearch(verdict, ig("/"), emptyTrail()), verdict);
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
  assert.equal(normalizeSettings({ instagramResearch: true }).youtubeResearch, false);
  assert.equal(normalizeSettings({ youtubeResearch: true }).youtubeResearch, true);
  assert.equal(normalizeSettings({ instagramResearch: true }).instagramResearch, true);
});

test("looking something up", () => {
  assert.equal(searchUrl("instagram", " study tips "), ig("/explore/search/keyword/?q=study%20tips"));
  assert.equal(searchUrl("instagram", "  "), null);
  assert.equal(profileUrl("instagram", "@duolingo"), ig("/duolingo/"));
  for (const bad of ["study tips", "", "explore", "reels", "direct", "../reels"]) assert.equal(profileUrl("instagram", bad), null, bad);
});

const yt = (path) => `https://www.youtube.com${path}`;

test("YouTube: search, channels, playlists and single videos are open", () => {
  for (const path of [
    "/results?search_query=hooks", "/hashtag/studytok", "/@duolingo", "/@duolingo/videos", "/@duolingo/shorts", "/channel/UC123/videos", "/c/duolingo",
    "/user/duolingo", "/watch?v=abc", "/watch?v=abc&list=PL1&index=2", "/live/abc", "/playlist?list=PL1", "/feed/history", "/feed/playlists",
  ]) assert.equal(isResearchPage(yt(path)), true, path);
  assert.equal(isResearchPage("https://m.youtube.com/watch?v=abc"), true);
});

test("YouTube: the home feed, Shorts and other feeds are not", () => {
  for (const path of ["/", "/?bp=1", "/shorts", "/shorts/", "/shorts/abc", "/feed/subscriptions", "/feed/trending", "/feed/explore", "/watch", "/gaming", "/channel"]) {
    assert.equal(isResearchPage(yt(path)), false, path);
  }
  assert.equal(researchPlace("https://music.youtube.com/"), null);
});

test("YouTube videos count toward the limit by their id", () => {
  let trail = followTrail(emptyTrail(), yt("/@duolingo"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) trail = followTrail(trail, yt(`/watch?v=v${i}`));
  assert.equal(isPastLimit(trail, yt("/watch?v=next")), true);
  assert.equal(isPastLimit(trail, yt("/watch?v=v0&t=30s")), false);
  assert.equal(isPastLimit(followTrail(trail, yt("/results?search_query=x")), yt("/watch?v=next")), false);
});

test("YouTube lookups, and one Short or reel on its own", () => {
  assert.equal(searchUrl("youtube", "study tips"), yt("/results?search_query=study%20tips"));
  assert.equal(profileUrl("youtube", "@some-one"), yt("/@some-one"));
  assert.equal(profileUrl("youtube", "study tips"), null);
  assert.equal(singleVideoUrl(yt("/shorts/abc?feature=share")), yt("/watch?v=abc"));
  assert.equal(singleVideoUrl(yt("/shorts")), null);
  for (const path of ["/reel/abc/", "/duolingo/reel/abc/?igsh=1", "/reels/abc/"]) assert.equal(singleVideoUrl(ig(path)), ig("/p/abc/"), path);
  for (const path of ["/reels/", "/reels/audio/123/", "/p/abc/", "/duolingo/"]) assert.equal(singleVideoUrl(ig(path)), null, path);
  assert.equal(singleVideoUrl(yt("/watch?v=abc")), null);
});
